package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.CommandPreprocessor
import com.example.ai.ParsedAccountingIntent
import com.example.ai.ParsedInvoiceItem
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandItem
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchCommandsEngine
import com.example.domain.BatchConflictAnalyzer
import com.example.domain.ConflictSeverity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentAndLargeBatchUnitTest {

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
    fun `preprocessor guarantees zero dropped lines on 36-command large batch`() = runBlocking {
        val preprocessor = CommandPreprocessor()
        val lines = (1..36).map { i ->
            when (i % 3) {
                0 -> "صرفت ${50 + i} ريال مصروف تشغيل رقم $i"
                1 -> "قبضت ${100 + i} ريال من العميل عميل$i"
                else -> "سددت للمورد مورد$i مبلغ ${80 + i} ريال"
            }
        }
        val prompt = lines.joinToString("\n")

        val result = preprocessor.processPrompt(
            userPrompt = prompt,
            defaultCashBoxName = "الصندوق الرئيسي",
            defaultCurrencySymbol = "ر.س",
            defaultWarehouseName = "المخزن الرئيسي"
        )

        assertEquals(36, result.totalSourceLines)
        assertEquals(36, result.coveredSourceLines)
        assertEquals(36, result.atomizedCommands.size)
        result.atomizedCommands.forEachIndexed { idx, cmd ->
            assertNotNull("Parsed intent missing at index $idx", cmd.parsedIntent)
            assertTrue("Line index ${idx + 1} missing", (idx + 1) in cmd.sourceLineIndices)
        }
    }

    @Test
    fun `block directives inherit warehouse customer and credit mode across sub-lines`() = runBlocking {
        val preprocessor = CommandPreprocessor()
        val prompt = """
            في مخزن جدة للعميل خالد بالآجل:
            بعت 5 قهوة بسعر 80
            بعت 2 هيل بسعر 60
        """.trimIndent()

        val result = preprocessor.processPrompt(
            userPrompt = prompt,
            existingProducts = listOf("قهوة", "هيل"),
            existingWarehouses = listOf("المخزن الرئيسي", "مخزن جدة"),
            defaultWarehouseName = "المخزن الرئيسي"
        )

        assertEquals(2, result.atomizedCommands.size)
        for (atom in result.atomizedCommands) {
            val intent = atom.parsedIntent
            assertNotNull(intent)
            assertEquals("SALE_INVOICE", intent!!.action)
            assertEquals("مخزن جدة", intent.warehouseName)
            assertEquals("خالد", intent.partyName)
            assertEquals(false, intent.isCash)
        }
    }

    @Test
    fun `multi-turn session context resolves anaphora references and resets cleanly`() = runBlocking {
        val assistant = AccountingAssistant()
        repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahWh = Warehouse(id = 0, name = "مخزن جدة", isDefault = false)
        val jeddahId = repository.addWarehouse(jeddahWh)

        val p1 = repository.addProduct(Product(name = "قهوة عربية", sellingPrice = 85.0, costPrice = 50.0, quantity = 20.0), jeddahId)
        val p2 = repository.addProduct(Product(name = "هيل", sellingPrice = 60.0, costPrice = 40.0, quantity = 20.0), jeddahId)
        assertTrue(p1 > 0 && p2 > 0)

        val partiesBefore = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // Turn 1 sets customer + warehouse context
        val turn1 = assistant.processUserSpeechOrText(
            input = "بعت 3 قهوة عربية للعميل خالد من مخزن جدة بسعر 85",
            repository = repository,
            existingParties = partiesBefore,
            existingBoxes = boxes,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks
        )
        assertTrue(turn1.isSuccess)
        assertEquals("خالد", assistant.sessionContext.activePartyName)
        assertEquals("مخزن جدة", assistant.sessionContext.activeWarehouseName)

        // Turn 2 uses anaphora "نفس العميل" and "نفس المخزن"
        val turn2 = assistant.processUserSpeechOrText(
            input = "بعت 2 هيل لنفس العميل من نفس المخزن بسعر 60",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(turn2.isSuccess)
        assertTrue(turn2.reply.contains("مخزن جدة"))
        assertTrue(turn2.reply.contains("خالد"))

        assistant.resetSessionContext()
        assertNull(assistant.sessionContext.activePartyName)
        assertNull(assistant.sessionContext.activeWarehouseName)
    }

    @Test
    fun `conflict analyzer tracks cumulative stock across lines and flags real shortfall`() {
        val wh = Warehouse(id = 1, name = "المخزن الرئيسي", isDefault = true)
        val whJeddah = Warehouse(id = 2, name = "مخزن جدة", isDefault = false)
        val coffee = Product(id = 10, name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 0.0)
        val box = CashBox(id = 1, name = "الصندوق الرئيسي", balance = 5000.0, isDefault = true)

        val items = listOf(
            // Line 1: buy 10 -> virtual stock = 10
            BatchCommandItem(
                id = "1",
                rawText = "اشتريت 10 قهوة بسعر 50",
                parsedIntent = ParsedAccountingIntent(
                    action = "PURCHASE_INVOICE",
                    warehouseName = "المخزن الرئيسي",
                    productItems = listOf(ParsedInvoiceItem("قهوة", 10.0, 50.0)),
                    amount = 500.0
                )
            ),
            // Line 2: sell 8 -> virtual stock left = 2 (NO shortfall warning!)
            BatchCommandItem(
                id = "2",
                rawText = "بعت 8 قهوة بسعر 80",
                parsedIntent = ParsedAccountingIntent(
                    action = "SALE_INVOICE",
                    warehouseName = "المخزن الرئيسي",
                    productItems = listOf(ParsedInvoiceItem("قهوة", 8.0, 80.0)),
                    amount = 640.0
                )
            ),
            // Line 3: sell 5 more -> only 2 available -> MUST warn STOCK_SHORTFALL!
            BatchCommandItem(
                id = "3",
                rawText = "بعت 5 قهوة بسعر 80",
                parsedIntent = ParsedAccountingIntent(
                    action = "SALE_INVOICE",
                    warehouseName = "المخزن الرئيسي",
                    productItems = listOf(ParsedInvoiceItem("قهوة", 5.0, 80.0)),
                    amount = 400.0
                )
            ),
            // Line 4: same source & destination warehouse -> CRITICAL
            BatchCommandItem(
                id = "4",
                rawText = "حول 2 قهوة من مخزن جدة إلى مخزن جدة",
                parsedIntent = ParsedAccountingIntent(
                    action = "WAREHOUSE_TRANSFER",
                    warehouseName = "مخزن جدة",
                    targetWarehouseName = "مخزن جدة",
                    productItems = listOf(ParsedInvoiceItem("قهوة", 2.0, null))
                )
            )
        )

        val analyzed = BatchConflictAnalyzer.analyze(
            items = items,
            products = listOf(coffee),
            warehouses = listOf(wh, whJeddah),
            warehouseStocks = emptyList(),
            cashBoxes = listOf(box),
            parties = emptyList()
        )

        assertFalse("Line 2 should not flag shortfall after line 1 purchase", analyzed[1].warnings.any { it.code == "STOCK_SHORTFALL" })
        assertTrue("Line 3 should flag shortfall when exceeding cumulative stock", analyzed[2].warnings.any { it.code == "STOCK_SHORTFALL" })
        assertTrue("Line 4 should flag critical same warehouse transfer", analyzed[3].warnings.any { it.severity == ConflictSeverity.CRITICAL && it.code == "SAME_WAREHOUSE" })
    }

    @Test
    fun `batch isolates failed item completes rest and retries failed only without duplicating succeeded items`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addWarehouse(Warehouse(name = "مخزن جدة"))
        val coffeeId = repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)
        assertTrue(coffeeId > 0)

        val items = listOf(
            BatchCommandItem(
                id = "ok1",
                rawText = "قبضت 500 من العميل فهد",
                parsedIntent = ParsedAccountingIntent(
                    action = "TRANSACTION",
                    transactionType = TransactionType.CUSTOMER_RECEIPT,
                    amount = 500.0,
                    partyName = "فهد",
                    partyType = PartyType.CUSTOMER,
                    cashBoxName = box.name
                )
            ),
            BatchCommandItem(
                id = "fail1",
                rawText = "حول 2 صنف غير موجود من المخزن الرئيسي إلى مخزن جدة",
                parsedIntent = ParsedAccountingIntent(
                    action = "WAREHOUSE_TRANSFER",
                    warehouseName = "المخزن الرئيسي",
                    targetWarehouseName = "مخزن جدة",
                    productItems = listOf(ParsedInvoiceItem("صنف غير موجود", 2.0, null))
                )
            ),
            BatchCommandItem(
                id = "ok2",
                rawText = "صرفت 100 ريال ضيافة",
                parsedIntent = ParsedAccountingIntent(
                    action = "TRANSACTION",
                    transactionType = TransactionType.EXPENSE,
                    amount = 100.0,
                    category = "ضيافة",
                    cashBoxName = box.name
                )
            )
        )

        val firstSummary = BatchCommandsEngine.executeBatch(
            items = items,
            assistant = assistant,
            repository = repository,
            parties = repository.getAllPartiesList(),
            cashBoxes = repository.getAllCashBoxesList(),
            expenseCategories = repository.getAllExpenseCategoriesList(),
            currencies = repository.getAllCurrenciesList(),
            onProgress = { _, _, _ -> }
        )

        assertEquals(3, firstSummary.totalCommands)
        assertEquals(2, firstSummary.successfulCount)
        assertEquals(1, firstSummary.failedCount)
        assertEquals(2, repository.getAllTransactionsList().size)

        // Fix the failed item and retry failed only
        val fixedItems = firstSummary.executedItemResults.map { item ->
            if (item.id == "fail1") {
                item.copy(
                    rawText = "حول 2 قهوة من المخزن الرئيسي إلى مخزن جدة",
                    parsedIntent = ParsedAccountingIntent(
                        action = "WAREHOUSE_TRANSFER",
                        warehouseName = "المخزن الرئيسي",
                        targetWarehouseName = "مخزن جدة",
                        productItems = listOf(ParsedInvoiceItem("قهوة", 2.0, null))
                    ),
                    isEdited = false
                )
            } else item
        }

        val retrySummary = BatchCommandsEngine.executeBatch(
            items = fixedItems,
            assistant = assistant,
            repository = repository,
            parties = repository.getAllPartiesList(),
            cashBoxes = repository.getAllCashBoxesList(),
            expenseCategories = repository.getAllExpenseCategoriesList(),
            currencies = repository.getAllCurrenciesList(),
            retryFailedOnly = true,
            onProgress = { _, _, _ -> }
        )

        assertEquals(3, retrySummary.successfulCount)
        assertEquals(0, retrySummary.failedCount)
        // Crucially, ok1 and ok2 must NOT have been re-executed!
        assertEquals(2, repository.getAllTransactionsList().size)
        assertEquals(1, retrySummary.warehouseTransfersCount)
    }
}
