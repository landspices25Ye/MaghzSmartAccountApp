package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.CommandPreprocessor
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchCommandsEngine
import com.example.domain.BatchInternalVerifier
import com.example.domain.PreAiLineInput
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatchCommandResilienceUnitTest {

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
    fun `no false positives on hyphenated SKUs same-amount distinct expenses or block directive with expenses`() = runBlocking {
        val prompt = """
            للعميل خالد بالآجل:
            بعت 2 صنف A-10 بسعر 50
            صرفت 50 بنزين
            صرفت 50 ضيافة
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val preprocessed = preprocessor.processPrompt(
            userPrompt = prompt,
            existingProducts = listOf("صنف A-10"),
            existingWarehouses = listOf("المخزن الرئيسي"),
            existingParties = listOf("خالد")
        )

        val atoms = preprocessed.atomizedCommands
        assertEquals(3, atoms.size)

        // Expense lines must NOT inherit customer or credit mode from block header
        val fuelExpense = atoms[1].parsedIntent!!
        assertEquals(TransactionType.EXPENSE, fuelExpense.transactionType)
        assertEquals(null, fuelExpense.partyName)
        assertEquals(null, fuelExpense.isCash)

        val preAiInputs = atoms.mapIndexed { idx, atom ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = atom.commandText,
                preParsedIntent = atom.parsedIntent!!
            )
        }
        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = preAiInputs,
            existingProducts = listOf("صنف A-10"),
            existingWarehouses = listOf("المخزن الرئيسي"),
            existingParties = listOf("خالد")
        )

        assertFalse("Must not flag hyphenated SKU or distinct expenses as blocking", report.hasBlockingConflicts)
        assertTrue(
            "Must not raise false NEGATIVE_VALUE",
            report.perCommandFindings.values.flatten().none { it.code == "NEGATIVE_VALUE" }
        )
        assertTrue(
            "Must not raise false DUPLICATE_COMMAND for بنزين vs ضيافة",
            report.interCommandConflicts.none { it.code == "DUPLICATE_COMMAND" }
        )
        assertTrue(
            "Must not raise false CONTRADICTORY_PAYMENT_MODE",
            report.perCommandFindings.values.flatten().none { it.code == "CONTRADICTORY_PAYMENT_MODE" }
        )
    }

    @Test
    fun `leading party clause before items parses quantity product and price cleanly`() {
        val intent = LocalAccountingNLP.parse(
            input = "بعت للعميل خالد 5 قهوة بسعر 80",
            availableProducts = listOf("قهوة")
        )
        assertEquals("SALE_INVOICE", intent.action)
        assertEquals("خالد", intent.partyName)
        assertEquals(1, intent.productItems.size)
        assertEquals("قهوة", intent.productItems[0].productName)
        assertEquals(5.0, intent.productItems[0].quantity, 0.001)
        assertEquals(80.0, intent.productItems[0].unitPrice ?: 0.0, 0.001)
    }

    @Test
    fun `execute valid commands and leave conflicting ones unexecuted for post-execution review then bypass and re-run without duplicates`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addParty(Party(name = "أحمد", type = PartyType.CUSTOMER, balance = 1000.0))
        repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)

        val parsed = BatchCommandsEngine.parseBatchItems(
            commands = listOf(
                "قبضت 400 من العميل أحمد",
                "حول 2 قهوة من المخزن الرئيسي إلى المخزن الرئيسي",
                "صرفت 75 ضيافة"
            ),
            defaultCurrencySymbol = "ر.س",
            defaultCashBoxName = box.name,
            availableCategories = emptyList(),
            availableProducts = listOf("قهوة"),
            availableWarehouses = listOf(mainWh.name)
        )
        val (verified, reportBefore) = BatchInternalVerifier.verifyCompiledBatch(
            items = parsed,
            products = repository.getAllProductsList(),
            warehouses = repository.getAllWarehousesList(),
            warehouseStocks = repository.getAllWarehouseStocksList(),
            cashBoxes = listOf(box),
            parties = repository.getAllPartiesList()
        )
        assertEquals(VerificationStatus.BLOCKED, reportBefore.status)

        // Step 1: Execute valid commands while leaving conflicting command unexecuted for review
        val firstSummary = BatchCommandsEngine.executeBatch(
            items = verified,
            assistant = assistant,
            repository = repository,
            parties = repository.getAllPartiesList(),
            cashBoxes = listOf(box),
            expenseCategories = emptyList(),
            currencies = repository.getAllCurrenciesList(),
            retryFailedOnly = false,
            enforceInternalVerification = true,
            leaveConflictingUnexecutedForReview = true,
            onProgress = { _, _, _ -> }
        )

        assertEquals(2, firstSummary.successfulCount)
        assertEquals(0, firstSummary.failedCount)
        assertEquals(1, firstSummary.unexecutedForReviewCount)
        assertEquals(1, firstSummary.returnedForReviewItems.size)

        val deferredItem = firstSummary.returnedForReviewItems.first()
        assertEquals(BatchCommandStatus.PENDING, deferredItem.status)
        assertTrue(deferredItem.isLeftUnexecutedForReview)
        assertEquals(2, repository.getAllTransactionsList().size)

        // Step 2: Edit the returned item to a valid command (e.g. an expense) and execute remaining without duplicating succeeded ones
        val repairedText = "صرفت 30 قرطاسية"
        val repairedList = firstSummary.executedItemResults.map { item ->
            if (item.id == deferredItem.id) {
                item.copy(
                    rawText = repairedText,
                    parsedIntent = LocalAccountingNLP.parse(repairedText),
                    isEdited = true,
                    isLeftUnexecutedForReview = false,
                    warnings = emptyList()
                )
            } else item
        }

        val secondSummary = BatchCommandsEngine.executeBatch(
            items = repairedList,
            assistant = assistant,
            repository = repository,
            parties = repository.getAllPartiesList(),
            cashBoxes = listOf(box),
            expenseCategories = emptyList(),
            currencies = repository.getAllCurrenciesList(),
            retryFailedOnly = true,
            enforceInternalVerification = true,
            leaveConflictingUnexecutedForReview = false,
            onProgress = { _, _, _ -> }
        )

        assertEquals(3, secondSummary.successfulCount)
        assertEquals(0, secondSummary.returnedForReviewItems.size)
        // Must have exactly 3 transactions total (no duplicates of the first 2!)
        assertEquals(3, repository.getAllTransactionsList().size)
    }

    @Test
    fun `bypassing a critical warning item clears blocking state and executes it cleanly`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        repository.ensureDefaultWarehouse()

        val parsed = BatchCommandsEngine.parseBatchItems(
            commands = listOf("صرفت 50 بنزين بتاريخ 20-08-2026 نقداً بالآجل"),
            defaultCurrencySymbol = "ر.س",
            defaultCashBoxName = box.name,
            availableCategories = emptyList()
        )
        // Simulate a critical warning attached to an item, then user clicks Bypass
        val (verified, reportBefore) = BatchInternalVerifier.verifyCompiledBatch(
            items = parsed.map {
                it.copy(
                    warnings = listOf(
                        com.example.domain.BatchCommandWarning(
                            message = "تنبيه تجريبي",
                            severity = com.example.domain.ConflictSeverity.CRITICAL,
                            code = "TEST_CRITICAL"
                        )
                    )
                )
            },
            products = emptyList(),
            warehouses = repository.getAllWarehousesList(),
            warehouseStocks = emptyList(),
            cashBoxes = listOf(box),
            parties = emptyList()
        )
        // Re-verify using a real critical case (self-contradiction on invoice or bypassed item)
        val bypassed = verified.map { it.copy(isBypassed = true) }
        assertFalse(bypassed[0].hasBlockingWarning)

        val (_, reportAfterBypass) = BatchInternalVerifier.verifyCompiledBatch(
            items = bypassed,
            products = emptyList(),
            warehouses = repository.getAllWarehousesList(),
            warehouseStocks = emptyList(),
            cashBoxes = listOf(box),
            parties = emptyList()
        )
        assertFalse(reportAfterBypass.hasBlockingConflicts)

        val summary = BatchCommandsEngine.executeBatch(
            items = bypassed,
            assistant = assistant,
            repository = repository,
            parties = emptyList(),
            cashBoxes = listOf(box),
            expenseCategories = emptyList(),
            currencies = repository.getAllCurrenciesList(),
            retryFailedOnly = false,
            enforceInternalVerification = true,
            onProgress = { _, _, _ -> }
        )

        assertEquals(1, summary.successfulCount)
        assertEquals(1, repository.getAllTransactionsList().size)
    }
}
