package com.example.ai

import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.domain.AnomalySeverity
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class ChatReportExecutionResult(
    val payload: ChatReportPayload?,
    val replyText: String,
    val isSuccess: Boolean = true,
    val actionType: String = "REPORT",
    val resolvedPartyName: String? = null
)

/**
 * Deterministic, zero-hallucination In-Chat Financial & Operational Reports Engine.
 * All numbers, balances, percentages, running totals, and table rows are computed directly
 * from live Room database entities via AccountingRepository.
 */
object ChatReportEngine {

    private const val MAX_STORED_TABLE_ROWS = 500
    private val fmt = DecimalFormat("#,##0.##")
    private val dateTimeFmt = SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH)
    private val shortDateFmt = SimpleDateFormat("yyyy/MM/dd", Locale.ENGLISH)

    suspend fun executeReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory>,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        existingWarehouseStocks: List<WarehouseStock>,
        defaultCurrencySymbol: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ChatReportExecutionResult {
        val parties = existingParties.ifEmpty { repository.getAllPartiesList() }
        val boxes = existingBoxes.ifEmpty { repository.getAllCashBoxesList() }
        val categories = existingCategories.ifEmpty { repository.getAllExpenseCategoriesList() }
        val products = existingProducts.ifEmpty { repository.getAllProductsList() }
        val warehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val stocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }

        val hydratedIntent = hydrateIntentFromRawInput(
            intent = intent,
            rawInput = rawInput,
            parties = parties,
            boxes = boxes,
            categories = categories,
            products = products,
            warehouses = warehouses
        )

        val dateRange = resolveDateRange(hydratedIntent, rawInput, nowMillis)
        val kind = resolveReportKind(hydratedIntent, rawInput, parties, boxes, warehouses, products)

        val result = when (kind) {
            ChatReportKind.EXECUTIVE_DAILY,
            ChatReportKind.PERIOD_SUMMARY -> buildPeriodOrDailyReport(
                kind = kind,
                intent = hydratedIntent,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                products = products,
                currencySymbol = defaultCurrencySymbol,
                nowMillis = nowMillis
            )

            ChatReportKind.PARTY_STATEMENT -> buildPartyStatementReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.PARTIES_TRIAL_BALANCE -> buildPartiesTrialBalanceReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.CASHBOX_STATEMENT -> buildCashBoxReport(
                intent = hydratedIntent,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.EXPENSE_ANALYSIS -> buildExpenseAnalysisReport(
                intent = hydratedIntent,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                categories = categories,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.PROFIT_AND_LOSS -> buildProfitAndLossReport(
                dateRange = dateRange,
                repository = repository,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.SALES_PURCHASES_DETAILED -> InventoryAndTradeReportBuilder.buildDetailedSalesPurchasesReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.INVENTORY_VALUATION -> buildInventoryReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                products = products,
                warehouses = warehouses,
                stocks = stocks,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.INVENTORY_MOVEMENTS -> InventoryAndTradeReportBuilder.buildInventoryMovementsReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.PRODUCT_PARTY_MOVEMENTS -> InventoryAndTradeReportBuilder.buildProductPartyMovementsReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.TRIAL_BALANCE_AUDIT -> buildTrialBalanceAndAuditReport(
                rawInput = rawInput,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.VOUCHERS_REPORT -> buildVouchersReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol
            )

            ChatReportKind.CUSTOM_LEDGER -> buildCustomLedgerReport(
                intent = hydratedIntent,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol
            )
        }

        val actionType = if (result.payload != null) {
            ChatReportPayload.ACTION_PREFIX + result.payload.toJsonString()
        } else {
            result.actionType
        }
        return result.copy(actionType = actionType)
    }

    private fun hydrateIntentFromRawInput(
        intent: ParsedAccountingIntent,
        rawInput: String,
        parties: List<Party>,
        boxes: List<CashBox>,
        categories: List<ExpenseCategory>,
        products: List<Product>,
        warehouses: List<Warehouse>
    ): ParsedAccountingIntent {
        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val resolvedParty = intent.partyName?.takeIf { it.isNotBlank() }
            ?: findMatchingParty(rawInput, parties)?.name
        val resolvedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }
            ?: boxes.sortedByDescending { it.name.length }.firstOrNull { lower.contains(it.name.lowercase()) }?.name
        val resolvedWh = intent.warehouseName?.takeIf { it.isNotBlank() }
            ?: warehouses.sortedByDescending { it.name.length }.firstOrNull { lower.contains(it.name.lowercase()) }?.name
        val resolvedCat = intent.category.takeIf { it.isNotBlank() }
            ?: categories.sortedByDescending { it.name.length }.firstOrNull { lower.contains(it.name.lowercase()) }?.name
            ?: ""
        val resolvedProducts = if (intent.productItems.isNotEmpty()) {
            intent.productItems
        } else {
            val prodMatch = products.sortedByDescending { it.name.length }
                .firstOrNull { lower.contains(it.name.lowercase()) }
            if (prodMatch != null) listOf(ParsedInvoiceItem(prodMatch.name)) else emptyList()
        }
        return intent.copy(
            partyName = resolvedParty,
            cashBoxName = resolvedBox,
            warehouseName = resolvedWh,
            category = resolvedCat,
            productItems = resolvedProducts
        )
    }

    private fun resolveDateRange(
        intent: ParsedAccountingIntent,
        rawInput: String,
        nowMillis: Long
    ): ExtractedDateRange {
        if (intent.reportStartDateMillis != null || intent.reportEndDateMillis != null) {
            val start = intent.reportStartDateMillis ?: 0L
            val end = intent.reportEndDateMillis ?: ArabicDateParser.endOfDayMillis(nowMillis)
            val label = intent.reportDateRangeLabel?.takeIf { it.isNotBlank() }
                ?: "من ${ArabicDateParser.formatDateLabel(start)} إلى ${ArabicDateParser.formatDateLabel(end)}"
            return ExtractedDateRange(start, end, label, rawInput)
        }
        val parsed = ArabicDateParser.extractDateRange(rawInput, nowMillis)
        if (parsed.startMillis != null) return parsed

        if (intent.reportType.equals("DAILY", ignoreCase = true)) {
            val start = ArabicDateParser.startOfDayMillis(nowMillis)
            val end = ArabicDateParser.endOfDayMillis(nowMillis)
            return ExtractedDateRange(start, end, "اليوم (${ArabicDateParser.formatDateLabel(nowMillis)})", rawInput)
        }
        return ExtractedDateRange(null, null, null, rawInput)
    }

    internal fun resolveReportKind(
        intent: ParsedAccountingIntent,
        rawInput: String,
        parties: List<Party>,
        boxes: List<CashBox>,
        warehouses: List<Warehouse>,
        products: List<Product> = emptyList()
    ): ChatReportKind {
        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val rt = intent.reportType?.uppercase()?.trim()

        if (intent.action == "AUDIT" || rt == "AUDIT" || rt == "TRIAL_BALANCE_AUDIT" ||
            rt == "TRIAL_BALANCE" || intent.action == "FINANCIAL_STATEMENTS" || intent.action == "TRIAL_BALANCE"
        ) {
            return if (lower.contains("أرباح") || lower.contains("ارباح") || lower.contains("خسائر") ||
                lower.contains("قائمة الدخل") || lower.contains("income statement")
            ) {
                ChatReportKind.PROFIT_AND_LOSS
            } else {
                ChatReportKind.TRIAL_BALANCE_AUDIT
            }
        }

        when (rt) {
            "DAILY", "EXECUTIVE_DAILY" -> return ChatReportKind.EXECUTIVE_DAILY
            "PERIOD_SUMMARY" -> return ChatReportKind.PERIOD_SUMMARY
            "PARTY", "PARTY_STATEMENT" -> return ChatReportKind.PARTY_STATEMENT
            "PARTIES_TRIAL_BALANCE", "DEBTORS_CREDITORS" -> return ChatReportKind.PARTIES_TRIAL_BALANCE
            "CASH", "CASHBOX", "CASHBOX_STATEMENT" -> return ChatReportKind.CASHBOX_STATEMENT
            "EXPENSE_ANALYSIS", "EXPENSES" -> return ChatReportKind.EXPENSE_ANALYSIS
            "PROFIT_LOSS", "PROFIT_AND_LOSS" -> return ChatReportKind.PROFIT_AND_LOSS
            "SALES_PURCHASES_DETAILED", "SALES_PURCHASES" -> return ChatReportKind.SALES_PURCHASES_DETAILED
            "INVENTORY_MOVEMENTS" -> return ChatReportKind.INVENTORY_MOVEMENTS
            "PRODUCT_PARTY_MOVEMENTS" -> return ChatReportKind.PRODUCT_PARTY_MOVEMENTS
            "INVENTORY", "INVENTORY_VALUATION" -> return ChatReportKind.INVENTORY_VALUATION
            "VOUCHERS", "VOUCHERS_REPORT" -> return ChatReportKind.VOUCHERS_REPORT
            "CUSTOM_LEDGER" -> return ChatReportKind.CUSTOM_LEDGER
        }

        val extractedVoucherNum = intent.voucherNumberFilter ?: LocalAccountingNLP.extractVoucherNumber(rawInput)
        val explicitVoucherWords = lower.contains("سندات") || lower.contains("السندات") ||
            lower.contains("سند قبض") || lower.contains("سند صرف") || lower.contains("سند تحويل") ||
            lower.contains("سند تسوية") || lower.contains("سند قيد") ||
            lower.contains("إيصالات") || lower.contains("ايصالات") ||
            lower.contains("مقبوضات") || lower.contains("مدفوعات") ||
            lower.contains("دفتر اليومية") || lower.contains("قيود اليومية") ||
            lower.contains("voucher") || lower.contains("vouchers")
        if (extractedVoucherNum != null || intent.targetTxTypes.isNotEmpty() || explicitVoucherWords) {
            return ChatReportKind.VOUCHERS_REPORT
        }

        val mentionsPartyRoleOrName = !intent.partyName.isNullOrBlank() ||
            findMatchingParty(rawInput, parties) != null ||
            lower.contains("عميل") || lower.contains("عملاء") || lower.contains("مورد") || lower.contains("موردين")
        val mentionsProduct = intent.productItems.isNotEmpty() ||
            products.any { lower.contains(it.name.lowercase()) } ||
            lower.contains("الأصناف") || lower.contains("الاصناف") || lower.contains("أصناف") ||
            lower.contains("اصناف") || lower.contains("المنتجات") || lower.contains("منتجات")
        val mentionsTradeMovement = lower.contains("حركة") || lower.contains("حركات") ||
            lower.contains("توريد") || lower.contains("مسحوبات") || lower.contains("اشترى") ||
            lower.contains("باع") || lower.contains("مع المورد") || lower.contains("مع العميل")

        if (mentionsProduct && mentionsPartyRoleOrName && (mentionsTradeMovement || !lower.contains("جرد"))) {
            return ChatReportKind.PRODUCT_PARTY_MOVEMENTS
        }

        if (lower.contains("حركة المخزون") || lower.contains("حركة المخازن") || lower.contains("حركة المستودع") ||
            lower.contains("حركات المخزون") || lower.contains("حركات المخازن") || lower.contains("تحويلات المخازن") ||
            lower.contains("صرف وإضافة") || lower.contains("حركة الصنف") || lower.contains("حركة صنف") ||
            lower.contains("حركة المنتج")
        ) {
            return ChatReportKind.INVENTORY_MOVEMENTS
        }

        if (intent.action == "INVENTORY_QUERY") {
            return ChatReportKind.INVENTORY_VALUATION
        }

        return when {
            lower.contains("ميزان المراجعة") || lower.contains("الميزانية العمومية") || lower.contains("المركز المالي") ||
                lower.contains("تدقيق") || lower.contains("فحص القيود") -> ChatReportKind.TRIAL_BALANCE_AUDIT

            lower.contains("الأرباح والخسائر") || lower.contains("أرباح وخسائر") || lower.contains("قائمة الدخل") ||
                lower.contains("صافي الربح") || lower.contains("هامش الربح") -> ChatReportKind.PROFIT_AND_LOSS

            lower.contains("المصروفات") || lower.contains("مصروفات") || lower.contains("مصاريف") ||
                lower.contains("الميزانية التقديرية") || lower.contains("تجاوز الميزانية") -> ChatReportKind.EXPENSE_ANALYSIS

            lower.contains("مخزون") || lower.contains("مخازن") || lower.contains("مستودع") ||
                lower.contains("نواقص") || lower.contains("جرد الأصناف") || lower.contains("تقييم البضاعة") ||
                (!intent.warehouseName.isNullOrBlank() && warehouses.any { lower.contains(it.name.lowercase()) }) -> ChatReportKind.INVENTORY_VALUATION

            lower.contains("مبيعات") || lower.contains("مشتريات") || lower.contains("فواتير") -> ChatReportKind.SALES_PURCHASES_DETAILED

            !intent.partyName.isNullOrBlank() || findMatchingParty(rawInput, parties) != null -> ChatReportKind.PARTY_STATEMENT

            lower.contains("ديون") || lower.contains("ذمم") || lower.contains("أرصدة العملاء") ||
                lower.contains("أرصدة الموردين") || lower.contains("مستحقات") || lower.contains("التزامات") -> ChatReportKind.PARTIES_TRIAL_BALANCE

            !intent.cashBoxName.isNullOrBlank() || lower.contains("صندوق") || lower.contains("صناديق") ||
                lower.contains("خزينة") || lower.contains("نقدية") || lower.contains("سيولة") ||
                boxes.any { lower.contains(it.name.lowercase()) } -> ChatReportKind.CASHBOX_STATEMENT

            intent.minAmount != null || intent.maxAmount != null || intent.category.isNotBlank() || !intent.searchKeyword.isNullOrBlank() -> ChatReportKind.CUSTOM_LEDGER

            lower.contains("اليوم") || lower.contains("يومي") -> ChatReportKind.EXECUTIVE_DAILY

            else -> ChatReportKind.PERIOD_SUMMARY
        }
    }

    private suspend fun buildPeriodOrDailyReport(
        kind: ChatReportKind,
        intent: ParsedAccountingIntent,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        products: List<Product>,
        currencySymbol: String,
        nowMillis: Long
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val invoices = repository.getAllInvoicesList()
        val allMovements = repository.getAllMovementsList()

        val filtered = filterTransactions(
            allTx = allTx,
            startMillis = dateRange.startMillis,
            endMillis = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            category = intent.category.takeIf { it.isNotBlank() }
        )

        val periodInvoices = if (dateRange.startMillis != null && dateRange.endMillis != null) {
            invoices.filter { it.timestamp in dateRange.startMillis..dateRange.endMillis }
        } else invoices

        val periodMovements = if (dateRange.startMillis != null && dateRange.endMillis != null) {
            allMovements.filter { it.timestamp in dateRange.startMillis..dateRange.endMillis }
        } else allMovements

        val totalInflow = filtered.filter { isCashInflow(it.type) }.sumOf { it.amount }
        val totalOutflow = filtered.filter { isCashOutflow(it.type) }.sumOf { it.amount }
        val netCashflow = totalInflow - totalOutflow
        val newCreditSales = filtered.filter { it.type == TransactionType.CUSTOMER_NEW_DEBIT }.sumOf { it.amount }
        val newSupplierCredit = filtered.filter { it.type == TransactionType.SUPPLIER_NEW_CREDIT }.sumOf { it.amount }
        val totalCashBoxes = boxes.sumOf { it.balance }
        val receivables = parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val payables = parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
        val stockCostValue = products.sumOf { it.totalCostValue }
        val lowStockCount = products.count { it.isLowStock || it.isOutOfStock }
        val netWorth = totalCashBoxes + receivables + stockCostValue - payables

        val dateLabel = dateRange.label ?: if (kind == ChatReportKind.EXECUTIVE_DAILY) {
            "اليوم (${ArabicDateParser.formatDateLabel(nowMillis)})"
        } else "كافة الفترات"

        val title = when {
            kind == ChatReportKind.EXECUTIVE_DAILY -> "التقرير التنفيذي لحركة اليوم"
            dateRange.label != null -> "التقرير المالي الشامل (${dateRange.label})"
            else -> "التقرير المالي العام الشامل"
        }

        val kpis = listOf(
            ChatReportKpi("إجمالي المقبوضات والوارد", "${fmt.format(totalInflow)} $currencySymbol", "من ${filtered.count { isCashInflow(it.type) }} حركة", ReportMetricTone.INCOME),
            ChatReportKpi("إجمالي المدفوعات والمصاريف", "${fmt.format(totalOutflow)} $currencySymbol", "من ${filtered.count { isCashOutflow(it.type) }} حركة", ReportMetricTone.EXPENSE),
            ChatReportKpi("صافي التدفق النقدي", "${if (netCashflow >= 0) "+" else ""}${fmt.format(netCashflow)} $currencySymbol", "الفرق بين الوارد والمنصرف", if (netCashflow >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
            ChatReportKpi("صافي المركز المالي والأصول", "${fmt.format(netWorth)} $currencySymbol", "نقدية ${fmt.format(totalCashBoxes)} + مخزون ${fmt.format(stockCostValue)}", ReportMetricTone.PRIMARY)
        )

        val salesVal = periodInvoices.filter { it.type == InvoiceType.SALE }.sumOf { it.totalAmount }
        val purchasesVal = periodInvoices.filter { it.type == InvoiceType.PURCHASE }.sumOf { it.totalAmount }
        val expensesVal = filtered.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }

        val highlights = mutableListOf<String>()
        if (periodInvoices.isNotEmpty()) {
            val salesCount = periodInvoices.count { it.type == InvoiceType.SALE }
            val profitVal = periodInvoices.filter { it.type == InvoiceType.SALE }.sumOf { it.estimatedProfit }
            if (salesCount > 0 || purchasesVal > 0) {
                highlights.add("الفواتير خلال الفترة: مبيعات ${fmt.format(salesVal)} $currencySymbol (ربح ${fmt.format(profitVal)}) | مشتريات ${fmt.format(purchasesVal)} $currencySymbol")
            }
        }
        if (products.isNotEmpty() || periodMovements.isNotEmpty()) {
            highlights.add("المخزون الحالي (${products.size} صنف): قيمة التكلفة ${fmt.format(stockCostValue)} $currencySymbol • حركات مخزنية بالفترة: ${periodMovements.size} • نواقص: $lowStockCount")
        }
        if (newCreditSales > 0 || newSupplierCredit > 0) {
            highlights.add("ذمم آجلة مسجلة: مبيعات/ديون عملاء +${fmt.format(newCreditSales)} $currencySymbol | التزامات موردين +${fmt.format(newSupplierCredit)} $currencySymbol")
        }
        highlights.add("الرصيد النقدي المتاح حالياً بالصناديق: ${fmt.format(totalCashBoxes)} $currencySymbol • لنا: ${fmt.format(receivables)} • علينا: ${fmt.format(payables)}")

        val visualSeries = listOf(
            ChatReportVisualSeriesPoint("الصناديق", totalCashBoxes, payables),
            ChatReportVisualSeriesPoint("المبيعات", salesVal, purchasesVal),
            ChatReportVisualSeriesPoint("المخزون", stockCostValue, 0.0),
            ChatReportVisualSeriesPoint("المصاريف", expensesVal, 0.0)
        ).filter { it.primaryValue > 0.0 || it.secondaryValue > 0.0 }

        val breakdown = buildTypeBreakdown(filtered, currencySymbol)
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }
        val tableData = buildLedgerTable(filtered, partyMap, boxMap, currencySymbol, newestFirst = true)
        val cashBoxChartPoints = buildCashBoxAnalyticsPoints(boxes, filtered)
        val debtChartPoints = buildDebtAnalyticsPoints(parties, filtered)

        val payload = ChatReportPayload(
            kind = kind,
            title = title,
            subtitle = "${filtered.size} عملية مالية • ${periodInvoices.size} فاتورة • ${periodMovements.size} حركة مخزنية",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = kpis,
            highlights = highlights,
            breakdownTitle = "توزيع الحركات حسب النوع",
            breakdown = breakdown,
            columns = tableData.columns,
            rows = tableData.rows,
            totalsRow = tableData.totalsRow,
            totalRowCount = filtered.size,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            totalIn = totalInflow,
            totalOut = totalOutflow,
            netBalance = netCashflow,
            cashBoxAnalytics = cashBoxChartPoints,
            debtAnalytics = debtChartPoints,
            totalReceivables = receivables,
            totalPayables = payables,
            visualSeriesTitle = "ملخص الأداء الشامل (النقدية، المبيعات، المخزون)",
            visualPrimaryLabel = "الأصول / الإيرادات",
            visualSecondaryLabel = "المشتريات / الالتزامات",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("📊 **$title**\n")
            append("🗓️ الفترة: $dateLabel | الحركات: ${filtered.size}\n")
            append("🟢 الوارد والمقبوضات: **+${fmt.format(totalInflow)} $currencySymbol**\n")
            append("🔴 الصادر والمصروفات: **-${fmt.format(totalOutflow)} $currencySymbol**\n")
            append("⚖️ صافي التدفق للفترة: **${fmt.format(netCashflow)} $currencySymbol**\n")
            append("💼 صافي المركز المالي (مع المخزون): **${fmt.format(netWorth)} $currencySymbol**")
            if (highlights.isNotEmpty()) {
                append("\n\n📌 **مؤشرات دقيقة:**\n")
                highlights.forEach { append("• $it\n") }
            }
            append("\n📑 تم توليد التقرير التفاعلي التفصيلي والجدول المحاسبي أدناه مع خيارات التصدير الفوري PDF / Excel.")
        }.trim()

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildPartyStatementReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val candidateName = intent.partyName?.trim()?.takeIf { it.isNotBlank() }
        val matchedParty = candidateName?.let { findMatchingParty(it, parties) }
            ?: findMatchingParty(rawInput, parties)

        if (matchedParty == null) {
            val suggestions = parties.take(6).joinToString("، ") { it.name }
            val msg = if (parties.isEmpty()) {
                "⚠️ لا توجد أطراف (عملاء أو موردين) مسجلة في النظام بعد."
            } else {
                "⚠️ لم أتمكن من مطابقة اسم العميل أو المورد المطلوب بدقة.\nالأطراف المتاحة: $suggestions"
            }
            return ChatReportExecutionResult(
                payload = null,
                replyText = msg,
                isSuccess = false,
                actionType = "CHAT"
            )
        }

        val allPartyTx = repository.getTransactionsForParty(matchedParty.id)
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
        val isCustomer = matchedParty.type == PartyType.CUSTOMER
        val role = if (isCustomer) "العميل" else "المورد"

        // Opening balance BEFORE startMillis (proper accounting cutoff!)
        var openingBalance = 0.0
        val scopedTx = mutableListOf<TransactionRecord>()
        for (tx in allPartyTx) {
            val (d, c) = computePartyDebitCredit(tx, isCustomer)
            val delta = if (isCustomer) (d - c) else (c - d)
            if (dateRange.startMillis != null && tx.timestamp < dateRange.startMillis) {
                openingBalance += delta
            } else if (dateRange.endMillis == null || tx.timestamp <= dateRange.endMillis) {
                scopedTx.add(tx)
            }
        }

        val boxMap = boxes.associateBy { it.id }
        var totalDebit = 0.0
        var totalCredit = 0.0
        var runningBalance = openingBalance
        val rows = mutableListOf<ChatReportTableRow>()

        if (dateRange.startMillis != null && abs(openingBalance) > 0.001) {
            val side = if (isCustomer) {
                if (openingBalance >= 0) "عليه" else "له"
            } else {
                if (openingBalance >= 0) "له" else "عليه"
            }
            rows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "0",
                        shortDateFmt.format(Date(dateRange.startMillis)),
                        "رصيد افتتاحي للفترة",
                        "-",
                        "رصيد مرحّل قبل بداية الفترة",
                        "-",
                        "-",
                        "${fmt.format(abs(openingBalance))} $currencySymbol",
                        side
                    ),
                    tone = ReportMetricTone.INFO
                )
            )
        }

        scopedTx.forEachIndexed { idx, tx ->
            val (debit, credit) = computePartyDebitCredit(tx, isCustomer)
            totalDebit += debit
            totalCredit += credit
            runningBalance += if (isCustomer) (debit - credit) else (credit - debit)

            val side = if (isCustomer) {
                if (runningBalance >= 0) "عليه" else "له"
            } else {
                if (runningBalance >= 0) "له" else "عليه"
            }
            val boxName = tx.cashBoxId?.let { boxMap[it]?.name } ?: "-"
            val txCurr = tx.currency.ifBlank { currencySymbol }

            rows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "${idx + 1}",
                        dateTimeFmt.format(Date(tx.timestamp)),
                        tx.type.titleAr,
                        boxName,
                        tx.description.ifBlank { tx.type.titleAr },
                        if (debit > 0) "${fmt.format(debit)} $txCurr" else "-",
                        if (credit > 0) "${fmt.format(credit)} $txCurr" else "-",
                        "${fmt.format(abs(runningBalance))} $currencySymbol",
                        side
                    ),
                    transactionId = tx.id,
                    tone = when {
                        debit > 0 && isCustomer -> ReportMetricTone.INCOME
                        credit > 0 && isCustomer -> ReportMetricTone.INFO
                        credit > 0 && !isCustomer -> ReportMetricTone.EXPENSE
                        else -> ReportMetricTone.PRIMARY
                    }
                )
            )
        }

        val effectiveClosing = if (dateRange.endMillis == null) matchedParty.balance else runningBalance
        val balanceSide = if (isCustomer) {
            if (effectiveClosing >= 0) "عليه (لنا عنده)" else "له (علينا له)"
        } else {
            if (effectiveClosing >= 0) "له (علينا له)" else "عليه (لنا عنده)"
        }

        val lastTx = allPartyTx.lastOrNull()
        val highlights = mutableListOf<String>()
        if (matchedParty.phone.isNotBlank()) highlights.add("رقم التواصل: ${matchedParty.phone}")
        if (lastTx != null) {
            highlights.add("آخر حركة مسجلة: ${shortDateFmt.format(Date(lastTx.timestamp))} (${lastTx.type.titleAr} بقيمة ${fmt.format(lastTx.amount)} $currencySymbol)")
        }
        if (dateRange.startMillis != null && abs(openingBalance) > 0.001) {
            highlights.add("الرصيد المرحّل قبل بداية الفترة: ${fmt.format(abs(openingBalance))} $currencySymbol")
        }

        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "التاريخ", "نوع الحركة", "الصندوق", "البيان", "مدين (عليه)", "دائن (له)", "الرصيد المتراكم", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${scopedTx.size} حركة",
            "-",
            "-",
            "الصافي النهائي",
            "${fmt.format(totalDebit)} $currencySymbol",
            "${fmt.format(totalCredit)} $currencySymbol",
            "${fmt.format(abs(effectiveClosing))} $currencySymbol",
            balanceSide
        )

        val singlePartyDebtPoint = ChatReportDebtPoint(
            name = matchedParty.name,
            partyRole = role,
            netBalance = abs(effectiveClosing),
            debitTotal = totalDebit,
            creditTotal = totalCredit,
            isReceivable = if (isCustomer) effectiveClosing >= 0 else effectiveClosing < 0
        )

        val payload = ChatReportPayload(
            kind = ChatReportKind.PARTY_STATEMENT,
            title = "كشف حساب $role: ${matchedParty.name}",
            subtitle = "الرصيد الحالي: ${fmt.format(abs(effectiveClosing))} $currencySymbol ($balanceSide)",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي مدين (عليه)", "${fmt.format(totalDebit)} $currencySymbol", null, ReportMetricTone.INCOME),
                ChatReportKpi("إجمالي دائن (له)", "${fmt.format(totalCredit)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                ChatReportKpi("الرصيد الصافي", "${fmt.format(abs(effectiveClosing))} $currencySymbol", balanceSide, ReportMetricTone.PRIMARY),
                ChatReportKpi("عدد الحركات", "${scopedTx.size}", "من أصل ${allPartyTx.size} إجمالاً", ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع معاملات الحساب",
            breakdown = buildTypeBreakdown(scopedTx, currencySymbol),
            columns = columns,
            rows = rows.takeLast(MAX_STORED_TABLE_ROWS),
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            partyId = matchedParty.id,
            partyName = matchedParty.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = totalDebit,
            totalOut = totalCredit,
            netBalance = matchedParty.balance,
            debtAnalytics = listOf(singlePartyDebtPoint),
            totalReceivables = if (isCustomer && effectiveClosing > 0) effectiveClosing else if (!isCustomer && effectiveClosing < 0) abs(effectiveClosing) else 0.0,
            totalPayables = if (!isCustomer && effectiveClosing > 0) effectiveClosing else if (isCustomer && effectiveClosing < 0) abs(effectiveClosing) else 0.0
        )

        val reply = buildString {
            append("👤 **كشف حساب $role: ${matchedParty.name}**\n")
            append("🗓️ الفترة: $dateLabel | عدد الحركات: ${scopedTx.size}\n")
            append("🟢 إجمالي مدين (عليه): **${fmt.format(totalDebit)} $currencySymbol**\n")
            append("🔴 إجمالي دائن (له): **${fmt.format(totalCredit)} $currencySymbol**\n")
            append("⚖️ الرصيد الصافي: **${fmt.format(abs(effectiveClosing))} $currencySymbol** ($balanceSide)")
            if (matchedParty.phone.isNotBlank()) append("\n📞 الهاتف: ${matchedParty.phone}")
            append("\n\n📑 الجدول التفصيلي المتراكم وأزرار التصدير PDF / Excel جاهزة أدناه.")
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty.name
        )
    }

    private suspend fun buildPartiesTrialBalanceReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val lower = rawInput.lowercase()
        val filterType = intent.filterPartyTypeOnly ?: when {
            lower.contains("عملاء") || lower.contains("عميل") || lower.contains("ما لي") || lower.contains("المدينين") -> PartyType.CUSTOMER
            lower.contains("موردين") || lower.contains("مورد") || lower.contains("ما علي") || lower.contains("التزامات") -> PartyType.SUPPLIER
            else -> null
        }

        val allTx = repository.getAllTransactionsList()
        val scopedTx = filterTransactions(allTx, dateRange.startMillis, dateRange.endMillis)
        val txByParty = scopedTx.groupBy { it.partyId }

        val targetParties = parties
            .filter { filterType == null || it.type == filterType }
            .sortedByDescending { abs(it.balance) }

        val totalReceivables = targetParties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val totalPayables = targetParties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
        val netMarket = totalReceivables - totalPayables

        var grandDebit = 0.0
        var grandCredit = 0.0
        val rows = mutableListOf<ChatReportTableRow>()

        val totalVolumeForPct = targetParties.sumOf { abs(it.balance) }.coerceAtLeast(1.0)
        val breakdownList = mutableListOf<ChatReportBreakdownItem>()

        targetParties.forEachIndexed { idx, party ->
            val isCustomer = party.type == PartyType.CUSTOMER
            val partyTx = txByParty[party.id].orEmpty()
            var dSum = 0.0
            var cSum = 0.0
            partyTx.forEach { tx ->
                val (d, c) = computePartyDebitCredit(tx, isCustomer)
                dSum += d
                cSum += c
            }
            grandDebit += dSum
            grandCredit += cSum

            val share = abs(party.balance) / totalVolumeForPct * 100.0
            val lastDate = partyTx.maxOfOrNull { it.timestamp }?.let { shortDateFmt.format(Date(it)) } ?: "-"
            val side = when {
                party.balance > 0 -> if (isCustomer) "عليه (لنا)" else "له (علينا)"
                party.balance < 0 -> if (isCustomer) "له (دائن)" else "عليه (لنا)"
                else -> "خالص"
            }

            if (abs(party.balance) > 0.001 && breakdownList.size < 6) {
                breakdownList.add(
                    ChatReportBreakdownItem(
                        label = "${party.name} (${if (isCustomer) "عميل" else "مورد"})",
                        amountFormatted = "${fmt.format(abs(party.balance))} $currencySymbol",
                        amountValue = abs(party.balance),
                        count = partyTx.size,
                        sharePercent = share,
                        isWarning = !isCustomer && party.balance > 0
                    )
                )
            }

            rows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "${idx + 1}",
                        party.name,
                        if (isCustomer) "عميل" else "مورد",
                        party.phone.ifBlank { "-" },
                        "${partyTx.size}",
                        "${fmt.format(dSum)} $currencySymbol",
                        "${fmt.format(cSum)} $currencySymbol",
                        "${fmt.format(abs(party.balance))} $currencySymbol",
                        String.format(Locale.ENGLISH, "%.1f%%", share),
                        lastDate,
                        side
                    ),
                    tone = when {
                        party.balance > 0 && isCustomer -> ReportMetricTone.INCOME
                        party.balance > 0 && !isCustomer -> ReportMetricTone.EXPENSE
                        else -> ReportMetricTone.PRIMARY
                    }
                )
            )
        }

        val title = when (filterType) {
            PartyType.CUSTOMER -> "تقرير أرصدة وديون العملاء"
            PartyType.SUPPLIER -> "تقرير التزامات ومستحقات الموردين"
            null -> "ميزان أرصدة العملاء والموردين الشامل"
        }

        val topDebtor = targetParties.firstOrNull { it.type == PartyType.CUSTOMER && it.balance > 0 }
        val topCreditor = targetParties.firstOrNull { it.type == PartyType.SUPPLIER && it.balance > 0 }
        val highlights = mutableListOf<String>()
        if (topDebtor != null) highlights.add("أعلى مديونية عميل: ${topDebtor.name} بمبلغ ${fmt.format(topDebtor.balance)} $currencySymbol")
        if (topCreditor != null) highlights.add("أعلى التزام مورد: ${topCreditor.name} بمبلغ ${fmt.format(topCreditor.balance)} $currencySymbol")
        highlights.add("الأطراف النشطة ذات الرصيد المفتوح: ${targetParties.count { abs(it.balance) > 0.01 }} من أصل ${targetParties.size}")

        val columns = listOf("#", "الطرف", "الفئة", "الهاتف", "الحركات", "مدين", "دائن", "الرصيد الصافي", "النسبة", "آخر حركة", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${targetParties.size} طرف",
            "-",
            "-",
            "${scopedTx.count { it.partyId != null }}",
            "${fmt.format(grandDebit)} $currencySymbol",
            "${fmt.format(grandCredit)} $currencySymbol",
            "${fmt.format(abs(netMarket))} $currencySymbol",
            "100%",
            "-",
            if (netMarket >= 0) "صافي لنا" else "صافي علينا"
        )

        val debtChartPoints = buildDebtAnalyticsPoints(targetParties, scopedTx)

        val payload = ChatReportPayload(
            kind = ChatReportKind.PARTIES_TRIAL_BALANCE,
            title = title,
            subtitle = "${targetParties.size} جهة مسجلة",
            dateRangeLabel = dateRange.label ?: "الأرصدة الحالية",
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("لنا عند العملاء", "${fmt.format(totalReceivables)} $currencySymbol", "${targetParties.count { it.type == PartyType.CUSTOMER && it.balance > 0 }} عملاء", ReportMetricTone.INCOME),
                ChatReportKpi("علينا للموردين", "${fmt.format(totalPayables)} $currencySymbol", "${targetParties.count { it.type == PartyType.SUPPLIER && it.balance > 0 }} موردين", ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي مركز الديون", "${fmt.format(abs(netMarket))} $currencySymbol", if (netMarket >= 0) "فائض لصالحنا" else "التزام علينا", ReportMetricTone.PRIMARY),
                ChatReportKpi("إجمالي الجهات", "${targetParties.size}", "نشطة بالنظام", ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "أكبر الأرصدة والتمركز",
            breakdown = breakdownList,
            columns = columns,
            rows = rows.take(MAX_STORED_TABLE_ROWS),
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = totalReceivables,
            totalOut = totalPayables,
            netBalance = netMarket,
            debtAnalytics = debtChartPoints,
            totalReceivables = totalReceivables,
            totalPayables = totalPayables
        )

        val reply = buildString {
            append("📒 **$title**\n")
            append("🟢 إجمالي ديون العملاء (ما لك): **${fmt.format(totalReceivables)} $currencySymbol**\n")
            append("🔴 إجمالي التزامات الموردين (ما عليك): **${fmt.format(totalPayables)} $currencySymbol**\n")
            append("⚖️ صافي مركز السوق: **${fmt.format(abs(netMarket))} $currencySymbol** (${if (netMarket >= 0) "فائض لصالحك" else "صافي التزام عليك"})\n")
            if (highlights.isNotEmpty()) {
                append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
            }
            append("\n📑 استعرض الجدول التفصيلي وصدّر ميزان الأطراف PDF / Excel من البطاقة أدناه.")
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildCashBoxReport(
        intent: ParsedAccountingIntent,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.equals(query, ignoreCase = true) }
                ?: boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }

        val allTx = repository.getAllTransactionsList()
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }

        if (matchedBox != null) {
            val rawBoxTx = repository.getTransactionsForCashBox(matchedBox.id)
            val scoped = filterTransactions(rawBoxTx, dateRange.startMillis, dateRange.endMillis)
            var totalIn = 0.0
            var totalOut = 0.0
            scoped.forEach { tx ->
                when {
                    tx.type == TransactionType.TRANSFER && tx.targetCashBoxId == matchedBox.id -> totalIn += tx.amount
                    tx.type == TransactionType.TRANSFER && tx.cashBoxId == matchedBox.id -> totalOut += tx.amount
                    isCashInflow(tx.type) -> totalIn += tx.amount
                    isCashOutflow(tx.type) -> totalOut += tx.amount
                }
            }
            val tableData = buildLedgerTable(scoped, partyMap, boxMap, currencySymbol, newestFirst = true)
            val dateLabel = dateRange.label ?: "كافة الفترات"
            val scopedAllForComparison = filterTransactions(allTx, dateRange.startMillis, dateRange.endMillis)
            val allBoxesComparison = buildCashBoxAnalyticsPoints(boxes, scopedAllForComparison)
            val selectedFirst = allBoxesComparison.sortedByDescending { it.name == matchedBox.name }
            val payload = ChatReportPayload(
                kind = ChatReportKind.CASHBOX_STATEMENT,
                title = "كشف حركة ونقدية: ${matchedBox.name}",
                subtitle = "الرصيد المتاح: ${fmt.format(matchedBox.balance)} $currencySymbol",
                dateRangeLabel = dateLabel,
                currencySymbol = currencySymbol,
                kpis = listOf(
                    ChatReportKpi("الرصيد المتاح حالياً", "${fmt.format(matchedBox.balance)} $currencySymbol", if (matchedBox.isDefault) "افتراضي" else "حساب/خزينة", ReportMetricTone.PRIMARY),
                    ChatReportKpi("إجمالي الوارد (+)", "${fmt.format(totalIn)} $currencySymbol", "يشمل التحويلات الواردة", ReportMetricTone.INCOME),
                    ChatReportKpi("إجمالي الصادر (-)", "${fmt.format(totalOut)} $currencySymbol", "يشمل التحويلات الصادرة", ReportMetricTone.EXPENSE),
                    ChatReportKpi("عدد الحركات", "${scoped.size}", null, ReportMetricTone.INFO)
                ),
                breakdownTitle = "تحليل حركات الصندوق",
                breakdown = buildTypeBreakdown(scoped, currencySymbol),
                columns = tableData.columns,
                rows = tableData.rows,
                totalsRow = tableData.totalsRow,
                totalRowCount = scoped.size,
                cashBoxId = matchedBox.id,
                cashBoxName = matchedBox.name,
                startTimestamp = dateRange.startMillis,
                endTimestamp = dateRange.endMillis,
                totalIn = totalIn,
                totalOut = totalOut,
                netBalance = matchedBox.balance,
                cashBoxAnalytics = selectedFirst
            )

            val reply = """
                💵 **كشف نقدية وحركة (${matchedBox.name}):**
                💰 الرصيد المتاح حالياً: **${fmt.format(matchedBox.balance)} $currencySymbol**
                🟢 إجمالي الوارد (+): **${fmt.format(totalIn)} $currencySymbol**
                🔴 إجمالي الصادر (-): **${fmt.format(totalOut)} $currencySymbol**
                📝 الحركات بالفترة ($dateLabel): **${scoped.size} عملية**
            """.trimIndent()

            return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
        }

        // All CashBoxes consolidated report
        val scoped = filterTransactions(allTx, dateRange.startMillis, dateRange.endMillis)
        val totalCash = boxes.sumOf { it.balance }
        val totalPositiveCash = boxes.sumOf { it.balance.coerceAtLeast(0.0) }.coerceAtLeast(1.0)
        var grandIn = 0.0
        var grandOut = 0.0

        val rows = boxes.sortedByDescending { it.balance }.mapIndexed { idx, box ->
            val boxTx = scoped.filter { it.cashBoxId == box.id || it.targetCashBoxId == box.id }
            val bIn = boxTx.sumOf { tx ->
                when {
                    tx.type == TransactionType.TRANSFER && tx.targetCashBoxId == box.id -> tx.amount
                    tx.type != TransactionType.TRANSFER && isCashInflow(tx.type) -> tx.amount
                    else -> 0.0
                }
            }
            val bOut = boxTx.sumOf { tx ->
                when {
                    tx.type == TransactionType.TRANSFER && tx.cashBoxId == box.id -> tx.amount
                    tx.type != TransactionType.TRANSFER && isCashOutflow(tx.type) -> tx.amount
                    else -> 0.0
                }
            }
            grandIn += bIn
            grandOut += bOut
            val pct = (box.balance.coerceAtLeast(0.0) / totalPositiveCash) * 100.0
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    box.name,
                    if (box.isDefault) "رئيسي" else "فرعي/بنكي",
                    "${boxTx.size}",
                    "${fmt.format(bIn)} $currencySymbol",
                    "${fmt.format(bOut)} $currencySymbol",
                    "${fmt.format(box.balance)} $currencySymbol",
                    String.format(Locale.ENGLISH, "%.1f%%", pct)
                ),
                tone = if (box.balance < 0) ReportMetricTone.EXPENSE else ReportMetricTone.INCOME
            )
        }

        val breakdown = boxes.sortedByDescending { it.balance }.map { box ->
            val boxTxCount = scoped.count { it.cashBoxId == box.id || it.targetCashBoxId == box.id }
            val pct = (box.balance.coerceAtLeast(0.0) / totalPositiveCash) * 100.0
            ChatReportBreakdownItem(
                label = box.name,
                amountFormatted = "${fmt.format(box.balance)} $currencySymbol",
                amountValue = box.balance,
                count = boxTxCount,
                sharePercent = pct,
                isWarning = box.balance < 0
            )
        }

        val highlights = mutableListOf<String>()
        val negativeBoxes = boxes.filter { it.balance < 0 }
        if (negativeBoxes.isNotEmpty()) {
            highlights.add("⚠️ تنبيه: يوجد عجز نقدي (رصيد سالب) في: ${negativeBoxes.joinToString("، ") { "${it.name} (${fmt.format(it.balance)})" }}")
        }

        val columns = listOf("#", "الصندوق / البنك", "الصفة", "الحركات", "إجمالي الوارد", "إجمالي الصادر", "الرصيد الحالي", "نسبة السيولة")
        val totalsRow = listOf(
            "الإجمالي",
            "${boxes.size} صندوق",
            "-",
            "${scoped.size}",
            "${fmt.format(grandIn)} $currencySymbol",
            "${fmt.format(grandOut)} $currencySymbol",
            "${fmt.format(totalCash)} $currencySymbol",
            "100%"
        )

        val cashBoxChartPoints = buildCashBoxAnalyticsPoints(boxes, scoped)

        val payload = ChatReportPayload(
            kind = ChatReportKind.CASHBOX_STATEMENT,
            title = "تقرير الصناديق والسيولة النقدية المجمّع",
            subtitle = "${boxes.size} صناديق وحسابات بنكية",
            dateRangeLabel = dateRange.label ?: "الأرصدة الحالية",
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي السيولة المتاحة", "${fmt.format(totalCash)} $currencySymbol", "في ${boxes.size} صناديق", ReportMetricTone.PRIMARY),
                ChatReportKpi("الوارد خلال الفترة", "${fmt.format(grandIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                ChatReportKpi("الصادر خلال الفترة", "${fmt.format(grandOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                ChatReportKpi("أعلى صندوق رصيداً", boxes.maxByOrNull { it.balance }?.name ?: "-", null, ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع السيولة حسب الصناديق",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = grandIn,
            totalOut = grandOut,
            netBalance = totalCash,
            cashBoxAnalytics = cashBoxChartPoints
        )

        val reply = buildString {
            append("🏦 **تقرير الصناديق والسيولة النقدية:**\n")
            append("💰 إجمالي السيولة الفعلية المتاحة: **${fmt.format(totalCash)} $currencySymbol**\n")
            boxes.forEach { box ->
                append("• ${box.name}: **${fmt.format(box.balance)} $currencySymbol**\n")
            }
            if (highlights.isNotEmpty()) append("\n${highlights.joinToString("\n")}")
        }.trim()

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildExpenseAnalysisReport(
        intent: ParsedAccountingIntent,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        categories: List<ExpenseCategory>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val scopedExpenses = filterTransactions(
            allTx = allTx,
            startMillis = dateRange.startMillis,
            endMillis = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            category = intent.category.takeIf { it.isNotBlank() }
        ).filter { it.type == TransactionType.EXPENSE }

        val totalExpenses = scopedExpenses.sumOf { it.amount }
        val categoryMap = categories.associateBy { it.name.lowercase() }
        val grouped = scopedExpenses.groupBy { it.category.ifBlank { "غير مصنف" } }
            .entries
            .sortedByDescending { it.value.sumOf { tx -> tx.amount } }

        val overBudgetAlerts = mutableListOf<String>()
        val breakdown = grouped.map { (catName, txs) ->
            val sum = txs.sumOf { it.amount }
            val share = if (totalExpenses > 0) (sum / totalExpenses) * 100.0 else 0.0
            val catModel = categoryMap[catName.lowercase()]
            val budget = catModel?.monthlyBudget ?: 0.0
            val budgetUsage = if (budget > 0) (sum / budget) * 100.0 else null
            val threshold = catModel?.alertThresholdPercent ?: 80
            val warn = budgetUsage != null && budgetUsage >= threshold
            if (budgetUsage != null && budgetUsage >= 100.0) {
                overBudgetAlerts.add("⚠️ بند [$catName] تجاوز الميزانية (${fmt.format(sum)} من أصل ${fmt.format(budget)} $currencySymbol)")
            } else if (warn) {
                overBudgetAlerts.add("🔔 بند [$catName] استهلك ${String.format(Locale.ENGLISH, "%.0f", budgetUsage)}% من الميزانية")
            }
            ChatReportBreakdownItem(
                label = catName,
                amountFormatted = "${fmt.format(sum)} $currencySymbol",
                amountValue = sum,
                count = txs.size,
                sharePercent = share,
                budgetLimitFormatted = if (budget > 0) "${fmt.format(budget)} $currencySymbol" else null,
                budgetUsagePercent = budgetUsage,
                isWarning = warn
            )
        }

        val spanDays = if (dateRange.startMillis != null && dateRange.endMillis != null) {
            (((dateRange.endMillis - dateRange.startMillis) / 86_400_000L) + 1L).coerceAtLeast(1L)
        } else {
            val minTs = scopedExpenses.minOfOrNull { it.timestamp }
            val maxTs = scopedExpenses.maxOfOrNull { it.timestamp }
            if (minTs != null && maxTs != null) (((maxTs - minTs) / 86_400_000L) + 1L).coerceAtLeast(1L) else 1L
        }
        val dailyAvg = totalExpenses / spanDays.toDouble()
        val topCategory = grouped.firstOrNull()
        val boxMap = boxes.associateBy { it.id }

        val rows = scopedExpenses.sortedByDescending { it.timestamp }.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, tx ->
            val catModel = categoryMap[tx.category.lowercase()]
            val budgetStr = if (catModel != null && catModel.monthlyBudget > 0) "${fmt.format(catModel.monthlyBudget)} $currencySymbol" else "مفتوحة"
            val txCurr = tx.currency.ifBlank { currencySymbol }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.category.ifBlank { "عام" },
                    tx.cashBoxId?.let { boxMap[it]?.name } ?: "-",
                    tx.description.ifBlank { tx.type.titleAr },
                    "${fmt.format(tx.amount)} $txCurr",
                    budgetStr
                ),
                transactionId = tx.id,
                tone = ReportMetricTone.EXPENSE
            )
        }

        val catSuffix = if (intent.category.isNotBlank()) " — بند [${intent.category}]" else ""
        val dateLabel = dateRange.label ?: "كافة الفترات"
        val title = "تقرير وتحليل المصروفات$catSuffix"
        val columns = listOf("#", "سند", "التاريخ", "البند", "الصندوق", "البيان", "المبلغ", "سقف الميزانية")
        val totalsRow = listOf("الإجمالي", "${scopedExpenses.size} بند", "-", "${grouped.size} تصنيف", "-", "مجموع المصروفات", "${fmt.format(totalExpenses)} $currencySymbol", "-")

        val expVisualSeries = grouped.take(8).map { (catName, txs) ->
            val sum = txs.sumOf { it.amount }
            val budget = categoryMap[catName.lowercase()]?.monthlyBudget ?: 0.0
            ChatReportVisualSeriesPoint(
                label = catName,
                primaryValue = sum,
                secondaryValue = budget,
                category = "المصروفات"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.EXPENSE_ANALYSIS,
            title = title,
            subtitle = "${scopedExpenses.size} عملية صرف في ${grouped.size} بنود",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي المصروفات", "${fmt.format(totalExpenses)} $currencySymbol", "${scopedExpenses.size} حركة", ReportMetricTone.EXPENSE),
                ChatReportKpi("المعدل اليومي للصرف", "${fmt.format(dailyAvg)} $currencySymbol", "على مدى $spanDays يوم", ReportMetricTone.INFO),
                ChatReportKpi("أعلى بند صرفاً", topCategory?.key ?: "-", topCategory?.let { "${fmt.format(it.value.sumOf { t -> t.amount })} $currencySymbol" }, ReportMetricTone.WARNING),
                ChatReportKpi("تنبيهات الميزانية", "${overBudgetAlerts.size}", if (overBudgetAlerts.isEmpty()) "ضمن الحدود" else "بنود حرجة", if (overBudgetAlerts.isEmpty()) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
            ),
            highlights = overBudgetAlerts,
            breakdownTitle = "توزيع المصروفات مقابل الميزانية التقديرية",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = scopedExpenses.size,
            categoryFilter = intent.category.takeIf { it.isNotBlank() },
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            totalIn = 0.0,
            totalOut = totalExpenses,
            netBalance = -totalExpenses,
            txTypeNames = listOf(TransactionType.EXPENSE.name),
            visualSeriesTitle = "المصروفات الفعلية مقابل الميزانية",
            visualPrimaryLabel = "المنصرف الفعلي",
            visualSecondaryLabel = "الميزانية التقديرية",
            visualUnitLabel = currencySymbol,
            visualSeries = expVisualSeries
        )

        val reply = buildString {
            append("💸 **$title ($dateLabel):**\n")
            append("🔴 إجمالي المصروفات: **${fmt.format(totalExpenses)} $currencySymbol** (${scopedExpenses.size} عملية)\n")
            append("📆 المتوسط اليومي: **${fmt.format(dailyAvg)} $currencySymbol**\n")
            if (topCategory != null) {
                append("🏷️ أعلى بند إنفاقاً: **${topCategory.key}** (${fmt.format(topCategory.value.sumOf { it.amount })} $currencySymbol)\n")
            }
            if (overBudgetAlerts.isNotEmpty()) {
                append("\n${overBudgetAlerts.joinToString("\n")}\n")
            }
            append("\n📑 الرسوم البيانية وجدول المصروفات التفصيلي جاهز للتصدير أدناه.")
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildProfitAndLossReport(
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allInvoices = repository.getAllInvoicesList()
        val allInvoiceLines = repository.getAllInvoiceLinesList()
        val allTx = repository.getAllTransactionsList()

        val scopedInvoices = if (dateRange.startMillis != null && dateRange.endMillis != null) {
            allInvoices.filter { it.timestamp in dateRange.startMillis..dateRange.endMillis }
        } else allInvoices
        val scopedInvoiceIds = scopedInvoices.map { it.id }.toSet()
        val scopedLines = allInvoiceLines.filter { it.invoiceId in scopedInvoiceIds }

        val scopedTx = filterTransactions(allTx, dateRange.startMillis, dateRange.endMillis)

        val saleInvoices = scopedInvoices.filter { it.type == InvoiceType.SALE }
        val purchaseInvoices = scopedInvoices.filter { it.type == InvoiceType.PURCHASE }

        val invoiceSalesTotal = saleInvoices.sumOf { it.totalAmount }
        val standaloneSalesAndIncome = scopedTx.filter {
            (it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE) &&
                saleInvoices.none { inv -> inv.transactionId == it.id }
        }.sumOf { it.amount }
        val totalRevenue = invoiceSalesTotal + standaloneSalesAndIncome

        val cogs = saleInvoices.sumOf { it.totalCostOfGoods }
        val grossProfit = totalRevenue - cogs
        val grossMargin = if (totalRevenue > 0) (grossProfit / totalRevenue) * 100.0 else 0.0

        val operatingExpenses = scopedTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val netProfit = grossProfit - operatingExpenses
        val netMargin = if (totalRevenue > 0) (netProfit / totalRevenue) * 100.0 else 0.0

        val totalPurchases = purchaseInvoices.sumOf { it.totalAmount } + scopedTx.filter {
            it.type == TransactionType.PRODUCT_PURCHASE && purchaseInvoices.none { inv -> inv.transactionId == it.id }
        }.sumOf { it.amount }

        val saleInvoiceIds = saleInvoices.map { it.id }.toSet()
        val topProducts = scopedLines.filter { it.invoiceId in saleInvoiceIds }
            .groupBy { it.productName }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.lineTotal } }

        val breakdown = topProducts.take(6).map { (prodName, lines) ->
            val rev = lines.sumOf { it.lineTotal }
            val qty = lines.sumOf { it.quantity }
            val share = if (invoiceSalesTotal > 0) (rev / invoiceSalesTotal) * 100.0 else 0.0
            ChatReportBreakdownItem(
                label = "$prodName (${fmt.format(qty)} وحدة)",
                amountFormatted = "${fmt.format(rev)} $currencySymbol",
                amountValue = rev,
                count = lines.size,
                sharePercent = share
            )
        }

        val rows = scopedInvoices.sortedByDescending { it.timestamp }.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, inv ->
            val profitText = if (inv.type == InvoiceType.SALE) "${fmt.format(inv.estimatedProfit)} $currencySymbol" else "-"
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    inv.invoiceNumber,
                    dateTimeFmt.format(Date(inv.timestamp)),
                    inv.type.titleAr,
                    inv.partyName ?: "نقدي",
                    inv.warehouseName,
                    "${fmt.format(inv.totalAmount)} $currencySymbol",
                    "${fmt.format(inv.paidAmount)} $currencySymbol",
                    "${fmt.format(inv.remainingAmount)} $currencySymbol",
                    profitText,
                    inv.paymentStatus.titleAr
                ),
                transactionId = inv.transactionId,
                tone = if (inv.type == InvoiceType.SALE) ReportMetricTone.INCOME else ReportMetricTone.INFO
            )
        }

        val highlights = listOf(
            "تكلفة البضاعة المباعة (COGS): ${fmt.format(cogs)} $currencySymbol",
            "هامش مجمل الربح: ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}% • هامش الربح الصافي: ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%",
            "إجمالي المشتريات بالفترة (${purchaseInvoices.size} فاتورة): ${fmt.format(totalPurchases)} $currencySymbol",
            "المحصل من الفواتير: ${fmt.format(saleInvoices.sumOf { it.paidAmount })} $currencySymbol | المتبقي آجل: ${fmt.format(saleInvoices.sumOf { it.remainingAmount })} $currencySymbol"
        )

        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "رقم الفاتورة", "التاريخ", "النوع", "الطرف", "المخزن", "الإجمالي", "المدفوع", "المتبقي", "الربح", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${scopedInvoices.size} فاتورة",
            "-",
            "-",
            "-",
            "-",
            "${fmt.format(invoiceSalesTotal)} $currencySymbol",
            "${fmt.format(saleInvoices.sumOf { it.paidAmount })} $currencySymbol",
            "${fmt.format(saleInvoices.sumOf { it.remainingAmount })} $currencySymbol",
            "${fmt.format(grossProfit)} $currencySymbol",
            "صافي: ${fmt.format(netProfit)}"
        )

        val plVisualSeries = topProducts.take(8).map { (prodName, lines) ->
            val rev = lines.sumOf { it.lineTotal }
            val lineCogs = lines.sumOf { it.quantity * it.costPriceAtTime }
            ChatReportVisualSeriesPoint(
                label = prodName,
                primaryValue = rev,
                secondaryValue = lineCogs,
                category = "الربحية"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.PROFIT_AND_LOSS,
            title = "تقرير المبيعات والأرباح والخسائر (P&L)",
            subtitle = "${saleInvoices.size} فاتورة مبيعات • ${purchaseInvoices.size} فاتورة مشتريات",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي الإيرادات والمبيعات", "${fmt.format(totalRevenue)} $currencySymbol", "${saleInvoices.size} فاتورة", ReportMetricTone.INCOME),
                ChatReportKpi("مجمل الربح (بعد التكلفة)", "${fmt.format(grossProfit)} $currencySymbol", "هامش ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%", ReportMetricTone.PRIMARY),
                ChatReportKpi("المصروفات التشغيلية", "${fmt.format(operatingExpenses)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي الربح / الخسارة", "${fmt.format(netProfit)} $currencySymbol", "هامش ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%", if (netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
            ),
            highlights = highlights,
            breakdownTitle = "أعلى الأصناف مساهمة في المبيعات",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = scopedInvoices.size,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = totalRevenue,
            totalOut = cogs + operatingExpenses,
            netBalance = netProfit,
            visualSeriesTitle = "إيرادات المبيعات مقابل التكلفة حسب الصنف",
            visualPrimaryLabel = "المبيعات",
            visualSecondaryLabel = "التكلفة",
            visualUnitLabel = currencySymbol,
            visualSeries = plVisualSeries
        )

        val reply = buildString {
            append("📈 **تقرير المبيعات والأرباح والخسائر ($dateLabel):**\n")
            append("🟢 إجمالي المبيعات والإيرادات: **${fmt.format(totalRevenue)} $currencySymbol**\n")
            append("📦 تكلفة البضاعة المباعة (COGS): **${fmt.format(cogs)} $currencySymbol**\n")
            append("💹 مجمل الربح: **${fmt.format(grossProfit)} $currencySymbol** (${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%)\n")
            append("🔴 المصروفات التشغيلية: **${fmt.format(operatingExpenses)} $currencySymbol**\n")
            append("⚖️ صافي الربح التشغيلي: **${fmt.format(netProfit)} $currencySymbol**\n")
            append("🛒 إجمالي المشتريات: **${fmt.format(totalPurchases)} $currencySymbol**")
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildInventoryReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        products: List<Product>,
        warehouses: List<Warehouse>,
        stocks: List<WarehouseStock>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val lower = rawInput.lowercase()
        val lowStockOnly = intent.filterLowStockOnly ||
            lower.contains("نواقص") || lower.contains("ناقصة") || lower.contains("منخفض") || lower.contains("نافد")

        val matchedWh = intent.warehouseName?.takeIf { it.isNotBlank() }?.let { query ->
            SalesInventoryAssistantHelper.findBestWarehouse(query, warehouses)
        }

        val whMap = warehouses.associateBy { it.id }
        val allMovements = repository.getAllMovementsList()
        val scopedMovements = allMovements.filter { mv ->
            val inDate = (dateRange.startMillis == null || mv.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || mv.timestamp <= dateRange.endMillis)
            val inWh = matchedWh == null || mv.warehouseId == matchedWh.id || mv.targetWarehouseId == matchedWh.id
            inDate && inWh
        }

        // Check if querying a single specific product
        val targetProdName = intent.productItems.firstOrNull()?.productName
        if (!targetProdName.isNullOrBlank()) {
            val matchedProd = SalesInventoryAssistantHelper.findBestProduct(targetProdName, products)
            if (matchedProd != null) {
                val prodStocks = stocks.filter { it.productId == matchedProd.id }
                val prodMvs = scopedMovements.filter { it.productId == matchedProd.id }
                val mvIn = prodMvs.filter { it.type.isPositive }.sumOf { it.quantity }
                val mvOut = prodMvs.filter { !it.type.isPositive }.sumOf { it.quantity }
                val rows = prodStocks.mapIndexed { idx, ws ->
                    val whName = whMap[ws.warehouseId]?.name ?: "مخزن"
                    val valCost = ws.quantity * matchedProd.costPrice
                    val valSell = ws.quantity * matchedProd.sellingPrice
                    ChatReportTableRow(
                        cells = listOf(
                            "${idx + 1}",
                            whName,
                            matchedProd.name,
                            "${fmt.format(ws.quantity)} ${matchedProd.unit}",
                            "${fmt.format(matchedProd.costPrice)} $currencySymbol",
                            "${fmt.format(matchedProd.sellingPrice)} $currencySymbol",
                            "${fmt.format(valCost)} $currencySymbol",
                            "${fmt.format(valSell)} $currencySymbol"
                        ),
                        tone = if (ws.quantity <= matchedProd.minAlertQuantity) ReportMetricTone.WARNING else ReportMetricTone.INCOME
                    )
                }
                val prodVisualSeries = prodStocks.map { ws ->
                    ChatReportVisualSeriesPoint(
                        label = whMap[ws.warehouseId]?.name ?: "مخزن",
                        primaryValue = ws.quantity * matchedProd.sellingPrice,
                        secondaryValue = ws.quantity * matchedProd.costPrice,
                        category = "توزيع المخازن"
                    )
                }
                val columns = listOf("#", "المخزن", "الصنف", "الكمية", "التكلفة", "سعر البيع", "قيمة التكلفة", "القيمة البيعية")
                val payload = ChatReportPayload(
                    kind = ChatReportKind.INVENTORY_VALUATION,
                    title = "بطاقة وتقييم الصنف: ${matchedProd.name}",
                    subtitle = "متوفر ${fmt.format(matchedProd.quantity)} ${matchedProd.unit} في ${prodStocks.size} مخزن",
                    dateRangeLabel = dateRange.label ?: "الرصيد الفعلي الحالي",
                    currencySymbol = currencySymbol,
                    kpis = listOf(
                        ChatReportKpi("إجمالي الكمية", "${fmt.format(matchedProd.quantity)} ${matchedProd.unit}", null, ReportMetricTone.PRIMARY),
                        ChatReportKpi("قيمة التكلفة", "${fmt.format(matchedProd.totalCostValue)} $currencySymbol", "سعر ${fmt.format(matchedProd.costPrice)}", ReportMetricTone.INFO),
                        ChatReportKpi("القيمة البيعية المتوقعة", "${fmt.format(matchedProd.totalSellingValue)} $currencySymbol", "سعر ${fmt.format(matchedProd.sellingPrice)}", ReportMetricTone.INCOME),
                        ChatReportKpi("حركة الصنف المسجلة", "${prodMvs.size} حركة", "+${fmt.format(mvIn)} وارد | -${fmt.format(mvOut)} صادر", ReportMetricTone.PRIMARY)
                    ),
                    highlights = listOf(
                        "ربح الوحدة التقديري: ${fmt.format(matchedProd.profitPerUnit)} $currencySymbol (${String.format(Locale.ENGLISH, "%.1f", matchedProd.profitMarginPercent)}%)",
                        "إجمالي الحركات المسجلة على الصنف: ${prodMvs.size} حركة (وارد +${fmt.format(mvIn)} / صادر -${fmt.format(mvOut)})"
                    ),
                    columns = columns,
                    rows = rows,
                    totalRowCount = rows.size,
                    warehouseName = matchedWh?.name,
                    productName = matchedProd.name,
                    visualSeriesTitle = "تقييم [${matchedProd.name}] حسب المخازن",
                    visualPrimaryLabel = "القيمة البيعية",
                    visualSecondaryLabel = "التكلفة",
                    visualUnitLabel = currencySymbol,
                    visualSeries = prodVisualSeries
                )
                val reply = "📦 **بطاقة جرد الصنف (${matchedProd.name}):**\n• الإجمالي المتوفر: **${fmt.format(matchedProd.quantity)} ${matchedProd.unit}**\n• التكلفة: ${fmt.format(matchedProd.costPrice)} | البيع: ${fmt.format(matchedProd.sellingPrice)} $currencySymbol\n• القيمة الإجمالية بالتكلفة: **${fmt.format(matchedProd.totalCostValue)} $currencySymbol** • الحركات: ${prodMvs.size}"
                return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true, actionType = "INVENTORY_QUERY")
            }
        }

        var totalUnits = 0.0
        var totalCostVal = 0.0
        var totalSellVal = 0.0
        var lowOrOutCount = 0

        val rows = mutableListOf<ChatReportTableRow>()
        val scopedProducts = products.filter { prod ->
            val qtyInScope = if (matchedWh != null) {
                stocks.filter { it.productId == prod.id && it.warehouseId == matchedWh.id }.sumOf { it.quantity }
            } else prod.quantity
            !lowStockOnly || qtyInScope <= prod.minAlertQuantity
        }.sortedByDescending { it.totalCostValue }

        scopedProducts.forEachIndexed { idx, prod ->
            val qty = if (matchedWh != null) {
                stocks.filter { it.productId == prod.id && it.warehouseId == matchedWh.id }.sumOf { it.quantity }
            } else prod.quantity

            val distText = if (matchedWh != null) {
                matchedWh.name
            } else {
                stocks.filter { it.productId == prod.id && it.quantity != 0.0 }
                    .joinToString(" | ") { ws -> "${whMap[ws.warehouseId]?.name ?: "مخزن"}: ${fmt.format(ws.quantity)}" }
                    .ifBlank { "المخزن الرئيسي" }
            }

            val costVal = qty * prod.costPrice
            val sellVal = qty * prod.sellingPrice
            totalUnits += qty
            totalCostVal += costVal
            totalSellVal += sellVal
            val isLow = qty <= prod.minAlertQuantity
            if (isLow) lowOrOutCount++
            val statusStr = when {
                qty <= 0 -> "نافد ⛔"
                qty <= prod.minAlertQuantity -> "منخفض ⚠️"
                else -> "متوفر ✅"
            }

            rows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "${idx + 1}",
                        prod.name,
                        prod.category.ifBlank { "عام" },
                        distText,
                        "${fmt.format(qty)} ${prod.unit}",
                        "${fmt.format(prod.costPrice)} $currencySymbol",
                        "${fmt.format(prod.sellingPrice)} $currencySymbol",
                        "${fmt.format(costVal)} $currencySymbol",
                        statusStr
                    ),
                    tone = when {
                        qty <= 0 -> ReportMetricTone.EXPENSE
                        qty <= prod.minAlertQuantity -> ReportMetricTone.WARNING
                        else -> ReportMetricTone.INCOME
                    }
                )
            )
        }

        val totalWhUnits = stocks.sumOf { it.quantity }.coerceAtLeast(1.0)
        val whBreakdown = warehouses.map { wh ->
            val whStocks = stocks.filter { it.warehouseId == wh.id }
            val whQty = whStocks.sumOf { it.quantity }
            val whCostVal = whStocks.sumOf { ws ->
                val pCost = products.firstOrNull { it.id == ws.productId }?.costPrice ?: 0.0
                ws.quantity * pCost
            }
            ChatReportBreakdownItem(
                label = wh.name,
                amountFormatted = "${fmt.format(whCostVal)} $currencySymbol (${fmt.format(whQty)} وحدة)",
                amountValue = whCostVal,
                count = whStocks.count { it.quantity > 0 },
                sharePercent = (whQty / totalWhUnits) * 100.0
            )
        }

        val invVisualSeries = if (matchedWh == null && warehouses.size > 1) {
            warehouses.map { wh ->
                val whStocks = stocks.filter { it.warehouseId == wh.id }
                val costSum = whStocks.sumOf { ws -> (products.firstOrNull { it.id == ws.productId }?.costPrice ?: 0.0) * ws.quantity }
                val sellSum = whStocks.sumOf { ws -> (products.firstOrNull { it.id == ws.productId }?.sellingPrice ?: 0.0) * ws.quantity }
                ChatReportVisualSeriesPoint(wh.name, sellSum, costSum, "المخازن")
            }
        } else {
            scopedProducts.take(8).map { prod ->
                val qty = if (matchedWh != null) {
                    stocks.filter { it.productId == prod.id && it.warehouseId == matchedWh.id }.sumOf { it.quantity }
                } else prod.quantity
                ChatReportVisualSeriesPoint(prod.name, qty * prod.sellingPrice, qty * prod.costPrice, "الأصناف")
            }
        }

        val scopeTitle = when {
            lowStockOnly && matchedWh != null -> "تقرير نواقص مخزون (${matchedWh.name})"
            lowStockOnly -> "تقرير النواقص والأصناف تحت حد الطلب"
            matchedWh != null -> "جرد وتقييم مخزون (${matchedWh.name})"
            else -> "التقرير الشامل لجرد وتقييم المخزون"
        }

        val expectedProfit = totalSellVal - totalCostVal
        val columns = listOf("#", "الصنف", "التصنيف", "المخزن/التوزيع", "الكمية", "سعر التكلفة", "سعر البيع", "قيمة المخزون", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${scopedProducts.size} صنف",
            "-",
            "${warehouses.size} مخزن",
            "${fmt.format(totalUnits)} وحدة",
            "-",
            "${fmt.format(totalSellVal)} $currencySymbol",
            "${fmt.format(totalCostVal)} $currencySymbol",
            "ربح متوقع: ${fmt.format(expectedProfit)}"
        )

        val mvInTotal = scopedMovements.filter { it.type.isPositive }.sumOf { it.quantity }
        val mvOutTotal = scopedMovements.filter { !it.type.isPositive }.sumOf { it.quantity }
        val highlights = mutableListOf<String>()
        if (lowOrOutCount > 0) {
            highlights.add("⚠️ يوجد $lowOrOutCount صنف وصل لحد الطلب الأدنى أو نفد من المخزون")
        } else {
            highlights.add("✅ كافة الأصناف بمستويات مخزون آمنة ومستقرة")
        }
        highlights.add("الربح البيعي المتوقع من تصفية المخزون الحالي: ${fmt.format(expectedProfit)} $currencySymbol")
        if (scopedMovements.isNotEmpty()) {
            highlights.add("ملخص دوران المخزون: ${scopedMovements.size} حركة (وارد +${fmt.format(mvInTotal)} / صادر -${fmt.format(mvOutTotal)} وحدة)")
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.INVENTORY_VALUATION,
            title = scopeTitle,
            subtitle = "${scopedProducts.size} صنف • ${warehouses.size} مخازن • ${scopedMovements.size} حركة",
            dateRangeLabel = dateRange.label ?: "الجرد الفعلي الحالي",
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("قيمة المخزون (بالتكلفة)", "${fmt.format(totalCostVal)} $currencySymbol", "${scopedProducts.size} صنف", ReportMetricTone.PRIMARY),
                ChatReportKpi("القيمة البيعية التقديرية", "${fmt.format(totalSellVal)} $currencySymbol", "ربح متوقع ${fmt.format(expectedProfit)}", ReportMetricTone.INCOME),
                ChatReportKpi("إجمالي الوحدات", fmt.format(totalUnits), "في ${warehouses.size} مخازن", ReportMetricTone.INFO),
                ChatReportKpi("تنبيهات النواقص", "$lowOrOutCount", "تحت حد الطلب", if (lowOrOutCount > 0) ReportMetricTone.WARNING else ReportMetricTone.INCOME)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع قيمة المخزون حسب المخازن",
            breakdown = whBreakdown,
            columns = columns,
            rows = rows.take(MAX_STORED_TABLE_ROWS),
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            warehouseName = matchedWh?.name,
            totalIn = totalSellVal,
            totalOut = totalCostVal,
            netBalance = expectedProfit,
            visualSeriesTitle = "تقييم المخزون (القيمة البيعية مقابل التكلفة)",
            visualPrimaryLabel = "القيمة البيعية",
            visualSecondaryLabel = "قيمة التكلفة",
            visualUnitLabel = currencySymbol,
            visualSeries = invVisualSeries
        )

        val reply = buildString {
            append("🏪 **$scopeTitle:**\n")
            append("📦 عدد الأصناف: **${scopedProducts.size}** | إجمالي الوحدات: **${fmt.format(totalUnits)}**\n")
            append("💰 قيمة المخزون بسعر التكلفة: **${fmt.format(totalCostVal)} $currencySymbol**\n")
            append("💵 القيمة البيعية المتوقعة: **${fmt.format(totalSellVal)} $currencySymbol** (ربح متوقع: ${fmt.format(expectedProfit)})\n")
            append(highlights.joinToString("\n"))
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildTrialBalanceAndAuditReport(
        rawInput: String,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val trialRows = repository.getTrialBalance()
        val summary = repository.getFinancialSummary()
        val audit = repository.runAudit()
        val allTx = repository.getAllTransactionsList()
        val cashBoxPoints = buildCashBoxAnalyticsPoints(boxes, allTx)
        val debtPoints = buildDebtAnalyticsPoints(parties, allTx)
        val totalReceivables = parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val totalPayables = parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }

        val totalDebit = trialRows.sumOf { it.totalDebit }
        val totalCredit = trialRows.sumOf { it.totalCredit }
        val isBalanced = abs(totalDebit - totalCredit) < 0.01

        val rows = trialRows.mapIndexed { idx, row ->
            val status = when {
                row.netDebit > 0 -> "مدين"
                row.netCredit > 0 -> "دائن"
                else -> "متزن"
            }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    row.accountName,
                    row.category.titleAr,
                    if (row.totalDebit > 0) "${fmt.format(row.totalDebit)} $currencySymbol" else "-",
                    if (row.totalCredit > 0) "${fmt.format(row.totalCredit)} $currencySymbol" else "-",
                    if (row.netDebit > 0) "${fmt.format(row.netDebit)} $currencySymbol" else "-",
                    if (row.netCredit > 0) "${fmt.format(row.netCredit)} $currencySymbol" else "-",
                    status
                ),
                tone = if (row.netDebit > 0) ReportMetricTone.INCOME else ReportMetricTone.PRIMARY
            )
        }

        val highlights = mutableListOf<String>()
        highlights.add(
            if (isBalanced) "✅ ميزان المراجعة متوازن محاسبياً 100% (المدين = الدائن = ${fmt.format(totalDebit)} $currencySymbol)"
            else "⚠️ فارق غير متوازن في دفتر اليومية: ${fmt.format(abs(totalDebit - totalCredit))} $currencySymbol"
        )
        highlights.add("القيود المفحوصة: ${audit.totalJournalEntriesAudited} قيد مزدوج • الحركات: ${audit.totalTransactionsAudited} • الصناديق: ${audit.totalCashBoxesChecked} • الأطراف: ${audit.totalPartiesChecked}")
        audit.anomalies.take(5).forEach { anomaly ->
            val badge = when (anomaly.severity) {
                AnomalySeverity.HIGH -> "🚨"
                AnomalySeverity.MEDIUM -> "⚠️"
                AnomalySeverity.LOW -> "ℹ️"
            }
            highlights.add("$badge [${anomaly.severity.titleAr}] ${anomaly.title}: ${anomaly.description}")
        }
        if (audit.anomalies.isEmpty()) {
            highlights.add("🎉 الفحص الآلي سليم: لا توجد صناديق مكشوفة أو قيود غير متزنة.")
        }

        val columns = listOf("#", "اسم الحساب", "التصنيف", "مجموع مدين", "مجموع دائن", "صافي مدين", "صافي دائن", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${trialRows.size} حساب",
            "القيد المزدوج",
            "${fmt.format(totalDebit)} $currencySymbol",
            "${fmt.format(totalCredit)} $currencySymbol",
            "${fmt.format(trialRows.sumOf { it.netDebit })} $currencySymbol",
            "${fmt.format(trialRows.sumOf { it.netCredit })} $currencySymbol",
            if (isBalanced) "متوازن ✓" else "فارق"
        )

        val title = if (rawInput.contains("تدقيق") || rawInput.contains("دقق") || rawInput.contains("audit", true)) {
            "تقرير التدقيق المالي وميزان المراجعة"
        } else {
            "ميزان المراجعة العام والقوائم المالية"
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.TRIAL_BALANCE_AUDIT,
            title = title,
            subtitle = "نظام القيد المزدوج • ${audit.totalJournalEntriesAudited} قيد",
            dateRangeLabel = "حتى تاريخه",
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي الأصول", "${fmt.format(summary.totalAssets)} $currencySymbol", "الخصوم: ${fmt.format(summary.totalLiabilities)}", ReportMetricTone.PRIMARY),
                ChatReportKpi("رأس المال العامل", "${fmt.format(summary.workingCapital)} $currencySymbol", "سيولة ${String.format(Locale.ENGLISH, "%.2f", summary.liquidityRatio)}", ReportMetricTone.INFO),
                ChatReportKpi("صافي الربح", "${fmt.format(summary.netProfit)} $currencySymbol", "إيرادات ${fmt.format(summary.totalRevenue)}", if (summary.netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
                ChatReportKpi("حالة التوازن والتدقيق", if (isBalanced) "متوازن 100%" else "فارق!", "${audit.anomalies.size} ملاحظات", if (isBalanced && audit.anomalies.none { it.severity == AnomalySeverity.HIGH }) ReportMetricTone.INCOME else ReportMetricTone.WARNING)
            ),
            highlights = highlights,
            columns = columns,
            rows = rows.take(MAX_STORED_TABLE_ROWS),
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            totalIn = totalDebit,
            totalOut = totalCredit,
            netBalance = summary.netProfit,
            cashBoxAnalytics = cashBoxPoints,
            debtAnalytics = debtPoints,
            totalReceivables = totalReceivables,
            totalPayables = totalPayables
        )

        val reply = buildString {
            append("⚖️ **$title**\n")
            append("• الأصول: **${fmt.format(summary.totalAssets)} $currencySymbol** | الخصوم: **${fmt.format(summary.totalLiabilities)} $currencySymbol**\n")
            append("• رأس المال العامل: **${fmt.format(summary.workingCapital)} $currencySymbol**\n")
            append("• الإيرادات: **${fmt.format(summary.totalRevenue)} $currencySymbol** | المصروفات: **${fmt.format(summary.totalExpenses)} $currencySymbol**\n")
            append("• صافي الربح: **${fmt.format(summary.netProfit)} $currencySymbol**\n\n")
            append(highlights.joinToString("\n"))
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildVouchersReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }

        val voucherIdFilter = intent.voucherNumberFilter ?: LocalAccountingNLP.extractVoucherNumber(rawInput)
        val requestedTypes = intent.targetTxTypes.ifEmpty {
            LocalAccountingNLP.detectRequestedVoucherTypes(ArabicDateParser.normalizeDigits(rawInput).lowercase())
        }
        val matchedParty = intent.partyName?.takeIf { it.isNotBlank() }?.let { findMatchingParty(it, parties) }
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.equals(query, ignoreCase = true) }
                ?: boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }

        val filtered = if (voucherIdFilter != null) {
            allTx.filter { it.id == voucherIdFilter }
        } else {
            filterTransactions(
                allTx = allTx,
                startMillis = dateRange.startMillis,
                endMillis = dateRange.endMillis,
                partyId = matchedParty?.id,
                cashBoxId = matchedBox?.id,
                category = intent.category.takeIf { it.isNotBlank() },
                minAmount = intent.minAmount,
                maxAmount = intent.maxAmount,
                txType = intent.transactionType,
                txTypes = requestedTypes.takeIf { it.isNotEmpty() }?.toSet(),
                searchKeyword = intent.searchKeyword,
                partyMap = partyMap,
                boxMap = boxMap
            )
        }

        val receiptsVouchers = filtered.filter { isCashInflow(it.type) }
        val paymentsVouchers = filtered.filter { isCashOutflow(it.type) }
        val creditAndOtherVouchers = filtered.filter { !isCashInflow(it.type) && !isCashOutflow(it.type) }

        val receiptsTotal = receiptsVouchers.sumOf { it.amount }
        val paymentsTotal = paymentsVouchers.sumOf { it.amount }
        val otherTotal = creditAndOtherVouchers.sumOf { it.amount }
        val netCashEffect = receiptsTotal - paymentsTotal

        val highestFirst = intent.sortBy.equals("HIGHEST", ignoreCase = true)
        val oldestFirst = intent.sortBy.equals("OLDEST", ignoreCase = true)
        val sortedTx = when {
            highestFirst -> filtered.sortedByDescending { it.amount }
            oldestFirst -> filtered.sortedWith(compareBy({ it.timestamp }, { it.id }))
            else -> filtered.sortedWith(compareByDescending<TransactionRecord> { it.timestamp }.thenByDescending { it.id })
        }

        val rows = sortedTx.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, tx ->
            val partyName = tx.partyId?.let { partyMap[it]?.name } ?: "-"
            val boxLabel = when {
                tx.type == TransactionType.TRANSFER -> {
                    val fromName = tx.cashBoxId?.let { boxMap[it]?.name } ?: "صندوق"
                    val toName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: "هدف"
                    "$fromName ← $toName"
                }
                tx.cashBoxId != null -> boxMap[tx.cashBoxId]?.name ?: "-"
                else -> "-"
            }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            val effectLabel = when {
                isCashInflow(tx.type) -> "قبض/وارد (+)"
                isCashOutflow(tx.type) -> "صرف/دفع (-)"
                tx.type == TransactionType.TRANSFER -> "تحويل بين صناديق"
                tx.type == TransactionType.SETTLEMENT -> "تسوية رصيد"
                else -> "قيد ذمم آجل"
            }
            val tone = when {
                isCashInflow(tx.type) -> ReportMetricTone.INCOME
                isCashOutflow(tx.type) -> ReportMetricTone.EXPENSE
                tx.type == TransactionType.TRANSFER || tx.type == TransactionType.SETTLEMENT -> ReportMetricTone.INFO
                else -> ReportMetricTone.WARNING
            }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.type.titleAr,
                    partyName,
                    boxLabel,
                    tx.category.ifBlank { "-" },
                    tx.description.ifBlank { tx.type.titleAr },
                    "${fmt.format(tx.amount)} $txCurr",
                    effectLabel
                ),
                transactionId = tx.id,
                tone = tone
            )
        }

        val highlights = mutableListOf<String>()
        if (voucherIdFilter != null) {
            val single = filtered.firstOrNull()
            if (single == null) {
                highlights.add("⚠️ لم يتم العثور على سند برقم #$voucherIdFilter في قاعدة البيانات.")
            } else {
                val pName = single.partyId?.let { partyMap[it]?.name } ?: "بدون طرف محدد"
                val bName = single.cashBoxId?.let { boxMap[it]?.name } ?: "بدون صندوق"
                highlights.add("✅ سند رقم #${single.id} (${single.type.titleAr}) بتاريخ ${dateTimeFmt.format(Date(single.timestamp))}")
                highlights.add("💵 المبلغ: ${fmt.format(single.amount)} ${single.currency.ifBlank { currencySymbol }} • الصندوق: $bName • الطرف: $pName")
                if (single.description.isNotBlank()) highlights.add("📝 البيان: ${single.description}")
            }
        } else {
            val transfersCount = filtered.count { it.type == TransactionType.TRANSFER }
            val settlementsCount = filtered.count { it.type == TransactionType.SETTLEMENT }
            val creditCount = filtered.count { it.type == TransactionType.CUSTOMER_NEW_DEBIT || it.type == TransactionType.SUPPLIER_NEW_CREDIT }
            highlights.add("توزيع السندات: ${receiptsVouchers.size} قبض/وارد • ${paymentsVouchers.size} صرف/دفع • $transfersCount تحويل • $creditCount قيد آجل • $settlementsCount تسوية")
            val topTx = filtered.maxByOrNull { it.amount }
            if (topTx != null) {
                highlights.add("أكبر سند قيمةً: #${topTx.id} (${topTx.type.titleAr}) بمبلغ ${fmt.format(topTx.amount)} $currencySymbol")
            }
            if (filtered.isEmpty()) {
                highlights.add("ℹ️ لا توجد سندات مطابقة للمعايير المحددة حالياً.")
            }
        }

        val title = when {
            voucherIdFilter != null -> "تقرير تفاصيل السند رقم #$voucherIdFilter"
            requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_RECEIPT || it == TransactionType.INCOME } -> "تقرير سندات القبض والإيرادات"
            requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.SUPPLIER_PAYMENT || it == TransactionType.EXPENSE } -> "تقرير سندات الصرف والمدفوعات"
            requestedTypes == listOf(TransactionType.TRANSFER) -> "تقرير سندات التحويل بين الصناديق"
            requestedTypes == listOf(TransactionType.SETTLEMENT) -> "تقرير سندات التسويات"
            requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_NEW_DEBIT || it == TransactionType.SUPPLIER_NEW_CREDIT } -> "تقرير سندات القيد والذمم الآجلة"
            else -> "تقرير وسجل السندات التفصيلي"
        } + (matchedParty?.let { " — [${it.name}]" } ?: "") + (matchedBox?.let { " — [${it.name}]" } ?: "")

        val filterSummary = buildList {
            dateRange.label?.let { add(it) }
            matchedParty?.let { add("الطرف: ${it.name}") }
            matchedBox?.let { add("الصندوق: ${it.name}") }
            intent.category.takeIf { it.isNotBlank() }?.let { add("البند: $it") }
            intent.searchKeyword?.takeIf { it.isNotBlank() }?.let { add("بحث: $it") }
        }.joinToString(" • ").ifBlank {
            if (requestedTypes.isEmpty()) "جميع أنواع السندات (${filtered.size} سند)"
            else "${requestedTypes.joinToString("، ") { it.titleAr }} (${filtered.size} سند)"
        }

        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "رقم السند", "التاريخ", "نوع السند", "الطرف", "الصندوق", "التصنيف", "البيان", "المبلغ", "الأثر")
        val totalsRow = listOf(
            "الإجمالي",
            "${filtered.size} سند",
            "-",
            "-",
            "-",
            "-",
            "-",
            "صافي الأثر النقدي",
            "${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol",
            "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)}"
        )

        val visualSeries = filtered.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.amount } }
            .map { (type, list) ->
                val sum = list.sumOf { it.amount }
                ChatReportVisualSeriesPoint(
                    label = type.titleAr,
                    primaryValue = if (isCashInflow(type)) sum else 0.0,
                    secondaryValue = if (isCashOutflow(type)) sum else sum,
                    category = "أنواع السندات"
                )
            }

        val payload = ChatReportPayload(
            kind = ChatReportKind.VOUCHERS_REPORT,
            title = title,
            subtitle = filterSummary,
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي السندات", "${filtered.size} سند", "إجمالي القيم ${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol", ReportMetricTone.PRIMARY),
                ChatReportKpi("سندات القبض والوارد", "${fmt.format(receiptsTotal)} $currencySymbol", "${receiptsVouchers.size} سند", ReportMetricTone.INCOME),
                ChatReportKpi("سندات الصرف والدفع", "${fmt.format(paymentsTotal)} $currencySymbol", "${paymentsVouchers.size} سند", ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي النقد / القيود الأخرى", "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)} $currencySymbol", "تحويل وآجل: ${creditAndOtherVouchers.size} سند", ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع السندات حسب النوع",
            breakdown = buildTypeBreakdown(filtered, currencySymbol),
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = filtered.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            cashBoxId = matchedBox?.id,
            cashBoxName = matchedBox?.name,
            categoryFilter = intent.category.takeIf { it.isNotBlank() },
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            totalIn = receiptsTotal,
            totalOut = paymentsTotal,
            netBalance = netCashEffect,
            txTypeNames = requestedTypes.map { it.name },
            visualSeriesTitle = "حجم السندات حسب نوع الحركة",
            visualPrimaryLabel = "قبض ووارد",
            visualSecondaryLabel = "صرف وتحويلات/قيود",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries,
            searchKeyword = intent.searchKeyword
        )

        val reply = buildString {
            append("🧾 **$title**\n")
            append("🗓️ الفترة: $dateLabel | عدد السندات: **${filtered.size}**\n")
            append("🟢 سندات القبض والوارد (${receiptsVouchers.size}): **+${fmt.format(receiptsTotal)} $currencySymbol**\n")
            append("🔴 سندات الصرف والدفع (${paymentsVouchers.size}): **-${fmt.format(paymentsTotal)} $currencySymbol**\n")
            if (creditAndOtherVouchers.isNotEmpty()) {
                append("🔄 تحويلات وقيود وتسويات (${creditAndOtherVouchers.size}): **${fmt.format(otherTotal)} $currencySymbol**\n")
            }
            if (highlights.isNotEmpty()) {
                append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
            }
            append("\n📑 اضغط على أي صف سند لاستعراض تفاصيله وطباعته أو تصدير التقرير PDF / Excel.")
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty?.name
        )
    }

    private suspend fun buildCustomLedgerReport(
        intent: ParsedAccountingIntent,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val matchedParty = intent.partyName?.takeIf { it.isNotBlank() }?.let { findMatchingParty(it, parties) }
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }

        val filtered = filterTransactions(
            allTx = allTx,
            startMillis = dateRange.startMillis,
            endMillis = dateRange.endMillis,
            partyId = matchedParty?.id,
            cashBoxId = matchedBox?.id,
            category = intent.category.takeIf { it.isNotBlank() },
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            txType = intent.transactionType,
            txTypes = intent.targetTxTypes.takeIf { it.isNotEmpty() }?.toSet(),
            searchKeyword = intent.searchKeyword,
            partyMap = partyMap,
            boxMap = boxMap
        )

        val totalIn = filtered.filter { isCashInflow(it.type) }.sumOf { it.amount }
        val totalOut = filtered.filter { isCashOutflow(it.type) }.sumOf { it.amount }
        val net = totalIn - totalOut

        val highestFirst = intent.sortBy.equals("HIGHEST", ignoreCase = true)
        val oldestFirst = intent.sortBy.equals("OLDEST", ignoreCase = true)
        val tableData = buildLedgerTable(
            txList = filtered,
            partyMap = partyMap,
            boxMap = boxMap,
            currencySymbol = currencySymbol,
            newestFirst = !oldestFirst,
            highestFirst = highestFirst
        )

        val filtersDesc = buildList {
            dateRange.label?.let { add(it) }
            matchedParty?.let { add("الطرف: ${it.name}") }
            matchedBox?.let { add("الصندوق: ${it.name}") }
            intent.category.takeIf { it.isNotBlank() }?.let { add("بند: $it") }
            intent.searchKeyword?.takeIf { it.isNotBlank() }?.let { add("كلمة البحث: $it") }
            intent.minAmount?.let { add("أكبر من ${fmt.format(it)}") }
            intent.maxAmount?.let { add("أصغر من ${fmt.format(it)}") }
        }.joinToString(" • ").ifBlank { "كافة السجلات" }

        val title = intent.searchKeyword?.takeIf { it.isNotBlank() }?.let { "تقرير نتائج البحث عن: $it" }
            ?: "تقرير العمليات المخصص"
        val highlights = if (filtered.isEmpty()) {
            listOf("ℹ️ لم يتم العثور على عمليات مطابقة لمعايير البحث الحالية ($filtersDesc).")
        } else emptyList()

        val payload = ChatReportPayload(
            kind = ChatReportKind.CUSTOM_LEDGER,
            title = title,
            subtitle = filtersDesc,
            dateRangeLabel = dateRange.label ?: "كافة الفترات",
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("الوارد (+)", "${fmt.format(totalIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                ChatReportKpi("المنصرف (-)", "${fmt.format(totalOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                ChatReportKpi("الصافي", "${fmt.format(net)} $currencySymbol", null, ReportMetricTone.PRIMARY),
                ChatReportKpi("السجلات المطابقة", "${filtered.size}", null, ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع النتائج حسب نوع الحركة",
            breakdown = buildTypeBreakdown(filtered, currencySymbol),
            columns = tableData.columns,
            rows = tableData.rows,
            totalsRow = tableData.totalsRow,
            totalRowCount = filtered.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            cashBoxId = matchedBox?.id,
            cashBoxName = matchedBox?.name,
            categoryFilter = intent.category.takeIf { it.isNotBlank() },
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            totalIn = totalIn,
            totalOut = totalOut,
            netBalance = net,
            txTypeNames = (intent.targetTxTypes.takeIf { it.isNotEmpty() } ?: listOfNotNull(intent.transactionType)).map { it.name },
            searchKeyword = intent.searchKeyword
        )

        val reply = """
            🔎 **$title**
            📌 الفلاتر: $filtersDesc
            🟢 الوارد (+): **${fmt.format(totalIn)} $currencySymbol**
            🔴 الصادر (-): **${fmt.format(totalOut)} $currencySymbol**
            ⚖️ الصافي: **${fmt.format(net)} $currencySymbol** (${filtered.size} عملية)
        """.trimIndent()

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    // =====================================================
    // Shared Pure Deterministic Accounting Helpers
    // =====================================================

    private data class LedgerTableResult(
        val columns: List<String>,
        val rows: List<ChatReportTableRow>,
        val totalsRow: List<String>
    )

    private fun buildLedgerTable(
        txList: List<TransactionRecord>,
        partyMap: Map<Long, Party>,
        boxMap: Map<Long, CashBox>,
        currencySymbol: String,
        newestFirst: Boolean = true,
        highestFirst: Boolean = false
    ): LedgerTableResult {
        val chronological = txList.sortedWith(compareBy({ it.timestamp }, { it.id }))
        var running = 0.0
        val computed = chronological.mapIndexed { idx, tx ->
            val debit = if (isLedgerDebit(tx.type)) tx.amount else 0.0
            val credit = if (!isLedgerDebit(tx.type) && tx.type != TransactionType.TRANSFER) tx.amount else 0.0
            running += (debit - credit)
            val partyName = tx.partyId?.let { partyMap[it]?.name } ?: "-"
            val boxLabel = when {
                tx.type == TransactionType.TRANSFER -> {
                    val fromName = tx.cashBoxId?.let { boxMap[it]?.name } ?: "صندوق"
                    val toName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: "هدف"
                    "$fromName ← $toName"
                }
                tx.cashBoxId != null -> boxMap[tx.cashBoxId]?.name ?: "-"
                else -> "-"
            }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            val debitCell = if (debit > 0) "${fmt.format(debit)} $txCurr" else if (tx.type == TransactionType.TRANSFER) "${fmt.format(tx.amount)} (تحويل)" else "-"
            val creditCell = if (credit > 0) "${fmt.format(credit)} $txCurr" else "-"

            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.type.titleAr,
                    tx.category.ifBlank { "-" },
                    partyName,
                    boxLabel,
                    tx.description.ifBlank { tx.type.titleAr },
                    debitCell,
                    creditCell,
                    "${fmt.format(running)} $currencySymbol"
                ),
                transactionId = tx.id,
                tone = when {
                    debit > 0 -> ReportMetricTone.INCOME
                    credit > 0 -> ReportMetricTone.EXPENSE
                    else -> ReportMetricTone.INFO
                }
            ) to tx.amount
        }

        val orderedRows = when {
            highestFirst -> computed.sortedByDescending { it.second }.map { it.first }
            newestFirst -> computed.asReversed().map { it.first }
            else -> computed.map { it.first }
        }.take(MAX_STORED_TABLE_ROWS)

        val totalD = chronological.filter { isLedgerDebit(it.type) }.sumOf { it.amount }
        val totalC = chronological.filter { !isLedgerDebit(it.type) && it.type != TransactionType.TRANSFER }.sumOf { it.amount }
        val net = totalD - totalC

        val columns = listOf("#", "سند", "التاريخ", "النوع", "التصنيف", "الطرف", "الصندوق", "البيان", "مدين / وارد", "دائن / منصرف", "التراكمي")
        val totalsRow = listOf(
            "الإجمالي",
            "${txList.size} حركة",
            "-",
            "-",
            "-",
            "-",
            "-",
            "المجموع الكلي",
            "${fmt.format(totalD)} $currencySymbol",
            "${fmt.format(totalC)} $currencySymbol",
            "${fmt.format(net)} $currencySymbol"
        )
        return LedgerTableResult(columns, orderedRows, totalsRow)
    }

    private fun buildTypeBreakdown(
        txList: List<TransactionRecord>,
        currencySymbol: String
    ): List<ChatReportBreakdownItem> {
        val total = txList.sumOf { it.amount }.coerceAtLeast(1.0)
        return txList.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.amount } }
            .map { (type, list) ->
                val sum = list.sumOf { it.amount }
                ChatReportBreakdownItem(
                    label = type.titleAr,
                    amountFormatted = "${fmt.format(sum)} $currencySymbol",
                    amountValue = sum,
                    count = list.size,
                    sharePercent = (sum / total) * 100.0,
                    isWarning = isCashOutflow(type)
                )
            }
    }

    fun filterTransactions(
        allTx: List<TransactionRecord>,
        startMillis: Long? = null,
        endMillis: Long? = null,
        partyId: Long? = null,
        cashBoxId: Long? = null,
        category: String? = null,
        minAmount: Double? = null,
        maxAmount: Double? = null,
        txType: TransactionType? = null,
        txTypes: Set<TransactionType>? = null,
        searchKeyword: String? = null,
        partyMap: Map<Long, Party> = emptyMap(),
        boxMap: Map<Long, CashBox> = emptyMap()
    ): List<TransactionRecord> {
        val kw = searchKeyword?.trim()?.takeIf { it.isNotBlank() }
        return allTx.filter { tx ->
            val matchesKw = if (kw == null) true else {
                val pName = tx.partyId?.let { partyMap[it]?.name } ?: ""
                val bName = tx.cashBoxId?.let { boxMap[it]?.name } ?: ""
                val tbName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: ""
                tx.description.contains(kw, ignoreCase = true) ||
                    tx.category.contains(kw, ignoreCase = true) ||
                    tx.type.titleAr.contains(kw, ignoreCase = true) ||
                    pName.contains(kw, ignoreCase = true) ||
                    bName.contains(kw, ignoreCase = true) ||
                    tbName.contains(kw, ignoreCase = true) ||
                    "#${tx.id}".contains(kw)
            }
            (startMillis == null || tx.timestamp >= startMillis) &&
                (endMillis == null || tx.timestamp <= endMillis) &&
                (partyId == null || tx.partyId == partyId) &&
                (cashBoxId == null || tx.cashBoxId == cashBoxId || tx.targetCashBoxId == cashBoxId) &&
                (category.isNullOrBlank() || tx.category.contains(category, ignoreCase = true) || tx.description.contains(category, ignoreCase = true)) &&
                (minAmount == null || tx.amount >= minAmount) &&
                (maxAmount == null || tx.amount <= maxAmount) &&
                (txType == null || tx.type == txType) &&
                (txTypes == null || txTypes.contains(tx.type)) &&
                matchesKw
        }
    }

    internal fun findMatchingParty(queryOrText: String, parties: List<Party>): Party? {
        val clean = queryOrText.trim()
        if (clean.isBlank() || parties.isEmpty()) return null
        val sorted = parties.sortedByDescending { it.name.length }
        sorted.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it }
        sorted.firstOrNull { clean.contains(it.name, ignoreCase = true) || it.name.contains(clean, ignoreCase = true) }?.let { return it }
        return null
    }

    private fun computePartyDebitCredit(tx: TransactionRecord, isCustomer: Boolean): Pair<Double, Double> {
        return if (isCustomer) {
            when (tx.type) {
                TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> tx.amount to 0.0
                TransactionType.CUSTOMER_RECEIPT -> 0.0 to tx.amount
                TransactionType.SETTLEMENT -> if (tx.amount >= 0) tx.amount to 0.0 else 0.0 to -tx.amount
                else -> tx.amount to 0.0
            }
        } else {
            when (tx.type) {
                TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> 0.0 to tx.amount
                TransactionType.SUPPLIER_PAYMENT -> tx.amount to 0.0
                TransactionType.SETTLEMENT -> if (tx.amount >= 0) 0.0 to tx.amount else -tx.amount to 0.0
                else -> 0.0 to tx.amount
            }
        }
    }

    private fun isCashInflow(type: TransactionType): Boolean {
        return type == TransactionType.CUSTOMER_RECEIPT ||
            type == TransactionType.INCOME ||
            type == TransactionType.PRODUCT_SALE
    }

    private fun isCashOutflow(type: TransactionType): Boolean {
        return type == TransactionType.SUPPLIER_PAYMENT ||
            type == TransactionType.EXPENSE ||
            type == TransactionType.PRODUCT_PURCHASE
    }

    fun buildCashBoxAnalyticsPoints(
        boxes: List<CashBox>,
        scopedTx: List<TransactionRecord>
    ): List<ChatReportCashBoxPoint> {
        return boxes
            .sortedByDescending { it.balance }
            .map { box ->
                val boxTx = scopedTx.filter { it.cashBoxId == box.id || it.targetCashBoxId == box.id }
                val bIn = boxTx.sumOf { tx ->
                    when {
                        tx.type == TransactionType.TRANSFER && tx.targetCashBoxId == box.id -> tx.amount
                        tx.type != TransactionType.TRANSFER && isCashInflow(tx.type) -> tx.amount
                        else -> 0.0
                    }
                }
                val bOut = boxTx.sumOf { tx ->
                    when {
                        tx.type == TransactionType.TRANSFER && tx.cashBoxId == box.id -> tx.amount
                        tx.type != TransactionType.TRANSFER && isCashOutflow(tx.type) -> tx.amount
                        else -> 0.0
                    }
                }
                ChatReportCashBoxPoint(
                    name = box.name,
                    balance = box.balance,
                    inflow = bIn,
                    outflow = bOut,
                    isDefault = box.isDefault
                )
            }
    }

    fun buildDebtAnalyticsPoints(
        parties: List<Party>,
        scopedTx: List<TransactionRecord>,
        limit: Int = 12
    ): List<ChatReportDebtPoint> {
        val txByParty = scopedTx.groupBy { it.partyId }
        return parties
            .sortedByDescending { abs(it.balance) }
            .filter { abs(it.balance) > 0.001 || txByParty[it.id]?.isNotEmpty() == true }
            .take(limit)
            .map { party ->
                val isCustomer = party.type == PartyType.CUSTOMER
                var dSum = 0.0
                var cSum = 0.0
                txByParty[party.id].orEmpty().forEach { tx ->
                    val (d, c) = computePartyDebitCredit(tx, isCustomer)
                    dSum += d
                    cSum += c
                }
                val isReceivable = if (isCustomer) party.balance >= 0 else party.balance < 0
                ChatReportDebtPoint(
                    name = party.name,
                    partyRole = if (isCustomer) "عميل" else "مورد",
                    netBalance = abs(party.balance),
                    debitTotal = dSum,
                    creditTotal = cSum,
                    isReceivable = isReceivable
                )
            }
    }

    private fun isLedgerDebit(type: TransactionType): Boolean {
        return type in listOf(
            TransactionType.CUSTOMER_RECEIPT,
            TransactionType.INCOME,
            TransactionType.CUSTOMER_NEW_DEBIT,
            TransactionType.PRODUCT_SALE
        )
    }
}
