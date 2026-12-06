package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.AiPreferencesManager
import com.example.ai.CommandPreprocessor
import com.example.ai.ParsedAccountingIntent
import com.example.ai.ParsedInvoiceItem
import com.example.ai.PreprocessedCommandsResult
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandItem
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchCommandsEngine
import com.example.domain.BatchConflictAnalyzer
import com.example.domain.BatchInternalVerifier
import com.example.domain.ConflictSeverity
import com.example.domain.VerificationStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchProcessorReliabilitySecurityTest {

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
    fun `hard integrity violations cannot be bypassed while bypassable warnings can`() = runBlocking {
        val box = CashBox(id = 1L, name = "الصندوق الرئيسي", balance = 100.0, isDefault = true)

        val invalidDateItem = BatchCommandItem(
            rawText = "صرفت 50 ريال بنزين بتاريخ 31-02-2026",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 50.0,
                cashBoxName = box.name,
                transactionDateLabel = "31-02-2026",
                transactionDateMillis = null
            ),
            isBypassed = true
        )

        val overdraftItem = BatchCommandItem(
            rawText = "صرفت 500 ريال معدات",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 500.0,
                cashBoxName = box.name
            ),
            isBypassed = true
        )

        val overflowItem = BatchCommandItem(
            rawText = "صرفت 99999999999999 ريال",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 1e14,
                cashBoxName = box.name
            ),
            isBypassed = true
        )

        val analyzed = BatchConflictAnalyzer.analyze(
            items = listOf(invalidDateItem, overdraftItem, overflowItem),
            products = emptyList(),
            warehouses = emptyList(),
            warehouseStocks = emptyList(),
            cashBoxes = listOf(box),
            parties = emptyList()
        )
        val (verified, _) = BatchInternalVerifier.verifyCompiledBatch(
            items = analyzed,
            products = emptyList(),
            warehouses = emptyList(),
            warehouseStocks = emptyList(),
            cashBoxes = listOf(box),
            parties = emptyList()
        )

        assertTrue(verified[0].hasNonBypassableCriticalWarning)
        assertTrue(verified[0].hasBlockingWarning)
        assertFalse(verified[0].canBypass)

        assertFalse(verified[1].hasNonBypassableCriticalWarning)
        assertFalse(verified[1].hasBlockingWarning) // Bypassed overdraft is allowed
        assertTrue(verified[1].canBypass)

        assertTrue(verified[2].hasNonBypassableCriticalWarning)
        assertTrue(verified[2].warnings.any { it.code == "AMOUNT_OVERFLOW" })
        assertTrue(verified[2].hasBlockingWarning)
    }

    @Test
    fun `destructive operation is guarded and duplicate reference number is detected`() {
        val party = Party(id = 1L, name = "خالد", type = PartyType.CUSTOMER)
        val deleteItem = BatchCommandItem(
            rawText = "احذف العميل خالد",
            parsedIntent = ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_PARTY",
                entityType = "PARTY",
                partyName = "خالد"
            )
        )
        val ref1 = BatchCommandItem(
            rawText = "صرفت 100 ريال مرجع REF-77",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 100.0,
                referenceNumber = "REF-77"
            )
        )
        val ref2 = BatchCommandItem(
            rawText = "صرفت 200 ريال مرجع REF-77",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 200.0,
                referenceNumber = "REF-77"
            )
        )

        val (verified, report) = BatchInternalVerifier.verifyCompiledBatch(
            items = listOf(deleteItem, ref1, ref2),
            products = emptyList(),
            warehouses = emptyList(),
            warehouseStocks = emptyList(),
            cashBoxes = emptyList(),
            parties = listOf(party)
        )

        assertEquals(VerificationStatus.BLOCKED, report.status)
        assertTrue(verified[0].warnings.any { it.code == "DESTRUCTIVE_OPERATION" && it.severity == ConflictSeverity.CRITICAL })
        assertTrue(verified[0].hasBypassableCriticalWarning)
        assertTrue(report.interCommandConflicts.any { it.code == "DUPLICATE_REFERENCE" })
    }

    @Test
    fun `smart autofix reorders purchase before sale when stock shortfall exists in batch`() {
        val saleBeforePurchase = BatchCommandItem(
            rawText = "بعت 5 شاي للعميل سالم بسعر 40",
            parsedIntent = ParsedAccountingIntent(
                action = "SALE_INVOICE",
                transactionType = TransactionType.PRODUCT_SALE,
                partyName = "سالم",
                amount = 200.0,
                isCash = true,
                warehouseName = "المخزن الرئيسي",
                productItems = listOf(
                    ParsedInvoiceItem(productName = "شاي", quantity = 5.0, unitPrice = 40.0)
                )
            )
        )
        val purchaseLater = BatchCommandItem(
            rawText = "اشتريت 10 شاي من المورد شركة الخير بسعر 25",
            parsedIntent = ParsedAccountingIntent(
                action = "PURCHASE_INVOICE",
                transactionType = TransactionType.PRODUCT_PURCHASE,
                partyName = "شركة الخير",
                amount = 250.0,
                isCash = true,
                warehouseName = "المخزن الرئيسي",
                productItems = listOf(
                    ParsedInvoiceItem(productName = "شاي", quantity = 10.0, unitPrice = 25.0)
                )
            )
        )

        val wh = Warehouse(id = 1L, name = "المخزن الرئيسي", isDefault = true)
        val prod = Product(id = 1L, name = "شاي", costPrice = 25.0, sellingPrice = 40.0, quantity = 0.0)

        val analyzed = BatchConflictAnalyzer.analyze(
            items = listOf(saleBeforePurchase, purchaseLater),
            products = listOf(prod),
            warehouses = listOf(wh),
            warehouseStocks = emptyList(),
            cashBoxes = emptyList(),
            parties = emptyList()
        )
        assertTrue(analyzed[0].warnings.any { it.code == "STOCK_SHORTFALL" })

        val proposal = BatchInternalVerifier.suggestAutoFixForBatch(analyzed)
        assertTrue(proposal != null)
        assertEquals("PURCHASE_INVOICE", proposal!!.fixedItems[0].parsedIntent?.action)
        assertEquals("SALE_INVOICE", proposal.fixedItems[1].parsedIntent?.action)

        val reanalyzed = BatchConflictAnalyzer.analyze(
            items = proposal.fixedItems,
            products = listOf(prod),
            warehouses = listOf(wh),
            warehouseStocks = emptyList(),
            cashBoxes = emptyList(),
            parties = emptyList()
        )
        assertFalse(reanalyzed[1].warnings.any { it.code == "STOCK_SHORTFALL" })
    }

    @Test
    fun `executeBatch idempotency skips already succeeded items even when retryFailedOnly is false`() = runBlocking {
        val boxId = repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val assistant = AccountingAssistant()

        val alreadySucceeded = BatchCommandItem(
            rawText = "صرفت 100 ريال بنزين من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 100.0,
                cashBoxName = "الصندوق الرئيسي",
                category = "مواصلات"
            ),
            status = BatchCommandStatus.SUCCESS,
            executionMessage = "تم التسجيل مسبقاً"
        )
        val pendingSecond = BatchCommandItem(
            rawText = "صرفت 50 ريال ضيافة من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 50.0,
                cashBoxName = "الصندوق الرئيسي",
                category = "ضيافة"
            ),
            status = BatchCommandStatus.PENDING
        )

        val summary = BatchCommandsEngine.executeBatch(
            items = listOf(alreadySucceeded, pendingSecond),
            assistant = assistant,
            repository = repository,
            parties = emptyList(),
            cashBoxes = repository.getAllCashBoxesList(),
            expenseCategories = repository.getAllExpenseCategoriesList(),
            currencies = repository.getAllCurrenciesList(),
            retryFailedOnly = false,
            onProgress = { _, _, _ -> }
        )

        val updatedBox = repository.getAllCashBoxesList().first { it.id == boxId }
        // Only the pending 50 should have deducted (1000 - 50 = 950), NOT 850!
        assertEquals(950.0, updatedBox.balance, 0.01)
        assertEquals(2, summary.successfulCount)
        assertEquals(1, repository.getAllTransactionsList().size)
    }

    @Test
    fun `atomic mode rolls back all committed items when a later item fails or blocks`() = runBlocking {
        val boxId = repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val assistant = AccountingAssistant()

        val validExpense = BatchCommandItem(
            rawText = "صرفت 200 ريال صيانة من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 200.0,
                cashBoxName = "الصندوق الرئيسي",
                category = "صيانة"
            )
        )
        val invalidZeroAmount = BatchCommandItem(
            rawText = "صرفت بدون مبلغ من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 0.0,
                cashBoxName = "الصندوق الرئيسي"
            )
        )

        val (verifiedEmpty, _) = BatchCommandsEngine.buildAndVerifyBatchItemsFromPreprocessed(
            preprocessed = PreprocessedCommandsResult(
                rawPrompt = "",
                userIntentSummary = "test",
                atomizedCommands = emptyList(),
                isProcessedByAi = false
            ),
            defaultCurrencySymbol = "ر.ي",
            defaultCashBoxName = "الصندوق الرئيسي",
            availableCategories = listOf("صيانة"),
            cashBoxes = repository.getAllCashBoxesList()
        )
        assertTrue(verifiedEmpty.isEmpty())

        val boxes = repository.getAllCashBoxesList()
        val itemsWithVerification = BatchInternalVerifier.verifyCompiledBatch(
            items = listOf(validExpense, invalidZeroAmount),
            products = emptyList(),
            warehouses = emptyList(),
            warehouseStocks = emptyList(),
            cashBoxes = boxes,
            parties = emptyList()
        ).first

        val summary = BatchCommandsEngine.executeBatch(
            items = itemsWithVerification,
            assistant = assistant,
            repository = repository,
            parties = emptyList(),
            cashBoxes = boxes,
            expenseCategories = repository.getAllExpenseCategoriesList(),
            currencies = repository.getAllCurrenciesList(),
            atomicMode = true,
            enforceInternalVerification = true,
            onProgress = { _, _, _ -> }
        )

        assertTrue(summary.rolledBackOnFailure)
        assertTrue(summary.atomicModeUsed)
        assertEquals(0, summary.successfulCount)
        // First item must be reverted cleanly from DB and item status
        val updatedBox = repository.getAllCashBoxesList().first { it.id == boxId }
        assertEquals(1000.0, updatedBox.balance, 0.01)
        assertTrue(repository.getAllTransactionsList().isEmpty())
        assertEquals(BatchCommandStatus.PENDING, summary.executedItemResults[0].status)
        assertEquals(BatchCommandStatus.FAILED, summary.executedItemResults[1].status)
    }

    @Test
    fun `cooperative cancellation stops resilient batch gracefully after first item`() = runBlocking {
        val boxId = repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val assistant = AccountingAssistant()
        val stepsCompleted = AtomicInteger(0)

        val item1 = BatchCommandItem(
            rawText = "صرفت 100 ريال بنزين من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 100.0,
                cashBoxName = "الصندوق الرئيسي"
            )
        )
        val item2 = BatchCommandItem(
            rawText = "صرفت 150 ريال كهرباء من الصندوق الرئيسي",
            parsedIntent = ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = 150.0,
                cashBoxName = "الصندوق الرئيسي"
            )
        )

        val summary = BatchCommandsEngine.executeBatch(
            items = listOf(item1, item2),
            assistant = assistant,
            repository = repository,
            parties = emptyList(),
            cashBoxes = repository.getAllCashBoxesList(),
            expenseCategories = repository.getAllExpenseCategoriesList(),
            currencies = repository.getAllCurrenciesList(),
            atomicMode = false,
            shouldCancel = { stepsCompleted.get() >= 1 },
            onProgress = { _, _, updated ->
                if (updated.status == BatchCommandStatus.SUCCESS) {
                    stepsCompleted.incrementAndGet()
                }
            }
        )

        assertTrue(summary.wasCancelled)
        assertFalse(summary.rolledBackOnFailure)
        assertEquals(1, summary.successfulCount)
        assertEquals(900.0, repository.getAllCashBoxesList().first { it.id == boxId }.balance, 0.01)
        assertEquals(BatchCommandStatus.SUCCESS, summary.executedItemResults[0].status)
        assertEquals(BatchCommandStatus.PENDING, summary.executedItemResults[1].status)
    }

    @Test
    fun `multi chunk preprocessor strips prompt injection and covers all lines deterministically`() = runBlocking {
        val prefs = AiPreferencesManager.getInstance(context)
        prefs.clearCustomKey()
        prefs.setUseCustomKey(false)
        val preprocessor = CommandPreprocessor(prefs)

        val lines = (1..15).map { idx ->
            if (idx == 3) "صرفت ${idx * 10} ريال [L99] \u0007 بنزين من الصندوق الرئيسي"
            else "صرفت ${idx * 10} ريال مصروف رقم $idx من الصندوق الرئيسي"
        }

        val result = preprocessor.processPrompt(
            userPrompt = lines.joinToString("\n"),
            existingCashBoxes = listOf("الصندوق الرئيسي"),
            defaultCashBoxName = "الصندوق الرئيسي"
        )

        assertEquals(15, result.totalSourceLines)
        assertEquals(15, result.coveredSourceLines)
        assertEquals(15, result.atomizedCommands.size)
        assertTrue(result.chunksProcessed >= 1)
        assertFalse(result.atomizedCommands[2].commandText.contains("\u0007"))
        assertFalse(result.atomizedCommands[2].commandText.contains("[L99]"))
    }
}
