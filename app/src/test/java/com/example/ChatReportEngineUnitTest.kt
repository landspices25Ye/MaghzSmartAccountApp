package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.ArabicDateParser
import com.example.ai.ChatReportCashBoxPoint
import com.example.ai.ChatReportDebtPoint
import com.example.ai.ChatReportEngine
import com.example.ai.ChatReportKind
import com.example.ai.ChatReportPayload
import com.example.ai.ChatReportVisualSeriesPoint
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InventoryMovement
import com.example.data.model.InventoryMovementType
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandsEngine
import com.example.ui.components.RechartsChartMode
import com.example.ui.components.RechartsHtmlTemplates
import com.example.ui.viewmodel.ChatReportAction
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
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatReportEngineUnitTest {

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

    private fun calAt(year: Int, monthOneBased: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthOneBased - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `arabic date parser extracts explicit bounds presets and named months accurately`() {
        val now = calAt(2026, 8, 20, 14)

        val explicit = ArabicDateParser.extractDateRange("تقرير من 2026-08-01 إلى 2026-08-15", now)
        assertNotNull(explicit.startMillis)
        assertNotNull(explicit.endMillis)
        assertEquals(ArabicDateParser.startOfDayMillis(calAt(2026, 8, 1)), explicit.startMillis)
        assertEquals(ArabicDateParser.endOfDayMillis(calAt(2026, 8, 15)), explicit.endMillis)

        val last7 = ArabicDateParser.extractDateRange("تحليل المصروفات آخر 7 أيام", now)
        assertEquals(ArabicDateParser.startOfDayMillis(calAt(2026, 8, 14)), last7.startMillis)
        assertEquals(ArabicDateParser.endOfDayMillis(now), last7.endMillis)

        val thisMonth = ArabicDateParser.extractDateRange("تقرير المبيعات هذا الشهر", now)
        assertEquals(ArabicDateParser.startOfDayMillis(calAt(2026, 8, 1)), thisMonth.startMillis)
        assertEquals(ArabicDateParser.endOfDayMillis(now), thisMonth.endMillis)

        val lastMonth = ArabicDateParser.extractDateRange("ملخص الشهر الماضي", now)
        assertEquals(ArabicDateParser.startOfDayMillis(calAt(2026, 7, 1)), lastMonth.startMillis)
        assertEquals(ArabicDateParser.endOfDayMillis(calAt(2026, 7, 31)), lastMonth.endMillis)

        val namedMonth = ArabicDateParser.extractDateRange("كشف حساب شهر أغسطس 2026", now)
        assertEquals(ArabicDateParser.startOfDayMillis(calAt(2026, 8, 1)), namedMonth.startMillis)
        assertEquals(ArabicDateParser.endOfDayMillis(calAt(2026, 8, 31)), namedMonth.endMillis)
    }

    @Test
    fun `batch splitter preserves single-line report commands containing conjunctions`() {
        val reportPrompts = listOf(
            "تقرير الأرباح والخسائر والمبيعات هذا الشهر",
            "ميزان المراجعة والتدقيق المالي",
            "تقرير الديون والأرصدة للعملاء والموردين",
            "تقرير المبيعات والمشتريات من 2026-08-01 إلى 2026-08-15",
            "تقرير الصناديق والسيولة النقدية"
        )
        reportPrompts.forEach { prompt ->
            val split = BatchCommandsEngine.splitBatchText(prompt)
            assertEquals("Should not split single report prompt: $prompt", 1, split.size)
        }
    }

    @Test
    fun `nlp classifies report kinds filters and amount bounds without breaking inventory query`() {
        val expIntent = LocalAccountingNLP.parse(
            input = "تحليل مصروفات الوقود هذا الشهر فوق 100",
            availableCategories = listOf("وقود ومواصلات", "رواتب")
        )
        assertEquals("REPORT", expIntent.action)
        assertEquals("EXPENSE_ANALYSIS", expIntent.reportType)
        assertEquals("وقود ومواصلات", expIntent.category)
        assertEquals(100.0, expIntent.minAmount ?: 0.0, 0.001)
        assertNotNull(expIntent.reportStartDateMillis)

        val plIntent = LocalAccountingNLP.parse("تقرير الأرباح والخسائر والمبيعات هذا الشهر")
        assertTrue(plIntent.action in listOf("REPORT", "FINANCIAL_STATEMENTS"))
        assertEquals("PROFIT_LOSS", plIntent.reportType)

        val invAdjustGuard = LocalAccountingNLP.parse("تقرير جرد المخزون والنواقص")
        assertTrue(invAdjustGuard.action == "INVENTORY_QUERY" || invAdjustGuard.action == "REPORT")
        assertTrue(invAdjustGuard.filterLowStockOnly)

        val invBalances = LocalAccountingNLP.parse("أرصدة المخازن")
        assertEquals("INVENTORY_QUERY", invBalances.action)

        val customRangeIntent = LocalAccountingNLP.parse("تقرير العمليات فوق 500 من 2026-08-01 إلى 2026-08-20")
        assertEquals("REPORT", customRangeIntent.action)
        assertEquals(500.0, customRangeIntent.minAmount ?: 0.0, 0.001)
        assertNotNull(customRangeIntent.reportStartDateMillis)
        assertNotNull(customRangeIntent.reportEndDateMillis)
    }

    @Test
    fun `chat report engine computes accurate metrics across all report kinds and persists json`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val bankBoxId = repository.addCashBox(CashBox(name = "بنك الراجحي", balance = 0.0))
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahWhId = repository.addWarehouse(Warehouse(name = "مخزن جدة", location = "جدة"))

        repository.addExpenseCategory(
            ExpenseCategory(
                name = "وقود ومواصلات",
                monthlyBudget = 500.0,
                alertThresholdPercent = 80
            )
        )

        val customerId = repository.addParty(Party(name = "خالد الحربي", type = PartyType.CUSTOMER, phone = "0551112233"))
        val supplierId = repository.addParty(Party(name = "مؤسسة الأمل", type = PartyType.SUPPLIER))

        val coffeeId = repository.addProduct(
            Product(
                name = "قهوة عربية",
                unit = "كرتون",
                costPrice = 50.0,
                sellingPrice = 90.0,
                minAlertQuantity = 5.0,
                quantity = 10.0
            ),
            warehouseId = mainWh.id
        )
        repository.transferStockBetweenWarehouses(coffeeId, mainWh.id, jeddahWhId, 3.0)

        val oldTs = calAt(2026, 7, 10)
        val augustInScopeTs1 = calAt(2026, 8, 5)
        val augustInScopeTs2 = calAt(2026, 8, 12)
        val nowAugust = calAt(2026, 8, 20)

        // Seed opening cash & transactions
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.INCOME,
                amount = 4000.0,
                cashBoxId = mainBox.id,
                description = "رأس مال افتتاحي",
                timestamp = oldTs
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_NEW_DEBIT,
                amount = 1000.0,
                partyId = customerId,
                description = "رصيد افتتاحي قديم على خالد",
                timestamp = oldTs
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 400.0,
                partyId = customerId,
                cashBoxId = mainBox.id,
                description = "دفعة أغسطس من خالد",
                timestamp = augustInScopeTs1
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 450.0,
                cashBoxId = mainBox.id,
                category = "وقود ومواصلات",
                description = "تعبئة ديزل لشاحنة التوزيع",
                timestamp = augustInScopeTs1
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.TRANSFER,
                amount = 1200.0,
                cashBoxId = mainBox.id,
                targetCashBoxId = bankBoxId,
                description = "إيداع بنكي",
                timestamp = augustInScopeTs2
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.SUPPLIER_NEW_CREDIT,
                amount = 700.0,
                partyId = supplierId,
                description = "مشتريات آجلة من مؤسسة الأمل",
                timestamp = augustInScopeTs2
            )
        )
        // Sale invoice in August: 4 units * 90 = 360 (COGS = 4 * 50 = 200, profit = 160)
        repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(coffeeId, "قهوة عربية", "كرتون", 4.0, 90.0)),
            warehouseId = mainWh.id,
            partyId = customerId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 360.0,
            isCash = true,
            timestamp = augustInScopeTs2
        )

        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // 1. Scoped Party Statement (only August): must include opening balance 1,000 carried from July!
        val partyIntent = LocalAccountingNLP.parse("كشف حساب العميل خالد الحربي من 2026-08-01 إلى 2026-08-20")
        val partyResult = ChatReportEngine.executeReport(
            intent = partyIntent,
            rawInput = "كشف حساب العميل خالد الحربي من 2026-08-01 إلى 2026-08-20",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val partyPayload = partyResult.payload!!
        assertEquals(ChatReportKind.PARTY_STATEMENT, partyPayload.kind)
        assertTrue(partyPayload.highlights.any { it.contains("1,000") })
        assertEquals(600.0, partyPayload.netBalance, 0.001)
        // Verify JSON serialization round-trip through ChatReportAction
        val decodedAction = ChatReportAction.fromActionTypeString(partyResult.actionType)
        assertNotNull(decodedAction)
        assertNotNull(decodedAction?.payload)
        assertEquals(partyPayload.title, decodedAction!!.payload!!.title)
        assertEquals(partyPayload.rows.size, decodedAction.payload!!.rows.size)

        // 2. Parties Trial Balance
        val debtResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير الديون والأرصدة"),
            rawInput = "تقرير الديون والأرصدة",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val debtPayload = debtResult.payload!!
        assertEquals(ChatReportKind.PARTIES_TRIAL_BALANCE, debtPayload.kind)
        assertEquals(600.0, debtPayload.totalIn, 0.001)
        assertEquals(700.0, debtPayload.totalOut, 0.001)

        // 3. CashBox Report (All Boxes consolidated)
        val cashResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير الصناديق والسيولة النقدية"),
            rawInput = "تقرير الصناديق والسيولة النقدية",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val cashPayload = cashResult.payload!!
        assertEquals(ChatReportKind.CASHBOX_STATEMENT, cashPayload.kind)
        // Total cash: 4000 + 400 - 450 + 360 = 4310 (1200 transferred to bank stays in total cash)
        assertEquals(4310.0, cashPayload.netBalance, 0.001)

        // 4. Expense Analysis with Budget Warning (450 / 500 = 90% >= 80% threshold)
        val expResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse(
                input = "تحليل المصروفات هذا الشهر",
                availableCategories = categories.map { it.name },
                nowMillis = nowAugust
            ),
            rawInput = "تحليل المصروفات هذا الشهر",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val expPayload = expResult.payload!!
        assertEquals(ChatReportKind.EXPENSE_ANALYSIS, expPayload.kind)
        assertEquals(450.0, expPayload.totalOut, 0.001)
        assertTrue(expPayload.highlights.any { it.contains("90%") })
        assertTrue(expPayload.breakdown.first().isWarning)

        // 5. Profit & Loss Report in August
        val plResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير الأرباح والخسائر من 2026-08-01 إلى 2026-08-20"),
            rawInput = "تقرير الأرباح والخسائر من 2026-08-01 إلى 2026-08-20",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val plPayload = plResult.payload!!
        assertEquals(ChatReportKind.PROFIT_AND_LOSS, plPayload.kind)
        assertEquals(360.0, plPayload.totalIn, 0.001) // Sale invoice total
        // Gross profit = 360 - 200 = 160; net profit = 160 - 450 = -290
        assertEquals(-290.0, plPayload.netBalance, 0.001)

        // 6. Inventory Valuation (remaining qty = 6 units; cost = 300, retail = 540)
        val invResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير جرد وتقييم المخزون"),
            rawInput = "تقرير جرد وتقييم المخزون",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val invPayload = invResult.payload!!
        assertEquals(ChatReportKind.INVENTORY_VALUATION, invPayload.kind)
        assertEquals(540.0, invPayload.totalIn, 0.001)
        assertEquals(300.0, invPayload.totalOut, 0.001)
        assertEquals(240.0, invPayload.netBalance, 0.001)

        // 7. Trial Balance & Audit (all double-entry lines must balance)
        val auditResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("ميزان المراجعة والتدقيق المالي"),
            rawInput = "ميزان المراجعة والتدقيق المالي",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val auditPayload = auditResult.payload!!
        assertEquals(ChatReportKind.TRIAL_BALANCE_AUDIT, auditPayload.kind)
        assertEquals(auditPayload.totalIn, auditPayload.totalOut, 0.01)

        // 8. Custom Ledger with minAmount filter (>= 1000)
        val customResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير العمليات فوق 1000"),
            rawInput = "تقرير العمليات فوق 1000",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = nowAugust
        )
        val customPayload = customResult.payload!!
        assertEquals(ChatReportKind.CUSTOM_LEDGER, customPayload.kind)
        assertFalse(customPayload.rows.isEmpty())
        assertEquals(3, customPayload.totalRowCount) // 4000 income + 1000 debit + 1200 transfer
    }

    @Test
    fun `assistant processes chat report requests end to end without splitting or hallucination`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        repository.setCashBoxBalance(mainBox.id, 2500.0)
        repository.ensureDefaultWarehouse()

        val assistant = AccountingAssistant()
        val result = assistant.processUserSpeechOrText(
            input = "تقرير الصناديق والسيولة النقدية",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingCategories = repository.getAllExpenseCategoriesList(),
            existingCurrencies = repository.getAllCurrenciesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(result.isSuccess)
        assertTrue(result.actionType.startsWith(ChatReportPayload.ACTION_PREFIX))
        val parsedAction = ChatReportAction.fromActionTypeString(result.actionType)
        assertNotNull(parsedAction?.payload)
        assertEquals(2500.0, parsedAction!!.payload!!.netBalance, 0.001)
        assertFalse(parsedAction.payload!!.cashBoxAnalytics.isEmpty())
    }

    @Test
    fun `chat report engine populates recharts cashbox and debt analytics and survives json roundtrip`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val bankBoxId = repository.addCashBox(CashBox(name = "بنك الإنماء", balance = 0.0))
        val custId = repository.addParty(Party(name = "شركة النور", type = PartyType.CUSTOMER))
        val suppId = repository.addParty(Party(name = "مصنع الشرق", type = PartyType.SUPPLIER))

        val now = calAt(2026, 9, 10)
        repository.recordTransaction(
            TransactionRecord(type = TransactionType.INCOME, amount = 3000.0, cashBoxId = mainBox.id, description = "إيداع", timestamp = now)
        )
        repository.recordTransaction(
            TransactionRecord(type = TransactionType.TRANSFER, amount = 1000.0, cashBoxId = mainBox.id, targetCashBoxId = bankBoxId, description = "تحويل", timestamp = now)
        )
        repository.recordTransaction(
            TransactionRecord(type = TransactionType.CUSTOMER_NEW_DEBIT, amount = 1500.0, partyId = custId, description = "بيع آجل", timestamp = now)
        )
        repository.recordTransaction(
            TransactionRecord(type = TransactionType.SUPPLIER_NEW_CREDIT, amount = 800.0, partyId = suppId, description = "شراء آجل", timestamp = now)
        )

        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // Period summary carries BOTH cashBoxAnalytics and debtAnalytics
        val summaryResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير اليوم الشامل", nowMillis = now),
            rawInput = "تقرير اليوم الشامل",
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
        val summaryPayload = summaryResult.payload!!
        assertEquals(2, summaryPayload.cashBoxAnalytics.size)
        assertEquals(2, summaryPayload.debtAnalytics.size)
        assertEquals(1500.0, summaryPayload.totalReceivables, 0.001)
        assertEquals(800.0, summaryPayload.totalPayables, 0.001)

        // JSON serialization round-trip preserves visual analytics points
        val roundTripped = ChatReportAction.fromActionTypeString(summaryResult.actionType)?.payload
        assertNotNull(roundTripped)
        assertEquals(summaryPayload.cashBoxAnalytics, roundTripped!!.cashBoxAnalytics)
        assertEquals(summaryPayload.debtAnalytics, roundTripped.debtAnalytics)
        assertEquals(1500.0, roundTripped.totalReceivables, 0.001)
        assertEquals(800.0, roundTripped.totalPayables, 0.001)

        // Cashbox statement & Parties trial balance also populate respective analytics
        val cashBoxResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير الصناديق", nowMillis = now),
            rawInput = "تقرير الصناديق",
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
        assertEquals(2, cashBoxResult.payload!!.cashBoxAnalytics.size)

        val debtResult = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير الديون والأرصدة", nowMillis = now),
            rawInput = "تقرير الديون والأرصدة",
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
        assertEquals(2, debtResult.payload!!.debtAnalytics.size)
        assertTrue(debtResult.payload!!.debtAnalytics.any { it.name == "شركة النور" && it.isReceivable })
        assertTrue(debtResult.payload!!.debtAnalytics.any { it.name == "مصنع الشرق" && !it.isReceivable })
    }

    @Test
    fun `recharts html templates emit valid recharts components fallback and safe escaping`() {
        val cashBoxes = listOf(
            ChatReportCashBoxPoint("الصندوق \"الرئيسي\" </script>", balance = 4200.0, inflow = 5000.0, outflow = 800.0, isDefault = true),
            ChatReportCashBoxPoint("بنك الراجحي", balance = 1800.0, inflow = 1800.0, outflow = 0.0, isDefault = false)
        )
        val cashBarHtml = RechartsHtmlTemplates.buildCashBoxesRechartsHtml(
            points = cashBoxes,
            currencySymbol = "ر.س",
            mode = RechartsChartMode.BAR,
            isDarkTheme = false
        )
        assertTrue(cashBarHtml.contains("recharts@2.12.7/umd/Recharts.js"))
        assertTrue(cashBarHtml.contains("ResponsiveContainer"))
        assertTrue(cashBarHtml.contains("R.BarChart"))
        assertTrue(cashBarHtml.contains("renderFallbackGroupedBars"))
        assertTrue(cashBarHtml.contains("بنك الراجحي"))
        assertFalse(cashBarHtml.contains("\"</script>\""))

        val cashDonutHtml = RechartsHtmlTemplates.buildCashBoxesRechartsHtml(
            points = cashBoxes,
            currencySymbol = "ر.س",
            mode = RechartsChartMode.DONUT,
            isDarkTheme = true
        )
        assertTrue(cashDonutHtml.contains("R.PieChart"))
        assertTrue(cashDonutHtml.contains("renderFallbackDonut"))
        assertTrue(cashDonutHtml.contains("#1B2220")) // Dark theme surface card

        val debts = listOf(
            ChatReportDebtPoint("شركة النور", "عميل", netBalance = 1500.0, debitTotal = 2000.0, creditTotal = 500.0, isReceivable = true),
            ChatReportDebtPoint("مصنع الشرق", "مورد", netBalance = 800.0, debitTotal = 200.0, creditTotal = 1000.0, isReceivable = false)
        )
        val debtsBarHtml = RechartsHtmlTemplates.buildDebtsRechartsHtml(
            points = debts,
            totalReceivables = 1500.0,
            totalPayables = 800.0,
            currencySymbol = "ر.س",
            mode = RechartsChartMode.BAR,
            isDarkTheme = false
        )
        assertTrue(debtsBarHtml.contains("R.BarChart"))
        assertTrue(debtsBarHtml.contains("شركة النور"))
        assertTrue(debtsBarHtml.contains("مصنع الشرق"))

        val debtsDonutHtml = RechartsHtmlTemplates.buildDebtsRechartsHtml(
            points = debts,
            totalReceivables = 1500.0,
            totalPayables = 800.0,
            currencySymbol = "ر.س",
            mode = RechartsChartMode.DONUT,
            isDarkTheme = false
        )
        assertTrue(debtsDonutHtml.contains("R.PieChart"))
        assertTrue(debtsDonutHtml.contains("1500.0"))
        assertTrue(debtsDonutHtml.contains("800.0"))
    }

    @Test
    fun `inventory movements, product-party trade, and detailed sales purchases reports are accurate without double counting`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val mainWh = repository.ensureDefaultWarehouse()
        val jeddahWhId = repository.addWarehouse(Warehouse(name = "مخزن جدة", location = "جدة"))

        val custId = repository.addParty(Party(name = "خالد الحربي", type = PartyType.CUSTOMER))
        val suppId = repository.addParty(Party(name = "مؤسسة الأمل", type = PartyType.SUPPLIER))

        val coffeeId = repository.addProduct(
            Product(
                name = "قهوة عربية",
                unit = "كرتون",
                costPrice = 50.0,
                sellingPrice = 90.0,
                minAlertQuantity = 3.0,
                quantity = 0.0
            ),
            warehouseId = mainWh.id
        )
        val cardamomId = repository.addProduct(
            Product(
                name = "هيل أخضر",
                unit = "كيلو",
                costPrice = 80.0,
                sellingPrice = 120.0,
                minAlertQuantity = 2.0,
                quantity = 0.0
            ),
            warehouseId = mainWh.id
        )

        val ts1 = calAt(2026, 9, 2)
        val ts2 = calAt(2026, 9, 5)
        val ts3 = calAt(2026, 9, 8)
        val now = calAt(2026, 9, 15)

        // Purchase 10 coffee from supplier (cash) -> creates Invoice + InventoryMovement(PURCHASE, invoiceId != null)
        repository.recordPurchaseInvoice(
            lines = listOf(InvoiceLineDraft(coffeeId, "قهوة عربية", "كرتون", 10.0, 50.0)),
            warehouseId = mainWh.id,
            partyId = suppId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 500.0,
            isCash = true,
            timestamp = ts1
        )
        // Transfer 3 coffee from mainWh to jeddahWh
        repository.transferStockBetweenWarehouses(coffeeId, mainWh.id, jeddahWhId, 3.0)

        // Cash sale 4 coffee to customer from mainWh
        repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(coffeeId, "قهوة عربية", "كرتون", 4.0, 90.0)),
            warehouseId = mainWh.id,
            partyId = custId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 360.0,
            isCash = true,
            timestamp = ts2
        )
        // Credit sale 2 cardamom to customer from mainWh
        repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(cardamomId, "هيل أخضر", "كيلو", 2.0, 120.0)),
            warehouseId = mainWh.id,
            partyId = custId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 0.0,
            isCash = false,
            timestamp = ts3
        )
        // Customer return 1 coffee directly as InventoryMovement
        database.inventoryMovementDao().insert(
            InventoryMovement(
                productId = coffeeId,
                productName = "قهوة عربية",
                type = InventoryMovementType.RETURN_CUSTOMER,
                quantity = 1.0,
                unitPrice = 90.0,
                totalPrice = 90.0,
                warehouseId = mainWh.id,
                warehouseName = mainWh.name,
                partyId = custId,
                partyName = "خالد الحربي",
                note = "مرتجع عميل",
                timestamp = ts3
            )
        )

        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // 1. Inventory Movements Report (filter by warehouse jeddahWh)
        val invMvIntent = LocalAccountingNLP.parse(
            input = "تقرير حركة المخزون في مخزن جدة",
            availableProducts = products.map { it.name },
            availableWarehouses = warehouses.map { it.name },
            nowMillis = now
        )
        assertEquals("INVENTORY_MOVEMENTS", invMvIntent.reportType)
        val invMvResult = ChatReportEngine.executeReport(
            intent = invMvIntent,
            rawInput = "تقرير حركة المخزون في مخزن جدة",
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
        val invMvPayload = invMvResult.payload!!
        assertEquals(ChatReportKind.INVENTORY_MOVEMENTS, invMvPayload.kind)
        assertEquals("مخزن جدة", invMvPayload.warehouseName)
        assertTrue(invMvPayload.rows.isNotEmpty())
        assertTrue(invMvPayload.visualSeries.isNotEmpty())

        // 2. Product-Party Movements Report (filter specifically for قهوة عربية -> must NOT double-count invoices!)
        val ppIntent = LocalAccountingNLP.parse(
            input = "حركة صنف القهوة عربية مع العملاء والموردين",
            availableProducts = products.map { it.name },
            availableWarehouses = warehouses.map { it.name },
            availableParties = parties.map { it.name },
            nowMillis = now
        )
        assertEquals("PRODUCT_PARTY_MOVEMENTS", ppIntent.reportType)
        val ppResult = ChatReportEngine.executeReport(
            intent = ppIntent,
            rawInput = "حركة صنف القهوة عربية مع العملاء والموردين",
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
        val ppPayload = ppResult.payload!!
        assertEquals(ChatReportKind.PRODUCT_PARTY_MOVEMENTS, ppPayload.kind)
        assertEquals("قهوة عربية", ppPayload.productName)
        // Customer: 4 sold (360) + 1 returned (90 tracked in highlights); Supplier: 10 purchased (500)
        assertEquals(360.0, ppPayload.totalIn, 0.001)
        assertEquals(500.0, ppPayload.totalOut, 0.001)
        assertEquals(3, ppPayload.totalRowCount)
        assertTrue(ppPayload.highlights.any { it.contains("90") })
        assertFalse(ppPayload.visualSeries.isEmpty())

        // 3. Detailed Sales & Purchases Report filtered to credit invoices only
        val spIntent = LocalAccountingNLP.parse(
            input = "كم فواتير المبيعات الآجلة؟",
            availableProducts = products.map { it.name },
            availableWarehouses = warehouses.map { it.name },
            availableParties = parties.map { it.name },
            nowMillis = now
        )
        assertEquals("SALES_PURCHASES_DETAILED", spIntent.reportType)
        val spResult = ChatReportEngine.executeReport(
            intent = spIntent,
            rawInput = "كم فواتير المبيعات الآجلة؟",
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
        val spPayload = spResult.payload!!
        assertEquals(ChatReportKind.SALES_PURCHASES_DETAILED, spPayload.kind)
        assertEquals(1, spPayload.totalRowCount)
        assertEquals(240.0, spPayload.totalIn, 0.001)
        assertFalse(spPayload.visualSeries.isEmpty())

        // Verify JSON serialization round-trip preserves productName & visualSeries
        val roundTripped = ChatReportAction.fromActionTypeString(ppResult.actionType)?.payload
        assertNotNull(roundTripped)
        assertEquals("قهوة عربية", roundTripped!!.productName)
        assertEquals(ppPayload.visualSeries, roundTripped.visualSeries)
        assertEquals(ppPayload.visualSeriesTitle, roundTripped.visualSeriesTitle)
        assertEquals(ppPayload.visualPrimaryLabel, roundTripped.visualPrimaryLabel)
        assertEquals(ppPayload.visualSecondaryLabel, roundTripped.visualSecondaryLabel)
    }

    @Test
    fun `assistant universal inquiry router handles natural language inventory, party, and multi-domain queries`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        repository.setCashBoxBalance(mainBox.id, 5000.0)
        val mainWh = repository.ensureDefaultWarehouse()
        val custId = repository.addParty(Party(name = "شركة النور", type = PartyType.CUSTOMER))
        val prodId = repository.addProduct(
            Product(name = "قهوة عربية", unit = "كرتون", costPrice = 40.0, sellingPrice = 80.0, quantity = 15.0),
            warehouseId = mainWh.id
        )
        repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(prodId, "قهوة عربية", "كرتون", 3.0, 80.0)),
            warehouseId = mainWh.id,
            partyId = custId,
            cashBoxId = mainBox.id,
            discount = 0.0,
            paidAmount = 0.0,
            isCash = false
        )

        val assistant = AccountingAssistant()
        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val currencies = repository.getAllCurrenciesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        val inquiryAndExpectedKind = listOf(
            "حركة صنف القهوة عربية مع العملاء والموردين" to ChatReportKind.PRODUCT_PARTY_MOVEMENTS,
            "ما هي حركات المخزون في المخزن الرئيسي؟" to ChatReportKind.INVENTORY_MOVEMENTS,
            "كم فواتير المبيعات الآجلة؟" to ChatReportKind.SALES_PURCHASES_DETAILED,
            "أعطني ملخص شامل للأموال والأصناف والعملاء والموردين والمخازن" to ChatReportKind.PERIOD_SUMMARY
        )

        for ((prompt, expectedKind) in inquiryAndExpectedKind) {
            val res = assistant.processUserSpeechOrText(
                input = prompt,
                repository = repository,
                existingParties = parties,
                existingBoxes = boxes,
                existingCategories = categories,
                existingCurrencies = currencies,
                existingProducts = products,
                existingWarehouses = warehouses,
                existingWarehouseStocks = stocks
            )
            assertTrue("Expected success for '$prompt'", res.isSuccess)
            assertTrue("Expected rich report action for '$prompt'", res.actionType.startsWith(ChatReportPayload.ACTION_PREFIX))
            val parsed = ChatReportAction.fromActionTypeString(res.actionType)?.payload
            assertNotNull("Expected payload for '$prompt'", parsed)
            assertEquals("Wrong report kind for '$prompt'", expectedKind, parsed!!.kind)
        }
    }

    @Test
    fun `comparison recharts html template emits bar, donut, fallback, and safe escaping`() {
        val points = listOf(
            ChatReportVisualSeriesPoint("قهوة </script> \"عربية\"", primaryValue = 900.0, secondaryValue = 500.0),
            ChatReportVisualSeriesPoint("هيل أخضر", primaryValue = 600.0, secondaryValue = 320.0)
        )
        val barHtml = RechartsHtmlTemplates.buildComparisonRechartsHtml(
            title = "حركة الأصناف <script>",
            points = points,
            primaryLabel = "مبيعات العملاء",
            secondaryLabel = "مشتريات الموردين",
            unitLabel = "ر.س",
            mode = RechartsChartMode.BAR,
            isDarkTheme = false
        )
        assertTrue(barHtml.contains("R.BarChart"))
        assertTrue(barHtml.contains("renderFallbackGroupedBars"))
        assertTrue(barHtml.contains("مبيعات العملاء"))
        assertTrue(barHtml.contains("مشتريات الموردين"))
        assertFalse(barHtml.contains("</script> \"عربية\""))
        assertFalse(barHtml.contains("حركة الأصناف <script>"))
        assertTrue(barHtml.contains("حركة الأصناف &lt;script&gt;"))

        val donutHtml = RechartsHtmlTemplates.buildComparisonRechartsHtml(
            title = "توزيع الأصناف",
            points = points,
            primaryLabel = "الكمية",
            secondaryLabel = "",
            unitLabel = "وحدة",
            mode = RechartsChartMode.DONUT,
            isDarkTheme = true
        )
        assertTrue(donutHtml.contains("R.PieChart"))
        assertTrue(donutHtml.contains("renderFallbackDonut"))
        assertTrue(donutHtml.contains("#1B2220"))
    }
}
