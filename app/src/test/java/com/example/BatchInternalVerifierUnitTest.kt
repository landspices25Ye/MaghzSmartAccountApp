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
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchCommandsEngine
import com.example.domain.BatchInternalVerifier
import com.example.domain.PreAiLineInput
import com.example.domain.VerificationStage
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
class BatchInternalVerifierUnitTest {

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
    fun `pre-AI verification inspects each command individually and blocks malformed lines before smart engine`() = runBlocking {
        val prompt = """
            صرفت 0 ريال بنزين
            بعت -4 قهوة للعميل خالد بسعر 80
            31-02-2026 قبضت 500 من العميل أحمد
            بعت 2 قهوة للعميل خالد بسعر 80 نقداً بالآجل
            حول 3 قهوة من مخزن جدة إلى مخزن جدة
            قبضت 300 من العميل فهد
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val result = preprocessor.processPrompt(
            userPrompt = prompt,
            existingProducts = listOf("قهوة"),
            existingWarehouses = listOf("المخزن الرئيسي", "مخزن جدة"),
            existingParties = listOf("خالد", "أحمد", "فهد")
        )

        val report = result.verificationReport!!
        assertEquals(VerificationStage.PRE_AI_DISPATCH, report.stage)
        assertEquals(VerificationStatus.BLOCKED, report.status)
        assertEquals(6, report.totalCommandsInspected)
        assertEquals(5, report.blockedCount)
        assertEquals(1, report.passedCount)
        assertTrue(1 in report.excludedLineIndices) // 0 amount
        assertTrue(2 in report.excludedLineIndices) // negative qty
        assertTrue(3 in report.excludedLineIndices) // invalid calendar date 31-02-2026
        assertTrue(4 in report.excludedLineIndices) // cash + credit contradiction
        assertTrue(5 in report.excludedLineIndices) // self-transfer
        assertFalse(6 in report.excludedLineIndices) // valid receipt
    }

    @Test
    fun `inter-command verifier catches party role conflict across customer and supplier operations`() {
        val lines = listOf(
            "بعت 2 قهوة للعميل سامي بسعر 80",
            "اشتريت 3 هيل من المورد سامي بسعر 40"
        )
        val inputs = lines.mapIndexed { idx, txt ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = txt,
                preParsedIntent = LocalAccountingNLP.parse(
                    input = txt,
                    availableProducts = listOf("قهوة", "هيل")
                )
            )
        }

        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = inputs,
            existingProducts = listOf("قهوة", "هيل")
        )

        assertTrue(report.hasBlockingConflicts)
        assertTrue(report.interCommandConflicts.any { it.code == "PARTY_ROLE_CONFLICT" })
    }

    @Test
    fun `inter-command verifier catches inverted logical order and entity deleted before use`() {
        val lines = listOf(
            "حول 2 قهوة من المخزن الرئيسي إلى مخزن الخبر",
            "أضف مخزن الخبر",
            "احذف العميل ناصر",
            "قبضت 400 من العميل ناصر"
        )
        val inputs = lines.mapIndexed { idx, txt ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = txt,
                preParsedIntent = LocalAccountingNLP.parse(
                    input = txt,
                    availableProducts = listOf("قهوة"),
                    availableWarehouses = listOf("المخزن الرئيسي")
                )
            )
        }

        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = inputs,
            existingProducts = listOf("قهوة"),
            existingWarehouses = listOf("المخزن الرئيسي"),
            existingParties = listOf("ناصر")
        )

        assertTrue(report.hasBlockingConflicts)
        assertTrue(
            "Expected LOGICAL_ORDER_CONFLICT",
            report.interCommandConflicts.any { it.code == "LOGICAL_ORDER_CONFLICT" }
        )
        assertTrue(
            "Expected ENTITY_DELETED_BEFORE_USE",
            report.interCommandConflicts.any { it.code == "ENTITY_DELETED_BEFORE_USE" }
        )
    }

    @Test
    fun `inter-command verifier warns on duplicate commands circular transfers and date chronology inversion`() {
        val lines = listOf(
            "صرفت 100 ريال بنزين",
            "صرفت 100 ريال بنزين",
            "حول 5 قهوة من المخزن الرئيسي إلى مخزن جدة",
            "حول 5 قهوة من مخزن جدة إلى المخزن الرئيسي",
            "15-08-2026 اشتريت 10 هيل بسعر 40 من المورد علي",
            "10-08-2026 بعت 2 هيل للعميل خالد بسعر 70"
        )
        val inputs = lines.mapIndexed { idx, txt ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = txt,
                preParsedIntent = LocalAccountingNLP.parse(
                    input = txt,
                    availableProducts = listOf("قهوة", "هيل"),
                    availableWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
                )
            )
        }

        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = inputs,
            existingProducts = listOf("قهوة", "هيل"),
            existingWarehouses = listOf("المخزن الرئيسي", "مخزن جدة")
        )

        assertEquals(VerificationStatus.PASSED_WITH_WARNINGS, report.status)
        assertTrue(report.interCommandConflicts.any { it.code == "DUPLICATE_COMMAND" })
        assertTrue(report.interCommandConflicts.any { it.code == "CIRCULAR_TRANSFER" })
        assertTrue(report.interCommandConflicts.any { it.code == "DATE_CHRONOLOGY_CONFLICT" })
    }

    @Test
    fun `assistant blocks entire batch with VERIFICATION_BLOCKED when all commands fail internal verification`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addWarehouse(Warehouse(name = "مخزن جدة"))
        repository.addProduct(Product(name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0), mainWh.id)

        val result = assistant.processUserSpeechOrText(
            input = "حول 2 قهوة من مخزن جدة إلى مخزن جدة\nصرفت 0 بنزين",
            repository = repository,
            existingParties = emptyList(),
            existingBoxes = listOf(box),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertFalse(result.isSuccess)
        assertEquals("VERIFICATION_BLOCKED", result.actionType)
        assertEquals(2, result.batchItems.size)
        assertTrue(result.batchItems.all { it.status == BatchCommandStatus.FAILED })
        assertEquals("No DB transactions should be created when blocked", 0, repository.getAllTransactionsList().size)
    }

    @Test
    fun `assistant isolates verification-blocked command in mixed batch while executing verified commands`() = runBlocking {
        val assistant = AccountingAssistant()
        val box = repository.ensureDefaultCashBox()
        repository.ensureDefaultCurrencies()
        val mainWh = repository.ensureDefaultWarehouse()
        repository.addParty(Party(name = "أحمد", type = PartyType.CUSTOMER, balance = 1000.0))

        val result = assistant.processUserSpeechOrText(
            input = "قبضت 400 من العميل أحمد\nحول 2 قهوة من المخزن الرئيسي إلى المخزن الرئيسي\nصرفت 75 ضيافة",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = listOf(box),
            existingProducts = listOf(Product(id = 1, name = "قهوة", sellingPrice = 80.0, costPrice = 50.0, quantity = 10.0)),
            existingWarehouses = listOf(mainWh),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )

        assertTrue(result.isSuccess)
        assertEquals("BATCH_EXECUTION", result.actionType)
        assertEquals(3, result.batchItems.size)
        assertEquals(BatchCommandStatus.SUCCESS, result.batchItems[0].status)
        assertEquals(BatchCommandStatus.FAILED, result.batchItems[1].status)
        assertTrue(result.batchItems[1].executionMessage?.contains("طبقة التحقق الداخلي") == true)
        assertEquals(BatchCommandStatus.SUCCESS, result.batchItems[2].status)

        assertEquals(2, repository.getAllTransactionsList().size)
    }

    @Test
    fun `all detected logical conflicts include concrete Arabic correction suggestions`() {
        val lines = listOf(
            "بعت 2 قهوة للعميل سامي بسعر 80",
            "اشتريت 3 هيل من المورد سامي بسعر 40",
            "صرفت 100 ريال بنزين",
            "صرفت 100 ريال بنزين",
            "حول 2 قهوة من المخزن الرئيسي إلى مخزن الدمام",
            "أضف مخزن الدمام"
        )
        val inputs = lines.mapIndexed { idx, txt ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = txt,
                preParsedIntent = LocalAccountingNLP.parse(
                    input = txt,
                    availableProducts = listOf("قهوة", "هيل"),
                    availableWarehouses = listOf("المخزن الرئيسي")
                )
            )
        }

        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = inputs,
            existingProducts = listOf("قهوة", "هيل"),
            existingWarehouses = listOf("المخزن الرئيسي")
        )

        assertTrue(report.interCommandConflicts.isNotEmpty())
        assertTrue(
            "Every inter-command conflict should provide an actionable suggestion",
            report.interCommandConflicts.all { !it.suggestion.isNullOrBlank() }
        )
    }

    @Test
    fun `auto-fix proposal reorders entity creations and deletions and removes duplicates cleanly`() = runBlocking {
        val rawLines = listOf(
            "حول 2 قهوة من المخزن الرئيسي إلى مخزن أبها",
            "أضف مخزن أبها",
            "احذف العميل ناصر",
            "قبضت 400 من العميل ناصر",
            "صرفت 50 بنزين",
            "صرفت 50 بنزين"
        )
        val parsed = BatchCommandsEngine.parseBatchItems(
            commands = rawLines,
            defaultCurrencySymbol = "ر.س",
            defaultCashBoxName = "الصندوق الرئيسي",
            availableCategories = emptyList(),
            availableProducts = listOf("قهوة"),
            availableWarehouses = listOf("المخزن الرئيسي")
        )
        val (verified, reportBefore) = BatchInternalVerifier.verifyCompiledBatch(
            items = parsed,
            products = listOf(Product(id = 1, name = "قهوة", quantity = 10.0)),
            warehouses = listOf(Warehouse(id = 1, name = "المخزن الرئيسي", isDefault = true)),
            warehouseStocks = emptyList(),
            cashBoxes = emptyList(),
            parties = listOf(Party(id = 1, name = "ناصر", type = PartyType.CUSTOMER, balance = 500.0))
        )

        assertEquals(VerificationStatus.BLOCKED, reportBefore.status)
        val proposal = BatchInternalVerifier.suggestAutoFixForBatch(verified)
        assertTrue("Expected a non-null auto-fix proposal", proposal != null)
        assertEquals(3, proposal!!.appliedFixesSummary.size)

        val (_, reportAfter) = BatchInternalVerifier.verifyCompiledBatch(
            items = proposal.fixedItems,
            products = listOf(Product(id = 1, name = "قهوة", quantity = 10.0)),
            warehouses = listOf(Warehouse(id = 1, name = "المخزن الرئيسي", isDefault = true)),
            warehouseStocks = emptyList(),
            cashBoxes = emptyList(),
            parties = listOf(Party(id = 1, name = "ناصر", type = PartyType.CUSTOMER, balance = 500.0))
        )
        assertFalse("Blocking conflicts should be resolved after applying auto-fix", reportAfter.hasBlockingConflicts)
        assertEquals(VerificationStatus.PASSED, reportAfter.status)
    }

    @Test
    fun `viewModel emits Toast and Conflict Dialog with auto-fix when batch or voice detects logical conflicts`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.viewmodel.AccountingViewModel(app)

        viewModel.parseBatchCommands(
            """
            حول 2 قهوة من المخزن الرئيسي إلى مخزن حائل
            أضف مخزن حائل
            """.trimIndent()
        )

        // Allow viewModelScope coroutine on Main dispatcher to settle
        var waitMs = 0
        while (viewModel.isBatchAnalyzing.value || (viewModel.conflictAlertDialog.value == null && waitMs < 5000)) {
            kotlinx.coroutines.delay(50)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            waitMs += 50
        }

        val toast = viewModel.conflictToastMessage.value
        val alert = viewModel.conflictAlertDialog.value
        assertTrue("Expected conflict Toast message to be emitted", !toast.isNullOrBlank())
        assertTrue("Expected conflict Alert Dialog event to be emitted", alert != null)
        assertEquals(com.example.ui.viewmodel.ConflictAlertSource.BATCH_ANALYZER, alert!!.source)
        assertTrue("Expected auto-fix proposal to be attached", alert.autoFixProposal != null)

        val fixed = viewModel.applyConflictAutoFix()
        assertTrue(fixed)
        assertEquals(null, viewModel.conflictAlertDialog.value)
        assertFalse(viewModel.batchVerificationReport.value?.hasBlockingConflicts ?: true)

        // Also test voice/chat path via assistantProcessSpeech
        viewModel.clearConflictToast()
        viewModel.assistantProcessSpeech("بعت 2 قهوة للعميل سامي بسعر 80\nاشتريت 3 هيل من المورد سامي بسعر 40")

        val chatAlert = viewModel.conflictAlertDialog.value
        assertTrue("Expected conflict Alert Dialog from voice/chat multi-command", chatAlert != null)
        assertEquals(com.example.ui.viewmodel.ConflictAlertSource.CHAT_OR_VOICE, chatAlert!!.source)
        assertTrue(!viewModel.conflictToastMessage.value.isNullOrBlank())
        assertTrue(chatAlert.report.interCommandConflicts.any { !it.suggestion.isNullOrBlank() })
    }
}
