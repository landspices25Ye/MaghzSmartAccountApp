package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.AccountingTaxonomy
import com.example.ai.AgentSessionContext
import com.example.ai.ChatReportEngine
import com.example.ai.CommandPreprocessor
import com.example.ai.GeminiAccountingService
import com.example.ai.LocalAccountingNLP
import com.example.ai.ParsedAccountingIntent
import com.example.ai.ParsedInvoiceItem
import com.example.ai.SessionContextResolver
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandsEngine
import com.example.domain.BatchInternalVerifier
import com.example.domain.PreAiLineInput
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
class SmartAgentAndBatchUpgradeTest {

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
    fun `arabic orthography normalization matches entities without duplicates or cross-person collision`() = runBlocking {
        repository.ensureDefaultCashBox()
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahWhId = repository.addWarehouse(Warehouse(name = "مخزن جدة", isDefault = false))
        val ahmedId = repository.addParty(Party(name = "أحمد", type = PartyType.CUSTOMER, balance = 0.0))
        repository.addParty(Party(name = "أحمد علي", type = PartyType.CUSTOMER, balance = 0.0))
        val coffeeId = repository.addProduct(
            Product(name = "قهوة عربية", sellingPrice = 100.0, costPrice = 60.0, quantity = 20.0)
        )
        repository.adjustProductStock(coffeeId, 20.0, "رصيد افتتاحي", jeddahWhId)

        // Variant spellings ("احمد", "مخزن جده", "قهوه عربيه") should resolve to canonical DB entities
        val parties = repository.getAllPartiesList()
        val matchedAhmed = AccountingTaxonomy.findBestEntityMatch("احمد", parties) { it.name }
        assertNotNull(matchedAhmed)
        assertEquals(ahmedId, matchedAhmed?.id)

        val matchedStrict = AccountingTaxonomy.findStrictEntityMatch("احمد", parties) { it.name }
        assertEquals(ahmedId, matchedStrict?.id)

        // Must NOT merge "احمد" with "أحمد علي"
        assertFalse(AccountingTaxonomy.normalizedEquals("أحمد", "أحمد علي"))

        val warehouses = repository.getAllWarehousesList()
        val matchedWh = AccountingTaxonomy.findBestEntityMatch("جده", warehouses, allowContainerPrefixStrip = true) { it.name }
        assertEquals(jeddahWhId, matchedWh?.id)

        val assistant = AccountingAssistant()
        val res = assistant.processUserSpeechOrText(
            input = "بعت للعميل احمد 3 قهوه عربيه بسعر 100 من مخزن جده",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue("Sale should succeed with orthography variants: ${res.reply}", res.isSuccess)
        // Must NOT create duplicate Party ("احمد") or duplicate Warehouse ("مخزن جده") or duplicate Product
        assertEquals(2, repository.getAllPartiesList().size)
        assertEquals(listOf(mainWh.id, jeddahWhId).toSet(), repository.getAllWarehousesList().map { it.id }.toSet())
        assertEquals(1, repository.getAllProductsList().size)
        // Verify stock deducted from Jeddah warehouse
        val jeddahStock = repository.getAllWarehouseStocksList().first { it.warehouseId == jeddahWhId && it.productId == coffeeId }
        assertEquals(17.0, jeddahStock.quantity, 0.001)
    }

    @Test
    fun `multi-block directives switch warehouse and customer cleanly while preserving expense isolation`() = runBlocking {
        val prompt = """
            في مخزن جدة للعميل خالد بالآجل:
            بعت 5 بن بسعر 100
            صرفت 40 بنزين

            في مخزن الرياض للمورد سالم نقداً:
            اشتريت 10 شاي بسعر 30
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val result = preprocessor.processPrompt(
            userPrompt = prompt,
            existingProducts = listOf("بن", "شاي"),
            existingWarehouses = listOf("المخزن الرئيسي", "مخزن جدة", "مخزن الرياض"),
            existingParties = listOf("خالد", "سالم")
        )

        assertEquals(3, result.atomizedCommands.size)

        val sale = result.atomizedCommands[0].parsedIntent!!
        assertEquals("SALE_INVOICE", sale.action)
        assertEquals("مخزن جدة", sale.warehouseName)
        assertEquals("خالد", sale.partyName)
        assertEquals(false, sale.isCash)

        val expense = result.atomizedCommands[1].parsedIntent!!
        assertEquals(TransactionType.EXPENSE, expense.transactionType)
        assertNull("Expense must not inherit خالد from block header", expense.partyName)
        assertNull("Expense must not inherit credit mode from block header", expense.isCash)

        val purchase = result.atomizedCommands[2].parsedIntent!!
        assertEquals("PURCHASE_INVOICE", purchase.action)
        assertEquals("مخزن الرياض", purchase.warehouseName)
        assertEquals("سالم", purchase.partyName)
        assertEquals(true, purchase.isCash)
    }

    @Test
    fun `english directives split and markdown pipe table separators are handled cleanly`() = runBlocking {
        val prompt = """
            In Main Warehouse:
            | Item | Qty | Price |
            |---|---|---|
            Sold 4 coffee at 50 to Khalid
            Split 1000 between Ahmed and Ali
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val result = preprocessor.processPrompt(
            userPrompt = prompt,
            existingProducts = listOf("coffee"),
            existingWarehouses = listOf("Main Warehouse"),
            existingParties = listOf("Khalid", "Ahmed", "Ali")
        )

        // Markdown separator |---|---| and header row should NOT become garbage execution commands, split produces 2 commands
        assertTrue(
            "Markdown separator should be excluded from atomized commands",
            result.atomizedCommands.none { it.commandText.contains("---") }
        )
        assertTrue(
            "Split should produce individual commands for Ahmed and Ali",
            result.atomizedCommands.any { it.commandText.contains("Ahmed") } &&
                result.atomizedCommands.any { it.commandText.contains("Ali") }
        )
    }

    @Test
    fun `session pinning possessive pronouns and multi-turn pending clarification work seamlessly`() = runBlocking {
        repository.ensureDefaultCashBox()
        val defaultWh = repository.ensureDefaultWarehouse()
        val jeddahWhId = repository.addWarehouse(Warehouse(name = "مخزن جدة", isDefault = false))
        val rajhiBoxId = repository.addCashBox(CashBox(name = "بنك الراجحي", balance = 5000.0, isDefault = false))
        val khalidId = repository.addParty(Party(name = "خالد", type = PartyType.CUSTOMER, balance = 0.0))
        val teaId = repository.addProduct(Product(name = "شاي", sellingPrice = 50.0, costPrice = 30.0, quantity = 100.0))
        repository.adjustProductStock(teaId, 50.0, "رصيد افتتاحي", defaultWh.id)
        repository.adjustProductStock(teaId, 50.0, "رصيد افتتاحي", jeddahWhId)

        val assistant = AccountingAssistant()

        // 1. Pin Jeddah warehouse and Rajhi bank for the session
        val pinWhRes = assistant.processUserSpeechOrText(
            input = "ثبت مخزن جدة للجلسة",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(pinWhRes.isSuccess)
        assertEquals("مخزن جدة", assistant.sessionContext.pinnedWarehouseName)

        val pinBoxRes = assistant.processUserSpeechOrText(
            input = "اعتمد بنك الراجحي للجلسة",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(pinBoxRes.isSuccess)
        assertEquals("بنك الراجحي", assistant.sessionContext.pinnedCashBoxName)

        // 2. Subsequent sale without naming warehouse/box uses the pinned session warehouse and box
        val saleRes = assistant.processUserSpeechOrText(
            input = "بعت للعميل خالد 4 شاي بسعر 50 نقداً",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue("Pinned sale failed: ${saleRes.reply}", saleRes.isSuccess)
        val jeddahStockAfter = repository.getAllWarehouseStocksList().first { it.warehouseId == jeddahWhId && it.productId == teaId }
        assertEquals(46.0, jeddahStockAfter.quantity, 0.001)
        val rajhiAfterSale = repository.getAllCashBoxesList().first { it.id == rajhiBoxId }
        assertEquals(5200.0, rajhiAfterSale.balance, 0.001)

        // 3. Possessive pronoun query ("كم رصيده؟" / "كشف حسابه") resolves to active party خالد
        val balanceQuery = assistant.processUserSpeechOrText(
            input = "كم رصيده؟",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(balanceQuery.isSuccess)
        assertTrue("Expected reply to reference خالد: ${balanceQuery.reply}", balanceQuery.reply.contains("خالد"))

        // 4. Turn-1 ambiguous bare amount + party prompts QUESTION; Turn-2 "قبض" completes it!
        val turn1 = assistant.processUserSpeechOrText(
            input = "خالد 300",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertEquals("QUESTION", turn1.actionType)
        assertNotNull(assistant.sessionContext.pendingClarification)

        val turn2 = assistant.processUserSpeechOrText(
            input = "قبض",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue("Turn-2 clarification reply should succeed: ${turn2.reply}", turn2.isSuccess)
        assertEquals("TRANSACTION", turn2.actionType)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, turn2.executedTransaction?.type)
        assertEquals(300.0, turn2.executedTransaction?.amount ?: 0.0, 0.001)
        assertEquals(khalidId, turn2.executedTransaction?.partyId)
        assertNull("Pending clarification must clear after execution", assistant.sessionContext.pendingClarification)

        // 5. Unpin restores normal behavior
        val unpinRes = assistant.processUserSpeechOrText(
            input = "الغاء تثبيت الجلسة",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(unpinRes.isSuccess)
        assertNull(assistant.sessionContext.pinnedWarehouseName)
        assertNull(assistant.sessionContext.pinnedCashBoxName)
    }

    @Test
    fun `reconcileGeminiWithLocalIntent rescues misclassified reports and dropped amounts`() {
        val assistant = AccountingAssistant()
        val raw = "تقرير فواتير المبيعات للعميل أحمد"
        val brokenGeminiReport = ParsedAccountingIntent(
            action = "CHAT",
            replyMessage = "سأخبرك عن المبيعات..."
        )
        val localParsed = LocalAccountingNLP.parse(
            input = raw,
            defaultCurrencySymbol = "ر.ي",
            defaultCashBoxName = "الصندوق الرئيسي",
            availableCategories = emptyList(),
            availableParties = listOf("أحمد")
        )
        val reconciled = assistant.reconcileGeminiWithLocalIntent(
            aiIntent = brokenGeminiReport,
            localIntent = localParsed,
            rawInput = raw,
            defaultCashBoxName = "الصندوق الرئيسي",
            defaultWarehouseName = "المخزن الرئيسي"
        )
        assertEquals("REPORT", reconciled.action)
        assertEquals("SALES_PURCHASES_DETAILED", reconciled.reportType)
        assertEquals("أحمد", reconciled.partyName)

        // Also test dropped amount & dropped items recovery on SALE_INVOICE
        val saleRaw = "بعت 5 قهوة بسعر 80 للعميل خالد"
        val partialGeminiSale = ParsedAccountingIntent(
            action = "SALE_INVOICE",
            partyName = "خالد",
            amount = 0.0,
            productItems = emptyList()
        )
        val localSale = LocalAccountingNLP.parse(
            input = saleRaw,
            defaultCurrencySymbol = "ر.ي",
            defaultCashBoxName = "الصندوق الرئيسي",
            availableCategories = emptyList(),
            availableProducts = listOf("قهوة"),
            availableParties = listOf("خالد")
        )
        val rescuedSale = assistant.reconcileGeminiWithLocalIntent(
            aiIntent = partialGeminiSale,
            localIntent = localSale,
            rawInput = saleRaw,
            defaultCashBoxName = "الصندوق الرئيسي",
            defaultWarehouseName = "المخزن الرئيسي"
        )
        assertEquals(1, rescuedSale.productItems.size)
        assertEquals("قهوة", rescuedSale.productItems[0].productName)
        assertEquals(5.0, rescuedSale.productItems[0].quantity, 0.001)
    }

    @Test
    fun `batch internal verifier detects self-transfer and shortage across arabic orthography variants`() {
        val lines = listOf(
            PreAiLineInput(
                lineIndex = 1,
                rawText = "حول 5 شاي من مخزن جدة إلى مخزن جده",
                preParsedIntent = ParsedAccountingIntent(
                    action = "WAREHOUSE_TRANSFER",
                    warehouseName = "مخزن جدة",
                    targetWarehouseName = "مخزن جده",
                    productItems = listOf(ParsedInvoiceItem("شاي", 5.0))
                )
            ),
            PreAiLineInput(
                lineIndex = 2,
                rawText = "حول 500 من صندوق جدة إلى صندوق جده",
                preParsedIntent = ParsedAccountingIntent(
                    action = "MANAGE_ENTITY",
                    entityOperation = "TRANSFER_CASH",
                    cashBoxName = "صندوق جدة",
                    targetCashBoxName = "صندوق جده",
                    amount = 500.0
                )
            )
        )
        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = lines,
            existingProducts = listOf("شاي"),
            existingWarehouses = listOf("مخزن جدة"),
            existingCashBoxes = listOf("صندوق جدة"),
            existingParties = emptyList()
        )
        assertTrue(
            "Expected SAME_WAREHOUSE when source='مخزن جدة' and target='مخزن جده'",
            report.perCommandFindings[1]?.any { it.code == "SAME_WAREHOUSE" } == true
        )
        assertTrue(
            "Expected SELF_TRANSFER when cashBox='صندوق جدة' and target='صندوق جده'",
            report.perCommandFindings[2]?.any { it.code == "SELF_TRANSFER" } == true
        )
    }
}
