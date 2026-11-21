package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.data.local.AppDatabase
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandStatus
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
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatMultiCommandUnitTest {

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
    fun `chat executes single-line compound commands with Arabic attached waw and prepositions`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addParty(Party(name = "أحمد", type = PartyType.CUSTOMER, balance = 1000.0))
        repository.addParty(Party(name = "سالم", type = PartyType.SUPPLIER, balance = 800.0))

        val initialBalance = box.balance
        val result = assistant.processUserSpeechOrText(
            input = "قبضت من العميل أحمد 500 وصرفت 100 بنزين ثم سددت للمورد سالم 300",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Expected success but got: ${result.reply}", result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(3, result.batchItems.size)
        assertTrue(result.batchItems.all { it.status == BatchCommandStatus.SUCCESS })

        val txs = repository.getAllTransactionsList()
        assertEquals(3, txs.size)
        assertTrue(txs.any { it.type == TransactionType.CUSTOMER_RECEIPT && it.amount == 500.0 })
        assertTrue(txs.any { it.type == TransactionType.EXPENSE && it.amount == 100.0 })
        assertTrue(txs.any { it.type == TransactionType.SUPPLIER_PAYMENT && it.amount == 300.0 })

        val updatedAhmed = repository.getAllPartiesList().first { it.name == "أحمد" }
        val updatedSalem = repository.getAllPartiesList().first { it.name == "سالم" }
        val updatedBox = repository.getAllCashBoxesList().first { it.id == box.id }
        assertEquals(500.0, updatedAhmed.balance, 0.01)
        assertEquals(500.0, updatedSalem.balance, 0.01)
        assertEquals(initialBalance + 500.0 - 100.0 - 300.0, updatedBox.balance, 0.01)
    }

    @Test
    fun `chat keeps multi-item single invoice together without splitting into separate commands`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)
        repository.addProduct(Product(name = "هيل", sellingPrice = 60.0, costPrice = 40.0, quantity = 10.0), mainWh.id)
        repository.addParty(Party(name = "خالد", type = PartyType.CUSTOMER, balance = 0.0))

        val result = assistant.processUserSpeechOrText(
            input = "بعت 3 قهوة بسعر 80 و 2 هيل بسعر 60 للعميل خالد نقداً",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Expected success but got: ${result.reply}", result.isSuccess)
        assertEquals("SALE_INVOICE", result.actionType)
        assertTrue(result.batchItems.isEmpty())

        val invoices = repository.getAllInvoicesList()
        assertEquals(1, invoices.size)
        assertEquals(360.0, invoices.first().totalAmount, 0.01)
        val lines = repository.getAllInvoiceLinesList()
        assertEquals(2, lines.size)
    }

    @Test
    fun `chat handles chained entity creation with opening date pronoun invoice and expense on one line`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)

        val result = assistant.processUserSpeechOrText(
            input = "أضف عميل ماجد برصيد 1000 بتاريخ 01-05-2026 وبعت له 2 قهوة بسعر 80؛ صرفت 50 ضيافة",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Expected success but got: ${result.reply}", result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(3, result.batchItems.size)
        assertTrue(result.batchItems.all { it.status == BatchCommandStatus.SUCCESS })

        val majed = repository.getAllPartiesList().firstOrNull { it.name == "ماجد" }
        assertNotNull("Customer ماجد should be created", majed)
        assertEquals(PartyType.CUSTOMER, majed!!.type)
        // Opening balance 1000 + credit/invoice balance or invoice checks
        val majedTxs = repository.getAllTransactionsList().filter { it.partyId == majed.id }
        val openingTx = majedTxs.firstOrNull { it.type == TransactionType.CUSTOMER_NEW_DEBIT }
        assertNotNull("Opening balance transaction should exist", openingTx)
        assertEquals(1000.0, openingTx!!.amount, 0.01)

        val cal = Calendar.getInstance().apply { timeInMillis = openingTx.timestamp }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.MAY, cal.get(Calendar.MONTH))
        assertEquals(1, cal.get(Calendar.DAY_OF_MONTH))

        val invoices = repository.getAllInvoicesList()
        assertEquals(1, invoices.size)
        assertEquals(160.0, invoices.first().totalAmount, 0.01)
        assertEquals(majed.id, invoices.first().partyId)

        assertTrue(
            repository.getAllTransactionsList().any { it.type == TransactionType.EXPENSE && it.amount == 50.0 }
        )
    }

    @Test
    fun `chat executes single-line half-split directive into two customer receipts`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addParty(Party(name = "أحمد", type = PartyType.CUSTOMER, balance = 1000.0))
        repository.addParty(Party(name = "علي", type = PartyType.CUSTOMER, balance = 1000.0))

        val result = assistant.processUserSpeechOrText(
            input = "اقسم 1000 مناصفة بين أحمد وعلي",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Expected success but got: ${result.reply}", result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(2, result.batchItems.size)
        assertTrue(result.batchItems.all { it.status == BatchCommandStatus.SUCCESS })

        val receipts = repository.getAllTransactionsList().filter { it.type == TransactionType.CUSTOMER_RECEIPT }
        assertEquals(2, receipts.size)
        assertTrue(receipts.all { it.amount == 500.0 })
    }

    @Test
    fun `chat multi-line with header directive without colon inherits context and isolates failed command`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahId = repository.addWarehouse(Warehouse(name = "مخزن جدة", isDefault = false))
        repository.addProduct(Product(name = "هيل", sellingPrice = 70.0, costPrice = 40.0, quantity = 0.0), jeddahId)
        repository.addParty(Party(name = "علي", type = PartyType.SUPPLIER, balance = 0.0))
        repository.addParty(Party(name = "خالد", type = PartyType.CUSTOMER, balance = 0.0))

        val prompt = """
            في مخزن جدة بالآجل
            اشتريت 5 هيل بسعر 40 من المورد علي
            بعت 2 هيل للعميل خالد بسعر 70
            حول 2 صنف غير موجود من مخزن جدة إلى مخزن جدة
        """.trimIndent()

        val result = assistant.processUserSpeechOrText(
            input = prompt,
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Partial success should report isSuccess=true: ${result.reply}", result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(3, result.batchItems.size)
        assertEquals(BatchCommandStatus.SUCCESS, result.batchItems[0].status)
        assertEquals(BatchCommandStatus.SUCCESS, result.batchItems[1].status)
        assertEquals(BatchCommandStatus.FAILED, result.batchItems[2].status)

        val invoices = repository.getAllInvoicesList()
        assertEquals(2, invoices.size)
        assertTrue(invoices.all { it.warehouseId == jeddahId && it.paymentStatus == PaymentStatus.CREDIT })

        val jeddahStocks = repository.getAllWarehouseStocksList().filter { it.warehouseId == jeddahId }
        val cardamonStock = jeddahStocks.firstOrNull()?.quantity ?: 0.0
        assertEquals(3.0, cardamonStock, 0.01)
    }

    @Test
    fun `chat executes warehouse add followed by pronoun warehouse transfer`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        val coffeeId = repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)

        val result = assistant.processUserSpeechOrText(
            input = "أضف مخزن الدمام ثم حول له 3 قهوة من المخزن الرئيسي",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue("Expected success but got: ${result.reply}", result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(2, result.batchItems.size)
        assertTrue(result.batchItems.all { it.status == BatchCommandStatus.SUCCESS })

        val dammamWh = repository.getAllWarehousesList().firstOrNull { it.name == "مخزن الدمام" }
        assertNotNull("Warehouse مخزن الدمام should exist", dammamWh)

        val stocks = repository.getAllWarehouseStocksList().filter { it.productId == coffeeId }
        val mainQty = stocks.firstOrNull { it.warehouseId == mainWh.id }?.quantity ?: -1.0
        val dammamQty = stocks.firstOrNull { it.warehouseId == dammamWh!!.id }?.quantity ?: -1.0
        assertEquals(7.0, mainQty, 0.01)
        assertEquals(3.0, dammamQty, 0.01)
    }
}
