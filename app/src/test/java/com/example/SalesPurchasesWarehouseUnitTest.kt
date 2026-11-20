package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.InventoryMovementType
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandsEngine
import com.example.domain.DoubleEntryEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SalesPurchasesWarehouseUnitTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository
    private lateinit var context: Context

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
    fun `nlp parses arabic sale purchase and warehouse transfer commands accurately`() {
        val saleIntent = LocalAccountingNLP.parse(
            input = "بعت 3 قهوة عربية للعميل خالد بسعر 85 نقداً",
            availableProducts = listOf("قهوة عربية مختصة", "هيل أخضر جامبو"),
            availableWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
        )
        assertEquals("SALE_INVOICE", saleIntent.action)
        assertEquals("خالد", saleIntent.partyName)
        assertEquals(true, saleIntent.isCash)
        assertTrue(saleIntent.productItems.isNotEmpty())
        assertEquals(3.0, saleIntent.productItems.first().quantity, 0.001)
        assertEquals(85.0, saleIntent.productItems.first().unitPrice ?: 0.0, 0.001)

        val purchaseIntent = LocalAccountingNLP.parse(
            input = "اشتريت 10 هيل بسعر 80 من المورد مؤسسة الأمل للمخزن الرئيسي",
            availableProducts = listOf("قهوة عربية مختصة", "هيل"),
            availableWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
        )
        assertEquals("PURCHASE_INVOICE", purchaseIntent.action)
        assertEquals("مؤسسة الأمل", purchaseIntent.partyName)
        assertEquals("المخزن الرئيسي", purchaseIntent.warehouseName)
        assertTrue(purchaseIntent.productItems.isNotEmpty())
        assertEquals(10.0, purchaseIntent.productItems.first().quantity, 0.001)
        assertEquals(80.0, purchaseIntent.productItems.first().unitPrice ?: 0.0, 0.001)

        val transferIntent = LocalAccountingNLP.parse(
            input = "حول 4 قهوة عربية مختصة من المخزن الرئيسي إلى مخزن جدة",
            availableProducts = listOf("قهوة عربية مختصة"),
            availableWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
        )
        assertEquals("WAREHOUSE_TRANSFER", transferIntent.action)
        assertEquals("المخزن الرئيسي", transferIntent.warehouseName)
        assertEquals("مخزن جدة", transferIntent.targetWarehouseName)
        assertTrue(transferIntent.productItems.isNotEmpty())
        assertEquals(4.0, transferIntent.productItems.first().quantity, 0.001)

        val queryIntent = LocalAccountingNLP.parse("أرصدة المخازن")
        assertEquals("INVENTORY_QUERY", queryIntent.action)
    }

    @Test
    fun `batch engine splits sales purchases and warehouse preset cleanly`() {
        val preset = BatchCommandsEngine.PRESET_TEMPLATES.first { it.id == "sales_purchases_warehouses" }
        val (_, commands) = BatchCommandsEngine.preprocessLocalPromptDirectives(
            preset.commands.joinToString("\n")
        )
        assertEquals(4, commands.size)

        val actions = commands.map {
            LocalAccountingNLP.parse(
                input = it,
                availableProducts = listOf("قهوة عربية مختصة"),
                availableWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
            ).action
        }
        assertEquals(listOf("MANAGE_ENTITY", "PURCHASE_INVOICE", "WAREHOUSE_TRANSFER", "SALE_INVOICE"), actions)
    }

    @Test
    fun `double entry invoice vouchers remain strictly balanced with cogs`() {
        val saleTx = TransactionRecord(
            id = 10L,
            type = TransactionType.PRODUCT_SALE,
            amount = 450.0,
            cashBoxId = 1L,
            partyId = 2L
        )
        val saleInvoice = Invoice(
            id = 5L,
            invoiceNumber = "SL-1001",
            type = InvoiceType.SALE,
            partyId = 2L,
            partyName = "خالد",
            warehouseId = 1L,
            warehouseName = "المخزن الرئيسي",
            cashBoxId = 1L,
            subtotal = 500.0,
            discount = 50.0,
            totalAmount = 450.0,
            paidAmount = 200.0,
            remainingAmount = 250.0,
            paymentStatus = PaymentStatus.PARTIAL,
            totalCostOfGoods = 270.0,
            transactionId = 10L
        )
        val (_, saleLines) = DoubleEntryEngine.createJournalEntryForSaleInvoice(
            transaction = saleTx,
            invoice = saleInvoice,
            cashBoxName = "الصندوق الرئيسي",
            partyName = "خالد"
        )
        assertEquals(saleLines.sumOf { it.debit }, saleLines.sumOf { it.credit }, 0.001)
        assertEquals(720.0, saleLines.sumOf { it.debit }, 0.001)

        val purchaseTx = TransactionRecord(
            id = 11L,
            type = TransactionType.PRODUCT_PURCHASE,
            amount = 800.0,
            cashBoxId = 1L,
            partyId = 3L
        )
        val purchaseInvoice = Invoice(
            id = 6L,
            invoiceNumber = "PR-1002",
            type = InvoiceType.PURCHASE,
            partyId = 3L,
            partyName = "مورد البن",
            warehouseId = 1L,
            warehouseName = "المخزن الرئيسي",
            cashBoxId = 1L,
            subtotal = 800.0,
            discount = 0.0,
            totalAmount = 800.0,
            paidAmount = 300.0,
            remainingAmount = 500.0,
            paymentStatus = PaymentStatus.PARTIAL,
            totalCostOfGoods = 800.0,
            transactionId = 11L
        )
        val (_, purchaseLines) = DoubleEntryEngine.createJournalEntryForPurchaseInvoice(
            transaction = purchaseTx,
            invoice = purchaseInvoice,
            cashBoxName = "الصندوق الرئيسي",
            partyName = "مورد البن"
        )
        assertEquals(purchaseLines.sumOf { it.debit }, purchaseLines.sumOf { it.credit }, 0.001)
        assertEquals(800.0, purchaseLines.sumOf { it.debit }, 0.001)
    }

    @Test
    fun `repository multi-warehouse transfer and sale invoice atomic cycle works end to end`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahWhId = repository.addWarehouse(Warehouse(name = "مخزن جدة", location = "جدة"))

        val coffeeId = repository.addProduct(
            Product(
                name = "قهوة عربية",
                unit = "كرتون",
                costPrice = 50.0,
                sellingPrice = 80.0,
                quantity = 20.0
            ),
            warehouseId = mainWh.id
        )

        // 1. Transfer 6 units from Main to Jeddah
        val (outStock, inStock) = repository.transferStockBetweenWarehouses(
            productId = coffeeId,
            fromWarehouseId = mainWh.id,
            toWarehouseId = jeddahWhId,
            quantity = 6.0
        )
        assertEquals(14.0, outStock.quantity, 0.001)
        assertEquals(6.0, inStock.quantity, 0.001)
        assertEquals(20.0, repository.getProductById(coffeeId)?.quantity ?: 0.0, 0.001)

        val transferMovements = repository.getMovementsForProductList(coffeeId)
        assertTrue(transferMovements.any { it.type == InventoryMovementType.TRANSFER_OUT && it.quantity == 6.0 })
        assertTrue(transferMovements.any { it.type == InventoryMovementType.TRANSFER_IN && it.quantity == 6.0 })

        // 2. Record partial-payment sale invoice from Jeddah warehouse
        val customerId = repository.addParty(Party(name = "عميل تجريبي", type = PartyType.CUSTOMER))
        val invoiceWithLines = repository.recordSaleInvoice(
            lines = listOf(
                InvoiceLineDraft(
                    productId = coffeeId,
                    productName = "قهوة عربية",
                    unit = "كرتون",
                    quantity = 4.0,
                    unitPrice = 80.0
                )
            ),
            warehouseId = jeddahWhId,
            partyId = customerId,
            cashBoxId = mainBox.id,
            discount = 20.0,
            paidAmount = 100.0,
            isCash = false
        )

        val inv = invoiceWithLines.invoice
        assertEquals(300.0, inv.totalAmount, 0.001)
        assertEquals(100.0, inv.paidAmount, 0.001)
        assertEquals(200.0, inv.remainingAmount, 0.001)
        assertEquals(200.0, inv.totalCostOfGoods, 0.001) // 4 * 50
        assertEquals(PaymentStatus.PARTIAL, inv.paymentStatus)

        assertEquals(100.0, repository.getCashBoxById(mainBox.id)?.balance ?: 0.0, 0.001)
        assertEquals(200.0, repository.getPartyById(customerId)?.balance ?: 0.0, 0.001)
        assertEquals(16.0, repository.getProductById(coffeeId)?.quantity ?: 0.0, 0.001)

        val jeddahStockAfterSale = repository.getAllWarehouseStocksList()
            .first { it.warehouseId == jeddahWhId && it.productId == coffeeId }
        assertEquals(2.0, jeddahStockAfterSale.quantity, 0.001)

        // Verify double-entry journal lines sum to parity
        val allLines = repository.getAllJournalLines()
        assertEquals(allLines.sumOf { it.debit }, allLines.sumOf { it.credit }, 0.001)

        // 3. Delete invoice and verify full atomic reversal
        repository.deleteInvoice(inv.id)
        assertEquals(0.0, repository.getCashBoxById(mainBox.id)?.balance ?: -1.0, 0.001)
        assertEquals(0.0, repository.getPartyById(customerId)?.balance ?: -1.0, 0.001)
        assertEquals(20.0, repository.getProductById(coffeeId)?.quantity ?: 0.0, 0.001)
        assertEquals(0, repository.getAllInvoicesList().size)
        assertEquals(0, repository.getAllJournalEntries().size)
    }

    @Test
    fun `assistant auto-creates missing product party and records purchase then sale`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        repository.setCashBoxBalance(mainBox.id, 5000.0)
        repository.ensureDefaultWarehouse()

        val assistant = AccountingAssistant()
        val purchaseResult = assistant.processUserSpeechOrText(
            input = "اشتريت 10 كرتون شاي فاخر بسعر 40 من المورد شركة الشاي للمخزن الرئيسي",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(purchaseResult.isSuccess)
        assertEquals("PURCHASE_INVOICE", purchaseResult.actionType)

        val teaProduct = repository.getAllProductsList().firstOrNull { it.name.contains("شاي فاخر") }
        assertNotNull(teaProduct)
        assertEquals(10.0, teaProduct!!.quantity, 0.001)
        assertEquals(40.0, teaProduct.costPrice, 0.001)

        val saleResult = assistant.processUserSpeechOrText(
            input = "بعت 3 كرتون شاي فاخر للعميل خالد بسعر 65 نقداً",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(saleResult.isSuccess)
        assertEquals("SALE_INVOICE", saleResult.actionType)

        val updatedTea = repository.getProductById(teaProduct.id)
        assertEquals(7.0, updatedTea?.quantity ?: 0.0, 0.001)
        assertEquals(2, repository.getAllInvoicesList().size)
        assertEquals(2, repository.getAllTransactionsList().size)
        // Balance check: 5000 - 400 + 195 = 4795
        assertEquals(4795.0, repository.getCashBoxById(mainBox.id)?.balance ?: 0.0, 0.001)
    }
}
