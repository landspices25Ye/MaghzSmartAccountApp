package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingTaxonomy
import com.example.ai.ChatReportEngine
import com.example.ai.ChatReportKind
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
import com.example.localization.displayTitle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmartIntentTaxonomyAndReportsTest {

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
    fun `customer receipt bilingual synonyms map consistently to CUSTOMER_RECEIPT`() {
        val arabicPrompts = listOf(
            "سند قبض عميل خالد 500",
            "قبض عميل خالد 500",
            "استلام من زبون علي 300",
            "قبض من زبون محمد 450",
            "سند قبض 250 من الزبون سارة",
            "إيصال قبض من العميل مازن 600"
        )
        arabicPrompts.forEach { prompt ->
            val parsed = LocalAccountingNLP.parse(prompt)
            assertEquals("Failed prompt action for: $prompt", "TRANSACTION", parsed.action)
            assertEquals("Failed type for: $prompt", TransactionType.CUSTOMER_RECEIPT, parsed.transactionType)
            assertTrue("Amount should be > 0 for: $prompt", parsed.amount > 0.0)
        }

        val englishPrompt = LocalAccountingNLP.parse("receipt voucher 250 from customer Sara")
        assertEquals("TRANSACTION", englishPrompt.action)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, englishPrompt.transactionType)
        assertEquals(250.0, englishPrompt.amount, 0.001)
    }

    @Test
    fun `opening balance terminology replaces new customer debt cleanly`() {
        assertEquals("رصيد افتتاحي", TransactionType.CUSTOMER_NEW_DEBIT.titleAr)
        assertEquals("Opening Balance", TransactionType.CUSTOMER_NEW_DEBIT.displayTitle(true))
        assertEquals("رصيد افتتاحي", TransactionType.CUSTOMER_NEW_DEBIT.displayTitle(false))

        val arCust = LocalAccountingNLP.parse("رصيد افتتاحي على العميل خالد 1000")
        assertEquals("TRANSACTION", arCust.action)
        assertEquals(TransactionType.CUSTOMER_NEW_DEBIT, arCust.transactionType)
        assertEquals(1000.0, arCust.amount, 0.001)

        val enCust = LocalAccountingNLP.parse("opening balance 800 for customer Ali")
        assertEquals("TRANSACTION", enCust.action)
        assertEquals(TransactionType.CUSTOMER_NEW_DEBIT, enCust.transactionType)
        assertEquals(800.0, enCust.amount, 0.001)

        val arSupp = LocalAccountingNLP.parse("رصيد افتتاحي للمورد مؤسسة الأمل 1500")
        assertEquals("TRANSACTION", arSupp.action)
        assertEquals(TransactionType.SUPPLIER_NEW_CREDIT, arSupp.transactionType)
        assertEquals(1500.0, arSupp.amount, 0.001)
    }

    @Test
    fun `vouchers and invoices remain strictly separated in routing and execution`() = runBlocking {
        val now = System.currentTimeMillis()
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val mainWh = repository.ensureDefaultWarehouse()

        val custId = repository.addParty(Party(name = "شركة النور", type = PartyType.CUSTOMER))
        val suppId = repository.addParty(Party(name = "مورد البن", type = PartyType.SUPPLIER))

        val coffeeId = repository.addProduct(
            Product(
                name = "قهوة عربية",
                unit = "كرتون",
                costPrice = 50.0,
                sellingPrice = 90.0,
                quantity = 30.0
            ),
            warehouseId = mainWh.id
        )

        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 500.0,
                cashBoxId = mainBox.id,
                partyId = custId,
                description = "سند قبض من شركة النور",
                timestamp = now - 60_000L
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.SUPPLIER_PAYMENT,
                amount = 200.0,
                cashBoxId = mainBox.id,
                partyId = suppId,
                description = "سند صرف لمورد البن",
                timestamp = now - 30_000L
            )
        )

        val saleInv = repository.recordSaleInvoice(
            lines = listOf(
                InvoiceLineDraft(
                    productId = coffeeId,
                    productName = "قهوة عربية",
                    unit = "كرتون",
                    quantity = 10.0,
                    unitPrice = 90.0
                )
            ),
            warehouseId = mainWh.id,
            partyId = custId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 900.0,
            isCash = true
        )
        val purchInv = repository.recordPurchaseInvoice(
            lines = listOf(
                InvoiceLineDraft(
                    productId = coffeeId,
                    productName = "قهوة عربية",
                    unit = "كرتون",
                    quantity = 8.0,
                    unitPrice = 50.0
                )
            ),
            warehouseId = mainWh.id,
            partyId = suppId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 400.0,
            isCash = true
        )

        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // 1. Vouchers report must ONLY return the 2 voucher records
        val vouchersPrompt = "تقرير السندات"
        val vouchersRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(vouchersPrompt, nowMillis = now),
            rawInput = vouchersPrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val vouchersPayload = vouchersRes.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, vouchersPayload.kind)
        assertEquals(2, vouchersPayload.totalRowCount)
        assertEquals(500.0, vouchersPayload.totalIn, 0.001)
        assertEquals(200.0, vouchersPayload.totalOut, 0.001)
        assertFalse(AccountingTaxonomy.voucherTxTypes.contains(TransactionType.PRODUCT_SALE))
        assertFalse(AccountingTaxonomy.voucherTxTypes.contains(TransactionType.PRODUCT_PURCHASE))

        // 2. Sales query for specific item & customer during this month -> SALES_PURCHASES_DETAILED
        val itemSalesPrompt = "مبيعات صنف قهوة عربية للعميل شركة النور خلال هذا الشهر"
        val itemSalesIntent = LocalAccountingNLP.parse(
            input = itemSalesPrompt,
            availableParties = parties.map { it.name },
            availableProducts = products.map { it.name },
            nowMillis = now
        )
        val itemSalesRes = ChatReportEngine.executeReport(
            intent = itemSalesIntent,
            rawInput = itemSalesPrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val itemSalesPayload = itemSalesRes.payload!!
        assertEquals(ChatReportKind.SALES_PURCHASES_DETAILED, itemSalesPayload.kind)
        assertEquals(1, itemSalesPayload.totalRowCount)
        assertEquals(900.0, itemSalesPayload.totalIn, 0.001)
        assertEquals(0.0, itemSalesPayload.totalOut, 0.001)
        assertEquals("قهوة عربية", itemSalesPayload.productName)
        assertEquals("شركة النور", itemSalesPayload.partyName)

        // 3. Explicit invoice number query
        val invNum = saleInv.invoice.invoiceNumber
        val invPrompt = "تفاصيل فاتورة رقم $invNum"
        val invRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(invPrompt, nowMillis = now),
            rawInput = invPrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val invPayload = invRes.payload!!
        assertEquals(ChatReportKind.SALES_PURCHASES_DETAILED, invPayload.kind)
        assertEquals(1, invPayload.totalRowCount)
        assertEquals(invNum.uppercase(), invPayload.invoiceNumberFilter)

        // 4. Purchase query for supplier
        val purchPrompt = "مشتريات صنف قهوة عربية من المورد مورد البن خلال هذا الشهر"
        val purchRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(
                input = purchPrompt,
                availableParties = parties.map { it.name },
                availableProducts = products.map { it.name },
                nowMillis = now
            ),
            rawInput = purchPrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val purchPayload = purchRes.payload!!
        assertEquals(ChatReportKind.SALES_PURCHASES_DETAILED, purchPayload.kind)
        assertEquals(1, purchPayload.totalRowCount)
        assertEquals(0.0, purchPayload.totalIn, 0.001)
        assertEquals(400.0, purchPayload.totalOut, 0.001)
        assertNotNull(purchInv.invoice.invoiceNumber)

        // 5. Item movement during a period -> INVENTORY_MOVEMENTS with opening/closing stock card
        val movePrompt = "حركة صنف قهوة عربية خلال هذا الشهر"
        val moveRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(
                input = movePrompt,
                availableProducts = products.map { it.name },
                nowMillis = now
            ),
            rawInput = movePrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val movePayload = moveRes.payload!!
        assertEquals(ChatReportKind.INVENTORY_MOVEMENTS, movePayload.kind)
        assertEquals("قهوة عربية", movePayload.productName)
        assertTrue(movePayload.totalRowCount >= 2)
        assertTrue(
            movePayload.highlights.any { it.contains("بطاقة الصنف") || it.contains("Stock Card") }
        )

        // 6. Smart executive analytics report
        val smartPrompt = "تقرير تحليل ذكي ومؤشرات الأداء"
        val smartRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(smartPrompt, nowMillis = now),
            rawInput = smartPrompt,
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = now
        )
        val smartPayload = smartRes.payload!!
        assertEquals(ChatReportKind.SMART_ANALYTICS, smartPayload.kind)
        assertEquals(900.0, smartPayload.totalIn, 0.001)
        assertTrue(smartPayload.kpis.isNotEmpty())
        assertTrue(smartPayload.visualSeries.isNotEmpty())
        assertTrue(smartPayload.highlights.any { it.contains("قهوة عربية") })
    }
}
