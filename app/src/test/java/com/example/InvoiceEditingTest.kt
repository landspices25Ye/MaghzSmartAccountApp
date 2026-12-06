package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.localization.LocalIsEnglish
import com.example.ui.components.commerce.CreateInvoiceDialog
import com.example.ui.components.commerce.InvoiceDetailsDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InvoiceEditingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun updateInvoice_sale_updatesLinesWarehousePartyAndPaymentStatusAtomically() = runBlocking {
        repository.ensureDefaultCurrencies()
        val box1Id = database.cashBoxDao().insert(CashBox(name = "الصندوق 1", balance = 1000.0, isDefault = true))
        val box2Id = database.cashBoxDao().insert(CashBox(name = "الصندوق 2", balance = 500.0, isDefault = false))
        val wh1 = repository.ensureDefaultWarehouse()
        val wh2Id = repository.addWarehouse(Warehouse(name = "مخزن تعز", location = "تعز"))

        val cust1Id = repository.addParty(Party(name = "عميل أول", type = PartyType.CUSTOMER))
        val cust2Id = repository.addParty(Party(name = "عميل ثاني", type = PartyType.CUSTOMER))

        val prod1Id = repository.addProduct(
            Product(name = "بن يماني", unit = "كجم", costPrice = 60.0, sellingPrice = 100.0, quantity = 10.0),
            warehouseId = wh1.id
        )
        val prod2Id = repository.addProduct(
            Product(name = "عسل سدر", unit = "علبة", costPrice = 30.0, sellingPrice = 50.0, quantity = 0.0),
            warehouseId = wh1.id
        )
        // Put initial stock in wh2 as well so we can verify warehouse switch
        repository.transferStockBetweenWarehouses(prod1Id, wh1.id, wh2Id, 5.0) // wh1: 5, wh2: 5
        database.warehouseStockDao().upsert(
            com.example.data.model.WarehouseStock(warehouseId = wh2Id, productId = prod2Id, quantity = 8.0)
        )
        database.productDao().updateQuantity(prod2Id, 8.0)

        val created = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(prod1Id, "بن يماني", "كجم", 4.0, 100.0)),
            warehouseId = wh1.id,
            partyId = cust1Id,
            cashBoxId = box1Id,
            discount = 20.0,
            paidAmount = 100.0,
            isCash = false,
            note = "فاتورة مبيعات أولية",
            referenceNumber = "INV-OLD-1"
        )
        val invId = created.invoice.id
        val txId = created.invoice.transactionId!!
        val originalNum = created.invoice.invoiceNumber

        // Verify post-create state
        assertEquals(380.0, created.invoice.totalAmount, 0.001)
        assertEquals(1100.0, repository.getCashBoxById(box1Id)!!.balance, 0.001)
        assertEquals(280.0, repository.getPartyById(cust1Id)!!.balance, 0.001)

        // Now edit the invoice: move to wh2, change lines to prod1(2 @ 110) + prod2(3 @ 50), switch to CASH in box2, customer 2, discount 10
        val editResult = repository.updateInvoice(
            invoiceId = invId,
            lines = listOf(
                InvoiceLineDraft(prod1Id, "بن يماني", "كجم", 2.0, 110.0),
                InvoiceLineDraft(prod2Id, "عسل سدر", "علبة", 3.0, 50.0)
            ),
            warehouseId = wh2Id,
            partyId = cust2Id,
            cashBoxId = box2Id,
            discount = 10.0,
            paidAmount = null,
            isCash = true,
            note = "فاتورة معدلة",
            referenceNumber = "INV-NEW-9"
        )
        assertTrue(editResult.isSuccess)
        val edited = editResult.getOrThrow()

        // Invoice ID, invoiceNumber, and transactionId are preserved
        assertEquals(invId, edited.invoice.id)
        assertEquals(originalNum, edited.invoice.invoiceNumber)
        assertEquals(txId, edited.invoice.transactionId)
        assertEquals(wh2Id, edited.invoice.warehouseId)
        assertEquals(cust2Id, edited.invoice.partyId)
        assertEquals(box2Id, edited.invoice.cashBoxId)
        assertEquals(PaymentStatus.CASH, edited.invoice.paymentStatus)
        assertEquals(370.0, edited.invoice.subtotal, 0.001) // 220 + 150
        assertEquals(10.0, edited.invoice.discount, 0.001)
        assertEquals(360.0, edited.invoice.totalAmount, 0.001)
        assertEquals(360.0, edited.invoice.paidAmount, 0.001)
        assertEquals(0.0, edited.invoice.remainingAmount, 0.001)
        assertEquals(210.0, edited.invoice.totalCostOfGoods, 0.001) // 2*60 + 3*30
        assertEquals("INV-NEW-9", edited.invoice.referenceNumber)
        assertEquals("فاتورة معدلة", edited.invoice.note)
        assertEquals(2, edited.lines.size)

        // Stock check: wh1 prod1 restored to 5.0; wh2 prod1 = 5.0 - 2.0 = 3.0; wh2 prod2 = 8.0 - 3.0 = 5.0
        val stocks = repository.getAllWarehouseStocksList()
        assertEquals(5.0, stocks.first { it.warehouseId == wh1.id && it.productId == prod1Id }.quantity, 0.001)
        assertEquals(3.0, stocks.first { it.warehouseId == wh2Id && it.productId == prod1Id }.quantity, 0.001)
        assertEquals(5.0, stocks.first { it.warehouseId == wh2Id && it.productId == prod2Id }.quantity, 0.001)
        assertEquals(8.0, repository.getProductById(prod1Id)!!.quantity, 0.001)
        assertEquals(5.0, repository.getProductById(prod2Id)!!.quantity, 0.001)

        // CashBoxes & Parties check: box1 restored to 1000, box2 = 500 + 360 = 860; cust1 = 0, cust2 = 0
        assertEquals(1000.0, repository.getCashBoxById(box1Id)!!.balance, 0.001)
        assertEquals(860.0, repository.getCashBoxById(box2Id)!!.balance, 0.001)
        assertEquals(0.0, repository.getPartyById(cust1Id)!!.balance, 0.001)
        assertEquals(0.0, repository.getPartyById(cust2Id)!!.balance, 0.001)

        // Linked transaction and double-entry journal check
        val tx = database.transactionDao().getTransactionById(txId)!!
        assertEquals(360.0, tx.amount, 0.001)
        assertEquals(box2Id, tx.cashBoxId)
        assertEquals(cust2Id, tx.partyId)
        assertEquals("INV-NEW-9", tx.referenceNumber)

        val jEntries = repository.getJournalEntriesWithLines().filter { it.entry.sourceTransactionId == txId }
        assertEquals(1, jEntries.size)
        assertTrue(jEntries.first().isBalanced)
        assertEquals(360.0 + 210.0, jEntries.first().totalDebit, 0.001)

        val movements = repository.getMovementsForProductList(prod2Id)
        assertEquals(1, movements.size)
        assertEquals(invId, movements.first().invoiceId)
        assertEquals(wh2Id, movements.first().warehouseId)
    }

    @Test
    fun updateInvoice_purchase_recalculatesWeightedCostAndSwitchesCashToCredit() = runBlocking {
        repository.ensureDefaultCurrencies()
        val boxId = database.cashBoxDao().insert(CashBox(name = "الصندوق", balance = 2000.0, isDefault = true))
        val wh = repository.ensureDefaultWarehouse()
        val supplierId = repository.addParty(Party(name = "مورد القهوة", type = PartyType.SUPPLIER))

        // Initial stock: 10 @ cost 50.0 (val = 500)
        val prodId = repository.addProduct(
            Product(name = "قهوة", unit = "كجم", costPrice = 50.0, sellingPrice = 100.0, quantity = 10.0),
            warehouseId = wh.id
        )

        // Purchase 10 @ 70.0 CASH (700) -> qty = 20, box = 1300, cost = (500 + 700) / 20 = 60.0
        val created = repository.recordPurchaseInvoice(
            lines = listOf(InvoiceLineDraft(prodId, "قهوة", "كجم", 10.0, 70.0)),
            warehouseId = wh.id,
            partyId = supplierId,
            cashBoxId = boxId,
            isCash = true
        )
        assertEquals(1300.0, repository.getCashBoxById(boxId)!!.balance, 0.001)
        assertEquals(60.0, repository.getProductById(prodId)!!.costPrice, 0.001)

        // Edit purchase to 10 @ 90.0 CREDIT (900) -> box restored to 2000, supplier = 900, cost = (500 + 900) / 20 = 70.0
        val editResult = repository.updateInvoice(
            invoiceId = created.invoice.id,
            lines = listOf(InvoiceLineDraft(prodId, "قهوة", "كجم", 10.0, 90.0)),
            warehouseId = wh.id,
            partyId = supplierId,
            cashBoxId = null,
            discount = 0.0,
            paidAmount = null,
            isCash = false,
            note = "تعديل شراء لآجل"
        )
        assertTrue(editResult.isSuccess)
        val updated = editResult.getOrThrow().invoice
        assertEquals(created.invoice.invoiceNumber, updated.invoiceNumber)
        assertEquals(PaymentStatus.CREDIT, updated.paymentStatus)
        assertEquals(900.0, updated.totalAmount, 0.001)
        assertEquals(2000.0, repository.getCashBoxById(boxId)!!.balance, 0.001)
        assertEquals(900.0, repository.getPartyById(supplierId)!!.balance, 0.001)

        val updatedProduct = repository.getProductById(prodId)!!
        assertEquals(20.0, updatedProduct.quantity, 0.001)
        assertEquals(70.0, updatedProduct.costPrice, 0.001)

        val jEntries = repository.getJournalEntriesWithLines().filter { it.entry.sourceTransactionId == updated.transactionId }
        assertEquals(1, jEntries.size)
        assertTrue(jEntries.first().isBalanced)
        assertEquals(900.0, jEntries.first().totalDebit, 0.001)
    }

    @Test
    fun updateInvoice_failureRollsBackAtomicallyLeavingOriginalInvoiceIntact() = runBlocking {
        repository.ensureDefaultCurrencies()
        val boxId = database.cashBoxDao().insert(CashBox(name = "الصندوق", balance = 500.0, isDefault = true))
        val wh = repository.ensureDefaultWarehouse()
        val prodId = repository.addProduct(
            Product(name = "سكر", unit = "كيس", costPrice = 40.0, sellingPrice = 60.0, quantity = 10.0),
            warehouseId = wh.id
        )
        val created = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(prodId, "سكر", "كيس", 2.0, 60.0)),
            warehouseId = wh.id,
            cashBoxId = boxId,
            isCash = true
        )

        val failed = repository.updateInvoice(
            invoiceId = created.invoice.id,
            lines = listOf(InvoiceLineDraft(99999L, "صنف غير موجود", "حبة", 1.0, 10.0)),
            warehouseId = wh.id,
            cashBoxId = boxId,
            isCash = true
        )
        assertTrue(failed.isFailure)

        // Original stock, cashBox, and invoice must remain completely intact
        assertEquals(8.0, repository.getProductById(prodId)!!.quantity, 0.001)
        assertEquals(620.0, repository.getCashBoxById(boxId)!!.balance, 0.001)
        val reloaded = database.invoiceDao().getInvoiceWithLinesById(created.invoice.id)
        assertNotNull(reloaded)
        assertEquals(120.0, reloaded!!.invoice.totalAmount, 0.001)
        assertEquals(1, reloaded.lines.size)
        assertEquals(2.0, reloaded.lines.first().quantity, 0.001)
    }

    @Test
    fun invoiceDetailsDialog_showsEditButtonAndInvokesCallback() {
        var editClicked = false
        val sampleInvoice = InvoiceWithLines(
            invoice = Invoice(
                id = 1L,
                invoiceNumber = "SL-1001",
                type = InvoiceType.SALE,
                warehouseId = 1L,
                warehouseName = "المخزن الرئيسي",
                subtotal = 200.0,
                totalAmount = 200.0,
                paidAmount = 200.0,
                paymentStatus = PaymentStatus.CASH
            ),
            lines = listOf(
                InvoiceLineItem(
                    id = 10L,
                    invoiceId = 1L,
                    productId = 2L,
                    productName = "قهوة عربية",
                    unit = "كجم",
                    quantity = 2.0,
                    unitPrice = 100.0,
                    lineTotal = 200.0
                )
            )
        )

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalIsEnglish provides false) {
                    InvoiceDetailsDialog(
                        invoiceWithLines = sampleInvoice,
                        onEdit = { editClicked = true },
                        onDelete = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("edit_invoice_button").assertIsDisplayed().performClick()
        assertTrue(editClicked)
    }

    @Test
    fun createInvoiceDialog_inEditModePrefillsFieldsEditsLineAndSubmitsUpdatedValues() {
        val wh = Warehouse(id = 1L, name = "المخزن الرئيسي", isDefault = true)
        val box = CashBox(id = 1L, name = "الصندوق الرئيسي", balance = 500.0, isDefault = true)
        val customer = Party(id = 7L, name = "أحمد علي", type = PartyType.CUSTOMER)
        val product = Product(id = 3L, name = "بن خولاني", unit = "كجم", costPrice = 50.0, sellingPrice = 80.0, quantity = 15.0)

        val existingInvoice = InvoiceWithLines(
            invoice = Invoice(
                id = 42L,
                invoiceNumber = "SL-1042",
                type = InvoiceType.SALE,
                partyId = customer.id,
                partyName = customer.name,
                warehouseId = wh.id,
                warehouseName = wh.name,
                cashBoxId = box.id,
                subtotal = 160.0,
                discount = 10.0,
                totalAmount = 150.0,
                paidAmount = 100.0,
                remainingAmount = 50.0,
                paymentStatus = PaymentStatus.PARTIAL,
                referenceNumber = "REF-77",
                note = "ملاحظة أصلية"
            ),
            lines = listOf(
                InvoiceLineItem(
                    id = 101L,
                    invoiceId = 42L,
                    productId = product.id,
                    productName = product.name,
                    unit = product.unit,
                    quantity = 2.0,
                    unitPrice = 80.0,
                    lineTotal = 160.0
                )
            )
        )

        var submittedLines: List<InvoiceLineDraft> = emptyList()
        var submittedDiscount = -1.0
        var submittedPaid: Double? = null
        var submittedRef = ""
        var submittedNote = ""

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalIsEnglish provides false) {
                    CreateInvoiceDialog(
                        invoiceType = InvoiceType.SALE,
                        products = listOf(product),
                        warehouses = listOf(wh),
                        warehouseStocks = emptyList(),
                        parties = listOf(customer),
                        cashBoxes = listOf(box),
                        initialInvoice = existingInvoice,
                        onDismiss = {},
                        onConfirm = { lines, _, _, _, discount, paid, _, note, ref ->
                            submittedLines = lines
                            submittedDiscount = discount
                            submittedPaid = paid
                            submittedNote = note
                            submittedRef = ref
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithText("تعديل فاتورة مبيعات (SL-1042)").assertIsDisplayed()

        // Edit existing line 0 quantity from 2 to 5
        composeRule.onNodeWithTag("edit_invoice_line_btn_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("invoice_line_qty_input").performScrollTo().performTextReplacement("5")
        composeRule.onNodeWithTag("add_invoice_line_btn").performScrollTo().performClick()

        // Submit updated invoice
        composeRule.onNodeWithTag("submit_invoice_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(1, submittedLines.size)
        assertEquals(5.0, submittedLines.first().quantity, 0.001)
        assertEquals(80.0, submittedLines.first().unitPrice, 0.001)
        assertEquals(10.0, submittedDiscount, 0.001)
        assertEquals(100.0, submittedPaid ?: -1.0, 0.001)
        assertEquals("REF-77", submittedRef)
        assertEquals("ملاحظة أصلية", submittedNote)
    }
}
