package com.example.ai

import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.domain.AnomalySeverity
import com.example.localization.displayTitle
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
    private val fmtThreadLocal = ThreadLocal.withInitial { DecimalFormat("#,##0.##") }
    private val dateTimeFmtThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH) }
    private val shortDateFmtThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyy/MM/dd", Locale.ENGLISH) }
    private val fmt: DecimalFormat get() = fmtThreadLocal.get()!!
    private val dateTimeFmt: SimpleDateFormat get() = dateTimeFmtThreadLocal.get()!!
    private val shortDateFmt: SimpleDateFormat get() = shortDateFmtThreadLocal.get()!!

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
        nowMillis: Long = System.currentTimeMillis(),
        isEnglish: Boolean = false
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

        val dateRange = resolveDateRange(hydratedIntent, rawInput, nowMillis, isEnglish)
        val kind = resolveReportKind(hydratedIntent, rawInput, parties, boxes, warehouses, products)

        val result = when (kind) {
            ChatReportKind.EXECUTIVE_DAILY,
            ChatReportKind.PERIOD_SUMMARY -> buildPeriodOrDailyReport(
                kind = kind,
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                products = products,
                currencySymbol = defaultCurrencySymbol,
                nowMillis = nowMillis,
                isEnglish = isEnglish
            )

            ChatReportKind.PARTY_STATEMENT -> buildPartyStatementReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.PARTIES_TRIAL_BALANCE -> buildPartiesTrialBalanceReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.CASHBOX_STATEMENT -> buildCashBoxReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.EXPENSE_ANALYSIS -> buildExpenseAnalysisReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                categories = categories,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.PROFIT_AND_LOSS -> buildProfitAndLossReport(
                dateRange = dateRange,
                repository = repository,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.SALES_PURCHASES_DETAILED -> InventoryAndTradeReportBuilder.buildDetailedSalesPurchasesReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.INVENTORY_VALUATION -> buildInventoryReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                products = products,
                warehouses = warehouses,
                stocks = stocks,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.INVENTORY_MOVEMENTS -> InventoryAndTradeReportBuilder.buildInventoryMovementsReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.PRODUCT_PARTY_MOVEMENTS -> InventoryAndTradeReportBuilder.buildProductPartyMovementsReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.TRIAL_BALANCE_AUDIT -> buildTrialBalanceAndAuditReport(
                rawInput = rawInput,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.VOUCHERS_REPORT -> buildVouchersReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.CUSTOM_LEDGER -> buildCustomLedgerReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
            )

            ChatReportKind.SMART_ANALYTICS -> InventoryAndTradeReportBuilder.buildSmartAnalyticsReport(
                intent = hydratedIntent,
                rawInput = rawInput,
                dateRange = dateRange,
                repository = repository,
                parties = parties,
                boxes = boxes,
                products = products,
                warehouses = warehouses,
                currencySymbol = defaultCurrencySymbol,
                isEnglish = isEnglish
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
        val resolvedParty = intent.partyName?.takeIf { it.isNotBlank() }?.let { rawP ->
            findMatchingParty(rawP, parties)?.name ?: rawP
        } ?: findMatchingParty(rawInput, parties)?.name
        val resolvedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { rawB ->
            AccountingTaxonomy.findBestEntityMatch(rawB, boxes, allowContainerPrefixStrip = true) { it.name }?.name ?: rawB
        } ?: AccountingTaxonomy.findMatchingNameInText(rawInput, boxes.map { it.name })
        val resolvedWh = intent.warehouseName?.takeIf { it.isNotBlank() }?.let { rawW ->
            AccountingTaxonomy.findBestEntityMatch(rawW, warehouses, allowContainerPrefixStrip = true) { it.name }?.name ?: rawW
        } ?: AccountingTaxonomy.findMatchingNameInText(rawInput, warehouses.map { it.name })
        val resolvedCat = intent.category.takeIf { it.isNotBlank() }?.let { rawC ->
            AccountingTaxonomy.findBestEntityMatch(rawC, categories) { it.name }?.name ?: rawC
        } ?: AccountingTaxonomy.findMatchingNameInText(rawInput, categories.map { it.name })
            ?: ""
        val resolvedProducts = if (intent.productItems.isNotEmpty()) {
            intent.productItems.map { item ->
                val canonical = AccountingTaxonomy.findBestEntityMatch(item.productName, products) { it.name }?.name
                if (canonical != null) item.copy(productName = canonical) else item
            }
        } else {
            val prodMatch = AccountingTaxonomy.findMatchingNameInText(rawInput, products.map { it.name })
            if (prodMatch != null) listOf(ParsedInvoiceItem(prodMatch)) else emptyList()
        }
        val resolvedRefFilter = intent.referenceFilter?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val resolvedHasRefOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(lower)
        val resolvedSortBy = intent.sortBy?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.detectReferenceSortOrder(lower)
        val resolvedInvoiceNumberFilter = intent.invoiceNumberFilter?.takeIf { it.isNotBlank() }
            ?: AccountingTaxonomy.extractInvoiceNumbers(rawInput)
        val resolvedTradeDirectionFilter = intent.tradeDirectionFilter?.takeIf { it.isNotBlank() }
            ?: AccountingTaxonomy.detectTradeDirection(rawInput)
        return intent.copy(
            partyName = resolvedParty,
            cashBoxName = resolvedBox,
            warehouseName = resolvedWh,
            category = resolvedCat,
            productItems = resolvedProducts,
            referenceFilter = resolvedRefFilter,
            hasReferenceOnly = resolvedHasRefOnly,
            sortBy = resolvedSortBy,
            invoiceNumberFilter = resolvedInvoiceNumberFilter,
            tradeDirectionFilter = resolvedTradeDirectionFilter
        )
    }

    private fun resolveDateRange(
        intent: ParsedAccountingIntent,
        rawInput: String,
        nowMillis: Long,
        isEnglish: Boolean
    ): ExtractedDateRange {
        if (intent.reportStartDateMillis != null || intent.reportEndDateMillis != null) {
            val start = intent.reportStartDateMillis ?: 0L
            val end = intent.reportEndDateMillis ?: ArabicDateParser.endOfDayMillis(nowMillis)
            val label = intent.reportDateRangeLabel?.takeIf { it.isNotBlank() }
                ?: if (isEnglish) "From ${ArabicDateParser.formatDateLabel(start)} to ${ArabicDateParser.formatDateLabel(end)}"
                else "من ${ArabicDateParser.formatDateLabel(start)} إلى ${ArabicDateParser.formatDateLabel(end)}"
            return ExtractedDateRange(start, end, label, rawInput)
        }
        val parsed = ArabicDateParser.extractDateRange(rawInput, nowMillis)
        if (parsed.startMillis != null) return parsed

        if (intent.reportType.equals("DAILY", ignoreCase = true)) {
            val start = ArabicDateParser.startOfDayMillis(nowMillis)
            val end = ArabicDateParser.endOfDayMillis(nowMillis)
            val lbl = if (isEnglish) "Today (${ArabicDateParser.formatDateLabel(nowMillis)})" else "اليوم (${ArabicDateParser.formatDateLabel(nowMillis)})"
            return ExtractedDateRange(start, end, lbl, rawInput)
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
                lower.contains("قائمة الدخل") || lower.contains("income statement") || lower.contains("profit")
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
            "SMART_ANALYTICS", "SMART", "ANALYTICS" -> return ChatReportKind.SMART_ANALYTICS
        }

        if (AccountingTaxonomy.isSmartAnalyticsQuery(lower)) {
            return ChatReportKind.SMART_ANALYTICS
        }

        val mentionsInvoicesOrTrade = lower.contains("مبيعات") || lower.contains("مشتريات") ||
            lower.contains("فواتير") || lower.contains("فاتورة") ||
            lower.contains("توريدات") || lower.contains("توريد") ||
            lower.contains("sales") || lower.contains("purchases") || lower.contains("invoice") ||
            !intent.invoiceNumberFilter.isNullOrBlank()
        val isPureInvoiceQuery = AccountingTaxonomy.isExplicitInvoiceQuery(lower) || !intent.invoiceNumberFilter.isNullOrBlank()

        val extractedVoucherNum = intent.voucherNumberFilter ?: LocalAccountingNLP.extractVoucherNumber(rawInput)
        val explicitVoucherWords = lower.contains("سندات") || lower.contains("السندات") ||
            lower.contains("سند قبض") || lower.contains("سند صرف") || lower.contains("سند تحويل") ||
            lower.contains("سند تسوية") || lower.contains("سند قيد") ||
            lower.contains("سند رصيد افتتاحي") || lower.contains("سندات الرصيد الافتتاحي") ||
            lower.contains("إيصالات") || lower.contains("ايصالات") ||
            lower.contains("مقبوضات") || lower.contains("مدفوعات") ||
            lower.contains("دفتر اليومية") || lower.contains("قيود اليومية") ||
            lower.contains("voucher") || lower.contains("vouchers") ||
            lower.contains("receipt voucher") || lower.contains("payment voucher") ||
            lower.contains("receipts") || lower.contains("payments")
        if (!isPureInvoiceQuery && (extractedVoucherNum != null || intent.targetTxTypes.isNotEmpty() || explicitVoucherWords)) {
            return ChatReportKind.VOUCHERS_REPORT
        }

        if (intent.referenceFilter != null || intent.hasReferenceOnly ||
            intent.sortBy?.startsWith("REFERENCE", ignoreCase = true) == true
        ) {
            return if (mentionsInvoicesOrTrade) ChatReportKind.SALES_PURCHASES_DETAILED
            else ChatReportKind.VOUCHERS_REPORT
        }

        val mentionsPartyRoleOrName = !intent.partyName.isNullOrBlank() ||
            findMatchingParty(rawInput, parties) != null ||
            lower.contains("عميل") || lower.contains("عملاء") || lower.contains("زبون") || lower.contains("الزبون") ||
            lower.contains("مورد") || lower.contains("موردين") ||
            lower.contains("customer") || lower.contains("supplier")
        val mentionsProduct = intent.productItems.isNotEmpty() ||
            products.any { lower.contains(it.name.lowercase()) } ||
            lower.contains("الأصناف") || lower.contains("الاصناف") || lower.contains("أصناف") ||
            lower.contains("اصناف") || lower.contains("المنتجات") || lower.contains("منتجات") ||
            lower.contains("صنف") || lower.contains("product") || lower.contains("products")
        val mentionsTradeMovement = lower.contains("حركة") || lower.contains("حركات") ||
            lower.contains("توريد") || lower.contains("مسحوبات") || lower.contains("اشترى") ||
            lower.contains("باع") || lower.contains("مع المورد") || lower.contains("مع العميل") ||
            lower.contains("مع العملاء") || lower.contains("مع الموردين") ||
            lower.contains("movement") || lower.contains("trade")

        val isSpecificSalesOrPurchaseInvoiceQuery = !intent.invoiceNumberFilter.isNullOrBlank() ||
            (mentionsInvoicesOrTrade && !lower.contains("حركة") && !lower.contains("حركات") &&
                !lower.contains("مع العميل") && !lower.contains("مع العملاء") &&
                !lower.contains("مع المورد") && !lower.contains("مع الموردين"))

        if (isSpecificSalesOrPurchaseInvoiceQuery) {
            return ChatReportKind.SALES_PURCHASES_DETAILED
        }

        if (mentionsProduct && mentionsPartyRoleOrName && (mentionsTradeMovement || !lower.contains("جرد"))) {
            return ChatReportKind.PRODUCT_PARTY_MOVEMENTS
        }

        if (lower.contains("حركة المخزون") || lower.contains("حركة المخازن") || lower.contains("حركة المستودع") ||
            lower.contains("حركات المخزون") || lower.contains("حركات المخازن") || lower.contains("تحويلات المخازن") ||
            lower.contains("صرف وإضافة") || lower.contains("حركة الصنف") || lower.contains("حركة صنف") ||
            lower.contains("حركة المنتج") || lower.contains("inventory movement") || lower.contains("stock movement") ||
            lower.contains("item movement") || lower.contains("product movement") || lower.contains("stock card") ||
            (lower.contains("حركة") && products.any { lower.contains(it.name.lowercase()) })
        ) {
            return ChatReportKind.INVENTORY_MOVEMENTS
        }

        if (intent.action == "INVENTORY_QUERY") {
            return ChatReportKind.INVENTORY_VALUATION
        }

        return when {
            lower.contains("ميزان المراجعة") || lower.contains("الميزانية العمومية") || lower.contains("المركز المالي") ||
                lower.contains("تدقيق") || lower.contains("فحص القيود") || lower.contains("trial balance") ||
                lower.contains("audit") || lower.contains("balance sheet") -> ChatReportKind.TRIAL_BALANCE_AUDIT

            lower.contains("الأرباح والخسائر") || lower.contains("أرباح وخسائر") || lower.contains("قائمة الدخل") ||
                lower.contains("صافي الربح") || lower.contains("هامش الربح") ||
                lower.contains("profit and loss") || lower.contains("income statement") || lower.contains("p&l") -> ChatReportKind.PROFIT_AND_LOSS

            lower.contains("المصروفات") || lower.contains("مصروفات") || lower.contains("مصاريف") ||
                lower.contains("الميزانية التقديرية") || lower.contains("تجاوز الميزانية") ||
                lower.contains("expense") || lower.contains("expenses") -> ChatReportKind.EXPENSE_ANALYSIS

            lower.contains("مخزون") || lower.contains("مخازن") || lower.contains("مستودع") ||
                lower.contains("نواقص") || lower.contains("جرد الأصناف") || lower.contains("تقييم البضاعة") ||
                lower.contains("inventory") || lower.contains("warehouse") || lower.contains("stock") ||
                (!intent.warehouseName.isNullOrBlank() && warehouses.any { lower.contains(it.name.lowercase()) }) -> ChatReportKind.INVENTORY_VALUATION

            mentionsInvoicesOrTrade -> ChatReportKind.SALES_PURCHASES_DETAILED

            !intent.partyName.isNullOrBlank() || findMatchingParty(rawInput, parties) != null -> ChatReportKind.PARTY_STATEMENT

            lower.contains("ديون") || lower.contains("ذمم") || lower.contains("أرصدة العملاء") ||
                lower.contains("أرصدة الموردين") || lower.contains("مستحقات") || lower.contains("التزامات") ||
                lower.contains("debtors") || lower.contains("creditors") || lower.contains("receivables") || lower.contains("payables") -> ChatReportKind.PARTIES_TRIAL_BALANCE

            !intent.cashBoxName.isNullOrBlank() || lower.contains("صندوق") || lower.contains("صناديق") ||
                lower.contains("خزينة") || lower.contains("نقدية") || lower.contains("سيولة") ||
                lower.contains("cash box") || lower.contains("cashbox") || lower.contains("liquidity") ||
                boxes.any { lower.contains(it.name.lowercase()) } -> ChatReportKind.CASHBOX_STATEMENT

            intent.minAmount != null || intent.maxAmount != null || intent.category.isNotBlank() || !intent.searchKeyword.isNullOrBlank() -> ChatReportKind.CUSTOM_LEDGER

            lower.contains("اليوم") || lower.contains("يومي") || lower.contains("today") || lower.contains("daily") -> ChatReportKind.EXECUTIVE_DAILY

            else -> ChatReportKind.PERIOD_SUMMARY
        }
    }

    private suspend fun buildPeriodOrDailyReport(
        kind: ChatReportKind,
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        products: List<Product>,
        currencySymbol: String,
        nowMillis: Long,
        isEnglish: Boolean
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
            category = intent.category.takeIf { it.isNotBlank() },
            referenceFilter = intent.referenceFilter,
            hasReferenceOnly = intent.hasReferenceOnly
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
            if (isEnglish) "Today (${ArabicDateParser.formatDateLabel(nowMillis)})" else "اليوم (${ArabicDateParser.formatDateLabel(nowMillis)})"
        } else {
            if (isEnglish) "All Periods" else "كافة الفترات"
        }

        val title = when {
            kind == ChatReportKind.EXECUTIVE_DAILY ->
                if (isEnglish) "Executive Daily Activity Report" else "التقرير التنفيذي لحركة اليوم"
            dateRange.label != null ->
                if (isEnglish) "Comprehensive Financial Report (${dateRange.label})" else "التقرير المالي الشامل (${dateRange.label})"
            else ->
                if (isEnglish) "General Comprehensive Financial Report" else "التقرير المالي العام الشامل"
        }

        val kpis = if (isEnglish) {
            listOf(
                ChatReportKpi("Total Receipts & Inflow", "${fmt.format(totalInflow)} $currencySymbol", "From ${filtered.count { isCashInflow(it.type) }} entries", ReportMetricTone.INCOME),
                ChatReportKpi("Total Payments & Expenses", "${fmt.format(totalOutflow)} $currencySymbol", "From ${filtered.count { isCashOutflow(it.type) }} entries", ReportMetricTone.EXPENSE),
                ChatReportKpi("Net Cash Flow", "${if (netCashflow >= 0) "+" else ""}${fmt.format(netCashflow)} $currencySymbol", "Inflow minus Outflow", if (netCashflow >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
                ChatReportKpi("Net Financial Position", "${fmt.format(netWorth)} $currencySymbol", "Cash ${fmt.format(totalCashBoxes)} + Stock ${fmt.format(stockCostValue)}", ReportMetricTone.PRIMARY)
            )
        } else {
            listOf(
                ChatReportKpi("إجمالي المقبوضات والوارد", "${fmt.format(totalInflow)} $currencySymbol", "من ${filtered.count { isCashInflow(it.type) }} حركة", ReportMetricTone.INCOME),
                ChatReportKpi("إجمالي المدفوعات والمصاريف", "${fmt.format(totalOutflow)} $currencySymbol", "من ${filtered.count { isCashOutflow(it.type) }} حركة", ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي التدفق النقدي", "${if (netCashflow >= 0) "+" else ""}${fmt.format(netCashflow)} $currencySymbol", "الفرق بين الوارد والمنصرف", if (netCashflow >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي المركز المالي والأصول", "${fmt.format(netWorth)} $currencySymbol", "نقدية ${fmt.format(totalCashBoxes)} + مخزون ${fmt.format(stockCostValue)}", ReportMetricTone.PRIMARY)
            )
        }

        val salesVal = periodInvoices.filter { it.type == InvoiceType.SALE }.sumOf { it.totalAmount }
        val purchasesVal = periodInvoices.filter { it.type == InvoiceType.PURCHASE }.sumOf { it.totalAmount }
        val expensesVal = filtered.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }

        val highlights = mutableListOf<String>()
        if (periodInvoices.isNotEmpty()) {
            val salesCount = periodInvoices.count { it.type == InvoiceType.SALE }
            val profitVal = periodInvoices.filter { it.type == InvoiceType.SALE }.sumOf { it.estimatedProfit }
            if (salesCount > 0 || purchasesVal > 0) {
                highlights.add(
                    if (isEnglish) "Period Invoices: Sales ${fmt.format(salesVal)} $currencySymbol (Profit ${fmt.format(profitVal)}) | Purchases ${fmt.format(purchasesVal)} $currencySymbol"
                    else "الفواتير خلال الفترة: مبيعات ${fmt.format(salesVal)} $currencySymbol (ربح ${fmt.format(profitVal)}) | مشتريات ${fmt.format(purchasesVal)} $currencySymbol"
                )
            }
        }
        if (products.isNotEmpty() || periodMovements.isNotEmpty()) {
            highlights.add(
                if (isEnglish) "Current Stock (${products.size} items): Cost ${fmt.format(stockCostValue)} $currencySymbol • Period Moves: ${periodMovements.size} • Low Stock: $lowStockCount"
                else "المخزون الحالي (${products.size} صنف): قيمة التكلفة ${fmt.format(stockCostValue)} $currencySymbol • حركات مخزنية بالفترة: ${periodMovements.size} • نواقص: $lowStockCount"
            )
        }
        if (newCreditSales > 0 || newSupplierCredit > 0) {
            highlights.add(
                if (isEnglish) "Credit Entries: Customer Debt +${fmt.format(newCreditSales)} $currencySymbol | Supplier Payables +${fmt.format(newSupplierCredit)} $currencySymbol"
                else "ذمم آجلة مسجلة: مبيعات/ديون عملاء +${fmt.format(newCreditSales)} $currencySymbol | التزامات موردين +${fmt.format(newSupplierCredit)} $currencySymbol"
            )
        }
        highlights.add(
            if (isEnglish) "Available Cash Balance: ${fmt.format(totalCashBoxes)} $currencySymbol • Receivables: ${fmt.format(receivables)} • Payables: ${fmt.format(payables)}"
            else "الرصيد النقدي المتاح حالياً بالصناديق: ${fmt.format(totalCashBoxes)} $currencySymbol • لنا: ${fmt.format(receivables)} • علينا: ${fmt.format(payables)}"
        )

        val visualSeries = if (isEnglish) {
            listOf(
                ChatReportVisualSeriesPoint("Cash Boxes", totalCashBoxes, payables),
                ChatReportVisualSeriesPoint("Sales", salesVal, purchasesVal),
                ChatReportVisualSeriesPoint("Inventory", stockCostValue, 0.0),
                ChatReportVisualSeriesPoint("Expenses", expensesVal, 0.0)
            )
        } else {
            listOf(
                ChatReportVisualSeriesPoint("الصناديق", totalCashBoxes, payables),
                ChatReportVisualSeriesPoint("المبيعات", salesVal, purchasesVal),
                ChatReportVisualSeriesPoint("المخزون", stockCostValue, 0.0),
                ChatReportVisualSeriesPoint("المصاريف", expensesVal, 0.0)
            )
        }.filter { it.primaryValue > 0.0 || it.secondaryValue > 0.0 }

        val breakdown = buildTypeBreakdown(filtered, currencySymbol, isEnglish)
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }
        val effectiveSort = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(rawInput.lowercase())
        val tableData = buildLedgerTable(
            txList = filtered,
            partyMap = partyMap,
            boxMap = boxMap,
            currencySymbol = currencySymbol,
            newestFirst = !effectiveSort.equals("OLDEST", true),
            highestFirst = effectiveSort.equals("HIGHEST", true),
            sortBy = effectiveSort,
            isEnglish = isEnglish
        )
        val cashBoxChartPoints = buildCashBoxAnalyticsPoints(boxes, filtered)
        val debtChartPoints = buildDebtAnalyticsPoints(parties, filtered, isEnglish = isEnglish)

        val payload = ChatReportPayload(
            kind = kind,
            title = title,
            subtitle = if (isEnglish) {
                "${filtered.size} transactions • ${periodInvoices.size} invoices • ${periodMovements.size} stock moves"
            } else {
                "${filtered.size} عملية مالية • ${periodInvoices.size} فاتورة • ${periodMovements.size} حركة مخزنية"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = kpis,
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Breakdown by Transaction Type" else "توزيع الحركات حسب النوع",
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
            visualSeriesTitle = if (isEnglish) "Executive Overview (Cash, Sales, Inventory)" else "ملخص الأداء الشامل (النقدية، المبيعات، المخزون)",
            visualPrimaryLabel = if (isEnglish) "Assets / Revenue" else "الأصول / الإيرادات",
            visualSecondaryLabel = if (isEnglish) "Purchases / Liabilities" else "المشتريات / الالتزامات",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries,
            referenceFilter = intent.referenceFilter,
            hasReferenceOnly = intent.hasReferenceOnly,
            sortBy = effectiveSort
        )

        val reply = buildString {
            append("📊 **$title**\n")
            if (isEnglish) {
                append("🗓️ Period: $dateLabel | Entries: ${filtered.size}\n")
                append("🟢 Inflow & Receipts: **+${fmt.format(totalInflow)} $currencySymbol**\n")
                append("🔴 Outflow & Expenses: **-${fmt.format(totalOutflow)} $currencySymbol**\n")
                append("⚖️ Period Net Cash Flow: **${fmt.format(netCashflow)} $currencySymbol**\n")
                append("💼 Net Financial Position (incl. Stock): **${fmt.format(netWorth)} $currencySymbol**")
                if (highlights.isNotEmpty()) {
                    append("\n\n📌 **Key Indicators:**\n")
                    highlights.forEach { append("• $it\n") }
                }
                append("\n📑 Detailed ledger table with Paper Ref # and instant PDF / Excel export is ready below.")
            } else {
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
            }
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
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val candidateName = intent.partyName?.trim()?.takeIf { it.isNotBlank() }
        val matchedParty = candidateName?.let { findMatchingParty(it, parties) }
            ?: findMatchingParty(rawInput, parties)

        if (matchedParty == null) {
            val sep = if (isEnglish) ", " else "، "
            val suggestions = parties.take(6).joinToString(sep) { it.name }
            val msg = if (parties.isEmpty()) {
                if (isEnglish) "⚠️ No customers or suppliers are registered in the system yet."
                else "⚠️ لا توجد أطراف (عملاء أو موردين) مسجلة في النظام بعد."
            } else {
                if (isEnglish) "⚠️ Could not match the requested customer or supplier.\nAvailable parties: $suggestions"
                else "⚠️ لم أتمكن من مطابقة اسم العميل أو المورد المطلوب بدقة.\nالأطراف المتاحة: $suggestions"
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
        val role = matchedParty.type.displayTitle(isEnglish)

        var openingBalance = 0.0
        val rawScoped = mutableListOf<TransactionRecord>()
        for (tx in allPartyTx) {
            val (d, c) = computePartyDebitCredit(tx, isCustomer)
            val delta = if (isCustomer) (d - c) else (c - d)
            if (dateRange.startMillis != null && tx.timestamp < dateRange.startMillis) {
                openingBalance += delta
            } else if (dateRange.endMillis == null || tx.timestamp <= dateRange.endMillis) {
                rawScoped.add(tx)
            }
        }

        val refFilter = intent.referenceFilter?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val refOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(rawInput.lowercase())
        val sortBy = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(rawInput.lowercase())

        val boxMap = boxes.associateBy { it.id }
        var totalDebit = 0.0
        var totalCredit = 0.0
        var runningBalance = openingBalance
        val openingRows = mutableListOf<ChatReportTableRow>()

        if (dateRange.startMillis != null && abs(openingBalance) > 0.001) {
            val side = if (isEnglish) {
                if (isCustomer) (if (openingBalance >= 0) "Debit (Owes Us)" else "Credit")
                else (if (openingBalance >= 0) "Credit (We Owe)" else "Debit")
            } else {
                if (isCustomer) (if (openingBalance >= 0) "عليه" else "له")
                else (if (openingBalance >= 0) "له" else "عليه")
            }
            openingRows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "0",
                        shortDateFmt.format(Date(dateRange.startMillis)),
                        "-",
                        if (isEnglish) "Opening Balance" else "رصيد افتتاحي للفترة",
                        "-",
                        if (isEnglish) "Carried forward before period start" else "رصيد مرحّل قبل بداية الفترة",
                        "-",
                        "-",
                        "${fmt.format(abs(openingBalance))} $currencySymbol",
                        side
                    ),
                    tone = ReportMetricTone.INFO
                )
            )
        }

        // Always compute chronological running balance on ALL scoped tx first, then filter/sort display rows
        val computedTxEntries = mutableListOf<Pair<TransactionRecord, ChatReportTableRow>>()
        rawScoped.forEachIndexed { idx, tx ->
            val (debit, credit) = computePartyDebitCredit(tx, isCustomer)
            totalDebit += debit
            totalCredit += credit
            runningBalance += if (isCustomer) (debit - credit) else (credit - debit)

            val side = if (isEnglish) {
                if (isCustomer) (if (runningBalance >= 0) "Debit" else "Credit")
                else (if (runningBalance >= 0) "Credit" else "Debit")
            } else {
                if (isCustomer) (if (runningBalance >= 0) "عليه" else "له")
                else (if (runningBalance >= 0) "له" else "عليه")
            }
            val boxName = tx.cashBoxId?.let { boxMap[it]?.name } ?: "-"
            val txCurr = tx.currency.ifBlank { currencySymbol }

            val row = ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.referenceNumber.ifBlank { "-" },
                    tx.type.displayTitle(isEnglish),
                    boxName,
                    tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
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
            computedTxEntries.add(tx to row)
        }

        val displayedEntries = computedTxEntries.filter { (tx, _) ->
            (!refOnly || tx.referenceNumber.isNotBlank()) &&
                ReferenceNumberUtils.matchesReferenceFilter(tx.referenceNumber, refFilter)
        }
        val scopedTx = displayedEntries.map { it.first }

        val sortedTxRows = when (sortBy?.uppercase()) {
            "REFERENCE_ASC" -> displayedEntries.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.first.referenceNumber, b.first.referenceNumber, ascending = true)
                if (cmp != 0) cmp else a.first.timestamp.compareTo(b.first.timestamp)
            }.map { it.second }
            "REFERENCE_DESC" -> displayedEntries.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.first.referenceNumber, b.first.referenceNumber, ascending = false)
                if (cmp != 0) cmp else a.first.timestamp.compareTo(b.first.timestamp)
            }.map { it.second }
            "HIGHEST" -> displayedEntries.sortedByDescending { it.first.amount }.map { it.second }
            "NEWEST" -> displayedEntries.asReversed().map { it.second }
            else -> displayedEntries.map { it.second }
        }
        val rows = openingRows + sortedTxRows

        val effectiveClosing = if (dateRange.endMillis == null) matchedParty.balance else runningBalance
        val balanceSide = if (isEnglish) {
            if (isCustomer) (if (effectiveClosing >= 0) "Debit (Owes Us)" else "Credit (Overpaid)")
            else (if (effectiveClosing >= 0) "Credit (We Owe)" else "Debit (Advance Paid)")
        } else {
            if (isCustomer) (if (effectiveClosing >= 0) "عليه (لنا عنده)" else "له (علينا له)")
            else (if (effectiveClosing >= 0) "له (علينا له)" else "عليه (لنا عنده)")
        }

        val lastTx = allPartyTx.lastOrNull()
        val refTaggedCount = scopedTx.count { it.referenceNumber.isNotBlank() }
        val highlights = mutableListOf<String>()
        if (matchedParty.phone.isNotBlank()) {
            highlights.add(if (isEnglish) "Phone: ${matchedParty.phone}" else "رقم التواصل: ${matchedParty.phone}")
        }
        if (lastTx != null) {
            highlights.add(
                if (isEnglish) "Latest Entry: ${shortDateFmt.format(Date(lastTx.timestamp))} (${lastTx.type.displayTitle(true)}, ${fmt.format(lastTx.amount)} $currencySymbol)"
                else "آخر حركة مسجلة: ${shortDateFmt.format(Date(lastTx.timestamp))} (${lastTx.type.titleAr} بقيمة ${fmt.format(lastTx.amount)} $currencySymbol)"
            )
        }
        if (refTaggedCount > 0) {
            highlights.add(
                if (isEnglish) "Paper-referenced entries: $refTaggedCount of ${scopedTx.size}"
                else "الحركات الموثقة برقم مرجع ورقي: $refTaggedCount من أصل ${scopedTx.size}"
            )
        }
        if (dateRange.startMillis != null && abs(openingBalance) > 0.001) {
            highlights.add(
                if (isEnglish) "Opening Balance before period: ${fmt.format(abs(openingBalance))} $currencySymbol"
                else "الرصيد المرحّل قبل بداية الفترة: ${fmt.format(abs(openingBalance))} $currencySymbol"
            )
        }

        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Date", "Ref #", "Type", "Cash Box", "Description", "Debit (+)", "Credit (-)", "Running Balance", "Status")
        } else {
            listOf("#", "التاريخ", "المرجع", "نوع الحركة", "الصندوق", "البيان", "مدين (عليه)", "دائن (له)", "الرصيد المتراكم", "الحالة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${scopedTx.size} entries",
                "$refTaggedCount ref",
                "-",
                "-",
                "Closing Net Balance",
                "${fmt.format(totalDebit)} $currencySymbol",
                "${fmt.format(totalCredit)} $currencySymbol",
                "${fmt.format(abs(effectiveClosing))} $currencySymbol",
                balanceSide
            )
        } else {
            listOf(
                "الإجمالي",
                "${scopedTx.size} حركة",
                "$refTaggedCount مرجع",
                "-",
                "-",
                "الصافي النهائي",
                "${fmt.format(totalDebit)} $currencySymbol",
                "${fmt.format(totalCredit)} $currencySymbol",
                "${fmt.format(abs(effectiveClosing))} $currencySymbol",
                balanceSide
            )
        }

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
            title = if (isEnglish) "$role Statement: ${matchedParty.name}" else "كشف حساب $role: ${matchedParty.name}",
            subtitle = if (isEnglish) {
                "Current Balance: ${fmt.format(abs(effectiveClosing))} $currencySymbol ($balanceSide)"
            } else {
                "الرصيد الحالي: ${fmt.format(abs(effectiveClosing))} $currencySymbol ($balanceSide)"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Debit (+)", "${fmt.format(totalDebit)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("Total Credit (-)", "${fmt.format(totalCredit)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Balance", "${fmt.format(abs(effectiveClosing))} $currencySymbol", balanceSide, ReportMetricTone.PRIMARY),
                    ChatReportKpi("Transactions", "${scopedTx.size}", "of ${allPartyTx.size} total", ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي مدين (عليه)", "${fmt.format(totalDebit)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("إجمالي دائن (له)", "${fmt.format(totalCredit)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("الرصيد الصافي", "${fmt.format(abs(effectiveClosing))} $currencySymbol", balanceSide, ReportMetricTone.PRIMARY),
                    ChatReportKpi("عدد الحركات", "${scopedTx.size}", "من أصل ${allPartyTx.size} إجمالاً", ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Statement Breakdown" else "توزيع معاملات الحساب",
            breakdown = buildTypeBreakdown(scopedTx, currencySymbol, isEnglish),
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
            totalPayables = if (!isCustomer && effectiveClosing > 0) effectiveClosing else if (isCustomer && effectiveClosing < 0) abs(effectiveClosing) else 0.0,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly,
            sortBy = sortBy
        )

        val reply = buildString {
            if (isEnglish) {
                append("👤 **$role Statement: ${matchedParty.name}**\n")
                append("🗓️ Period: $dateLabel | Entries: ${scopedTx.size}\n")
                append("🟢 Total Debit: **${fmt.format(totalDebit)} $currencySymbol**\n")
                append("🔴 Total Credit: **${fmt.format(totalCredit)} $currencySymbol**\n")
                append("⚖️ Net Balance: **${fmt.format(abs(effectiveClosing))} $currencySymbol** ($balanceSide)")
                if (matchedParty.phone.isNotBlank()) append("\n📞 Phone: ${matchedParty.phone}")
                append("\n\n📑 Detailed running statement with Paper Ref # and PDF / Excel export is ready below.")
            } else {
                append("👤 **كشف حساب $role: ${matchedParty.name}**\n")
                append("🗓️ الفترة: $dateLabel | عدد الحركات: ${scopedTx.size}\n")
                append("🟢 إجمالي مدين (عليه): **${fmt.format(totalDebit)} $currencySymbol**\n")
                append("🔴 إجمالي دائن (له): **${fmt.format(totalCredit)} $currencySymbol**\n")
                append("⚖️ الرصيد الصافي: **${fmt.format(abs(effectiveClosing))} $currencySymbol** ($balanceSide)")
                if (matchedParty.phone.isNotBlank()) append("\n📞 الهاتف: ${matchedParty.phone}")
                append("\n\n📑 الجدول التفصيلي المتراكم وأزرار التصدير PDF / Excel جاهزة أدناه.")
            }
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
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val lower = rawInput.lowercase()
        val filterType = intent.filterPartyTypeOnly ?: when {
            lower.contains("عملاء") || lower.contains("عميل") || lower.contains("ما لي") || lower.contains("المدينين") || lower.contains("customer") || lower.contains("debtor") -> PartyType.CUSTOMER
            lower.contains("موردين") || lower.contains("مورد") || lower.contains("ما علي") || lower.contains("التزامات") || lower.contains("supplier") || lower.contains("creditor") -> PartyType.SUPPLIER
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
            val side = if (isEnglish) {
                when {
                    party.balance > 0 -> if (isCustomer) "Owes Us" else "We Owe"
                    party.balance < 0 -> if (isCustomer) "Credit" else "Advance"
                    else -> "Settled"
                }
            } else {
                when {
                    party.balance > 0 -> if (isCustomer) "عليه (لنا)" else "له (علينا)"
                    party.balance < 0 -> if (isCustomer) "له (دائن)" else "عليه (لنا)"
                    else -> "خالص"
                }
            }

            if (abs(party.balance) > 0.001 && breakdownList.size < 6) {
                breakdownList.add(
                    ChatReportBreakdownItem(
                        label = "${party.name} (${party.type.displayTitle(isEnglish)})",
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
                        party.type.displayTitle(isEnglish),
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
            PartyType.CUSTOMER -> if (isEnglish) "Customer Receivables & Debts Report" else "تقرير أرصدة وديون العملاء"
            PartyType.SUPPLIER -> if (isEnglish) "Supplier Payables & Obligations Report" else "تقرير التزامات ومستحقات الموردين"
            null -> if (isEnglish) "Parties Trial Balance (Customers & Suppliers)" else "ميزان أرصدة العملاء والموردين الشامل"
        }

        val topDebtor = targetParties.firstOrNull { it.type == PartyType.CUSTOMER && it.balance > 0 }
        val topCreditor = targetParties.firstOrNull { it.type == PartyType.SUPPLIER && it.balance > 0 }
        val highlights = mutableListOf<String>()
        if (topDebtor != null) {
            highlights.add(
                if (isEnglish) "Top customer receivable: ${topDebtor.name} (${fmt.format(topDebtor.balance)} $currencySymbol)"
                else "أعلى مديونية عميل: ${topDebtor.name} بمبلغ ${fmt.format(topDebtor.balance)} $currencySymbol"
            )
        }
        if (topCreditor != null) {
            highlights.add(
                if (isEnglish) "Top supplier payable: ${topCreditor.name} (${fmt.format(topCreditor.balance)} $currencySymbol)"
                else "أعلى التزام مورد: ${topCreditor.name} بمبلغ ${fmt.format(topCreditor.balance)} $currencySymbol"
            )
        }
        highlights.add(
            if (isEnglish) "Parties with open balance: ${targetParties.count { abs(it.balance) > 0.01 }} of ${targetParties.size}"
            else "الأطراف النشطة ذات الرصيد المفتوح: ${targetParties.count { abs(it.balance) > 0.01 }} من أصل ${targetParties.size}"
        )

        val columns = if (isEnglish) {
            listOf("#", "Party", "Role", "Phone", "Tx Count", "Debit", "Credit", "Net Balance", "Share", "Last Tx", "Status")
        } else {
            listOf("#", "الطرف", "الفئة", "الهاتف", "الحركات", "مدين", "دائن", "الرصيد الصافي", "النسبة", "آخر حركة", "الحالة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${targetParties.size} parties",
                "-",
                "-",
                "${scopedTx.count { it.partyId != null }}",
                "${fmt.format(grandDebit)} $currencySymbol",
                "${fmt.format(grandCredit)} $currencySymbol",
                "${fmt.format(abs(netMarket))} $currencySymbol",
                "100%",
                "-",
                if (netMarket >= 0) "Net Receivable" else "Net Payable"
            )
        } else {
            listOf(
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
        }

        val debtChartPoints = buildDebtAnalyticsPoints(targetParties, scopedTx, isEnglish = isEnglish)

        val payload = ChatReportPayload(
            kind = ChatReportKind.PARTIES_TRIAL_BALANCE,
            title = title,
            subtitle = if (isEnglish) "${targetParties.size} registered parties" else "${targetParties.size} جهة مسجلة",
            dateRangeLabel = dateRange.label ?: if (isEnglish) "Current Balances" else "الأرصدة الحالية",
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Customer Receivables", "${fmt.format(totalReceivables)} $currencySymbol", "${targetParties.count { it.type == PartyType.CUSTOMER && it.balance > 0 }} customers", ReportMetricTone.INCOME),
                    ChatReportKpi("Supplier Payables", "${fmt.format(totalPayables)} $currencySymbol", "${targetParties.count { it.type == PartyType.SUPPLIER && it.balance > 0 }} suppliers", ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Market Position", "${fmt.format(abs(netMarket))} $currencySymbol", if (netMarket >= 0) "Net Receivable" else "Net Payable", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Total Parties", "${targetParties.size}", "Active accounts", ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("لنا عند العملاء", "${fmt.format(totalReceivables)} $currencySymbol", "${targetParties.count { it.type == PartyType.CUSTOMER && it.balance > 0 }} عملاء", ReportMetricTone.INCOME),
                    ChatReportKpi("علينا للموردين", "${fmt.format(totalPayables)} $currencySymbol", "${targetParties.count { it.type == PartyType.SUPPLIER && it.balance > 0 }} موردين", ReportMetricTone.EXPENSE),
                    ChatReportKpi("صافي مركز الديون", "${fmt.format(abs(netMarket))} $currencySymbol", if (netMarket >= 0) "فائض لصالحنا" else "التزام علينا", ReportMetricTone.PRIMARY),
                    ChatReportKpi("إجمالي الجهات", "${targetParties.size}", "نشطة بالنظام", ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Largest Balances & Concentration" else "أكبر الأرصدة والتمركز",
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
            if (isEnglish) {
                append("🟢 Customer Receivables (Owed to Us): **${fmt.format(totalReceivables)} $currencySymbol**\n")
                append("🔴 Supplier Payables (We Owe): **${fmt.format(totalPayables)} $currencySymbol**\n")
                append("⚖️ Net Position: **${fmt.format(abs(netMarket))} $currencySymbol** (${if (netMarket >= 0) "Surplus Receivable" else "Net Payable"})\n")
                if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
                append("\n📑 Review the detailed trial balance and export PDF / Excel below.")
            } else {
                append("🟢 إجمالي ديون العملاء (ما لك): **${fmt.format(totalReceivables)} $currencySymbol**\n")
                append("🔴 إجمالي التزامات الموردين (ما عليك): **${fmt.format(totalPayables)} $currencySymbol**\n")
                append("⚖️ صافي مركز السوق: **${fmt.format(abs(netMarket))} $currencySymbol** (${if (netMarket >= 0) "فائض لصالحك" else "صافي التزام عليك"})\n")
                if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
                append("\n📑 استعرض الجدول التفصيلي وصدّر ميزان الأطراف PDF / Excel من البطاقة أدناه.")
            }
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildCashBoxReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.equals(query, ignoreCase = true) }
                ?: boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }

        val allTx = repository.getAllTransactionsList()
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }
        val effectiveSort = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(rawInput.lowercase())

        if (matchedBox != null) {
            val rawBoxTx = repository.getTransactionsForCashBox(matchedBox.id)
            val scoped = filterTransactions(
                allTx = rawBoxTx,
                startMillis = dateRange.startMillis,
                endMillis = dateRange.endMillis,
                referenceFilter = intent.referenceFilter,
                hasReferenceOnly = intent.hasReferenceOnly
            )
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
            val tableData = buildLedgerTable(
                txList = scoped,
                partyMap = partyMap,
                boxMap = boxMap,
                currencySymbol = currencySymbol,
                newestFirst = !effectiveSort.equals("OLDEST", true),
                highestFirst = effectiveSort.equals("HIGHEST", true),
                sortBy = effectiveSort,
                isEnglish = isEnglish
            )
            val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
            val scopedAllForComparison = filterTransactions(allTx, dateRange.startMillis, dateRange.endMillis)
            val allBoxesComparison = buildCashBoxAnalyticsPoints(boxes, scopedAllForComparison)
            val selectedFirst = allBoxesComparison.sortedByDescending { it.name == matchedBox.name }
            val payload = ChatReportPayload(
                kind = ChatReportKind.CASHBOX_STATEMENT,
                title = if (isEnglish) "Cash Box Statement: ${matchedBox.name}" else "كشف حركة ونقدية: ${matchedBox.name}",
                subtitle = if (isEnglish) "Available Balance: ${fmt.format(matchedBox.balance)} $currencySymbol" else "الرصيد المتاح: ${fmt.format(matchedBox.balance)} $currencySymbol",
                dateRangeLabel = dateLabel,
                currencySymbol = currencySymbol,
                kpis = if (isEnglish) {
                    listOf(
                        ChatReportKpi("Available Balance", "${fmt.format(matchedBox.balance)} $currencySymbol", if (matchedBox.isDefault) "Default" else "Account / Safe", ReportMetricTone.PRIMARY),
                        ChatReportKpi("Total Inflow (+)", "${fmt.format(totalIn)} $currencySymbol", "Includes incoming transfers", ReportMetricTone.INCOME),
                        ChatReportKpi("Total Outflow (-)", "${fmt.format(totalOut)} $currencySymbol", "Includes outgoing transfers", ReportMetricTone.EXPENSE),
                        ChatReportKpi("Transactions", "${scoped.size}", null, ReportMetricTone.INFO)
                    )
                } else {
                    listOf(
                        ChatReportKpi("الرصيد المتاح حالياً", "${fmt.format(matchedBox.balance)} $currencySymbol", if (matchedBox.isDefault) "افتراضي" else "حساب/خزينة", ReportMetricTone.PRIMARY),
                        ChatReportKpi("إجمالي الوارد (+)", "${fmt.format(totalIn)} $currencySymbol", "يشمل التحويلات الواردة", ReportMetricTone.INCOME),
                        ChatReportKpi("إجمالي الصادر (-)", "${fmt.format(totalOut)} $currencySymbol", "يشمل التحويلات الصادرة", ReportMetricTone.EXPENSE),
                        ChatReportKpi("عدد الحركات", "${scoped.size}", null, ReportMetricTone.INFO)
                    )
                },
                breakdownTitle = if (isEnglish) "Cash Box Activity Breakdown" else "تحليل حركات الصندوق",
                breakdown = buildTypeBreakdown(scoped, currencySymbol, isEnglish),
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
                cashBoxAnalytics = selectedFirst,
                referenceFilter = intent.referenceFilter,
                hasReferenceOnly = intent.hasReferenceOnly,
                sortBy = effectiveSort
            )

            val reply = if (isEnglish) {
                """
                    💵 **Cash Box Statement (${matchedBox.name}):**
                    💰 Current Balance: **${fmt.format(matchedBox.balance)} $currencySymbol**
                    🟢 Total Inflow (+): **${fmt.format(totalIn)} $currencySymbol**
                    🔴 Total Outflow (-): **${fmt.format(totalOut)} $currencySymbol**
                    📝 Period Transactions ($dateLabel): **${scoped.size}**
                """.trimIndent()
            } else {
                """
                    💵 **كشف نقدية وحركة (${matchedBox.name}):**
                    💰 الرصيد المتاح حالياً: **${fmt.format(matchedBox.balance)} $currencySymbol**
                    🟢 إجمالي الوارد (+): **${fmt.format(totalIn)} $currencySymbol**
                    🔴 إجمالي الصادر (-): **${fmt.format(totalOut)} $currencySymbol**
                    📝 الحركات بالفترة ($dateLabel): **${scoped.size} عملية**
                """.trimIndent()
            }

            return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
        }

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
            val roleStr = if (isEnglish) (if (box.isDefault) "Primary" else "Sub / Bank") else (if (box.isDefault) "رئيسي" else "فرعي/بنكي")
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    box.name,
                    roleStr,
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
            val sep = if (isEnglish) ", " else "، "
            val negList = negativeBoxes.joinToString(sep) { "${it.name} (${fmt.format(it.balance)})" }
            highlights.add(
                if (isEnglish) "⚠️ Warning: Negative cash deficit detected in: $negList"
                else "⚠️ تنبيه: يوجد عجز نقدي (رصيد سالب) في: $negList"
            )
        }

        val columns = if (isEnglish) {
            listOf("#", "Cash Box / Bank", "Type", "Entries", "Total Inflow", "Total Outflow", "Balance", "Liquidity %")
        } else {
            listOf("#", "الصندوق / البنك", "الصفة", "الحركات", "إجمالي الوارد", "إجمالي الصادر", "الرصيد الحالي", "نسبة السيولة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${boxes.size} boxes",
                "-",
                "${scoped.size}",
                "${fmt.format(grandIn)} $currencySymbol",
                "${fmt.format(grandOut)} $currencySymbol",
                "${fmt.format(totalCash)} $currencySymbol",
                "100%"
            )
        } else {
            listOf(
                "الإجمالي",
                "${boxes.size} صندوق",
                "-",
                "${scoped.size}",
                "${fmt.format(grandIn)} $currencySymbol",
                "${fmt.format(grandOut)} $currencySymbol",
                "${fmt.format(totalCash)} $currencySymbol",
                "100%"
            )
        }

        val cashBoxChartPoints = buildCashBoxAnalyticsPoints(boxes, scoped)

        val payload = ChatReportPayload(
            kind = ChatReportKind.CASHBOX_STATEMENT,
            title = if (isEnglish) "Consolidated Cash Boxes & Liquidity Report" else "تقرير الصناديق والسيولة النقدية المجمّع",
            subtitle = if (isEnglish) "${boxes.size} cash boxes & bank accounts" else "${boxes.size} صناديق وحسابات بنكية",
            dateRangeLabel = dateRange.label ?: if (isEnglish) "Current Balances" else "الأرصدة الحالية",
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Available Cash", "${fmt.format(totalCash)} $currencySymbol", "Across ${boxes.size} boxes", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Period Inflow", "${fmt.format(grandIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("Period Outflow", "${fmt.format(grandOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("Highest Balance Box", boxes.maxByOrNull { it.balance }?.name ?: "-", null, ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي السيولة المتاحة", "${fmt.format(totalCash)} $currencySymbol", "في ${boxes.size} صناديق", ReportMetricTone.PRIMARY),
                    ChatReportKpi("الوارد خلال الفترة", "${fmt.format(grandIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("الصادر خلال الفترة", "${fmt.format(grandOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("أعلى صندوق رصيداً", boxes.maxByOrNull { it.balance }?.name ?: "-", null, ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Liquidity Share by Cash Box" else "توزيع السيولة حسب الصناديق",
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
            append(if (isEnglish) "🏦 **Cash Boxes & Liquidity Report:**\n" else "🏦 **تقرير الصناديق والسيولة النقدية:**\n")
            append(
                if (isEnglish) "💰 Total Available Liquidity: **${fmt.format(totalCash)} $currencySymbol**\n"
                else "💰 إجمالي السيولة الفعلية المتاحة: **${fmt.format(totalCash)} $currencySymbol**\n"
            )
            boxes.forEach { box ->
                append("• ${box.name}: **${fmt.format(box.balance)} $currencySymbol**\n")
            }
            if (highlights.isNotEmpty()) append("\n${highlights.joinToString("\n")}")
        }.trim()

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildExpenseAnalysisReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        categories: List<ExpenseCategory>,
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val refFilter = intent.referenceFilter?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val refOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(rawInput.lowercase())
        val sortBy = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(rawInput.lowercase())

        val scopedExpenses = filterTransactions(
            allTx = allTx,
            startMillis = dateRange.startMillis,
            endMillis = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            category = intent.category.takeIf { it.isNotBlank() },
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly
        ).filter { it.type == TransactionType.EXPENSE }

        val totalExpenses = scopedExpenses.sumOf { it.amount }
        val categoryMap = categories.associateBy { it.name.lowercase() }
        val uncategorized = if (isEnglish) "Uncategorized" else "غير مصنف"
        val grouped = scopedExpenses.groupBy { it.category.ifBlank { uncategorized } }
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
                overBudgetAlerts.add(
                    if (isEnglish) "⚠️ [$catName] exceeded budget (${fmt.format(sum)} of ${fmt.format(budget)} $currencySymbol)"
                    else "⚠️ بند [$catName] تجاوز الميزانية (${fmt.format(sum)} من أصل ${fmt.format(budget)} $currencySymbol)"
                )
            } else if (warn) {
                overBudgetAlerts.add(
                    if (isEnglish) "🔔 [$catName] consumed ${String.format(Locale.ENGLISH, "%.0f", budgetUsage)}% of budget"
                    else "🔔 بند [$catName] استهلك ${String.format(Locale.ENGLISH, "%.0f", budgetUsage)}% من الميزانية"
                )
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

        val sortedExpenses = when (sortBy?.uppercase()) {
            "REFERENCE_ASC" -> scopedExpenses.sortedWith { a, b ->
                val c = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = true)
                if (c != 0) c else b.timestamp.compareTo(a.timestamp)
            }
            "REFERENCE_DESC" -> scopedExpenses.sortedWith { a, b ->
                val c = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = false)
                if (c != 0) c else b.timestamp.compareTo(a.timestamp)
            }
            "HIGHEST" -> scopedExpenses.sortedByDescending { it.amount }
            "OLDEST" -> scopedExpenses.sortedBy { it.timestamp }
            else -> scopedExpenses.sortedByDescending { it.timestamp }
        }

        val rows = sortedExpenses.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, tx ->
            val catModel = categoryMap[tx.category.lowercase()]
            val budgetStr = if (catModel != null && catModel.monthlyBudget > 0) {
                "${fmt.format(catModel.monthlyBudget)} $currencySymbol"
            } else {
                if (isEnglish) "Open" else "مفتوحة"
            }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    tx.referenceNumber.ifBlank { "-" },
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.category.ifBlank { if (isEnglish) "General" else "عام" },
                    tx.cashBoxId?.let { boxMap[it]?.name } ?: "-",
                    tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
                    "${fmt.format(tx.amount)} $txCurr",
                    budgetStr
                ),
                transactionId = tx.id,
                tone = ReportMetricTone.EXPENSE
            )
        }

        val catSuffix = if (intent.category.isNotBlank()) " — [${intent.category}]" else ""
        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val title = if (isEnglish) "Expense & Budget Analysis Report$catSuffix" else "تقرير وتحليل المصروفات$catSuffix"
        val columns = if (isEnglish) {
            listOf("#", "Voucher", "Ref #", "Date", "Category", "Cash Box", "Description", "Amount", "Budget Cap")
        } else {
            listOf("#", "سند", "المرجع", "التاريخ", "البند", "الصندوق", "البيان", "المبلغ", "سقف الميزانية")
        }
        val refTaggedCount = sortedExpenses.count { it.referenceNumber.isNotBlank() }
        val totalsRow = if (isEnglish) {
            listOf("Total", "${sortedExpenses.size} items", "$refTaggedCount ref", "-", "${grouped.size} cats", "-", "Total Expenses", "${fmt.format(totalExpenses)} $currencySymbol", "-")
        } else {
            listOf("الإجمالي", "${sortedExpenses.size} بند", "$refTaggedCount مرجع", "-", "${grouped.size} تصنيف", "-", "مجموع المصروفات", "${fmt.format(totalExpenses)} $currencySymbol", "-")
        }

        val expVisualSeries = grouped.take(8).map { (catName, txs) ->
            val sum = txs.sumOf { it.amount }
            val budget = categoryMap[catName.lowercase()]?.monthlyBudget ?: 0.0
            ChatReportVisualSeriesPoint(
                label = catName,
                primaryValue = sum,
                secondaryValue = budget,
                category = if (isEnglish) "Expenses" else "المصروفات"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.EXPENSE_ANALYSIS,
            title = title,
            subtitle = if (isEnglish) "${scopedExpenses.size} expenses across ${grouped.size} categories" else "${scopedExpenses.size} عملية صرف في ${grouped.size} بنود",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Expenses", "${fmt.format(totalExpenses)} $currencySymbol", "${scopedExpenses.size} entries", ReportMetricTone.EXPENSE),
                    ChatReportKpi("Daily Avg Spend", "${fmt.format(dailyAvg)} $currencySymbol", "Over $spanDays days", ReportMetricTone.INFO),
                    ChatReportKpi("Top Expense Category", topCategory?.key ?: "-", topCategory?.let { "${fmt.format(it.value.sumOf { t -> t.amount })} $currencySymbol" }, ReportMetricTone.WARNING),
                    ChatReportKpi("Budget Alerts", "${overBudgetAlerts.size}", if (overBudgetAlerts.isEmpty()) "Within Limits" else "Alerts Active", if (overBudgetAlerts.isEmpty()) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي المصروفات", "${fmt.format(totalExpenses)} $currencySymbol", "${scopedExpenses.size} حركة", ReportMetricTone.EXPENSE),
                    ChatReportKpi("المعدل اليومي للصرف", "${fmt.format(dailyAvg)} $currencySymbol", "على مدى $spanDays يوم", ReportMetricTone.INFO),
                    ChatReportKpi("أعلى بند صرفاً", topCategory?.key ?: "-", topCategory?.let { "${fmt.format(it.value.sumOf { t -> t.amount })} $currencySymbol" }, ReportMetricTone.WARNING),
                    ChatReportKpi("تنبيهات الميزانية", "${overBudgetAlerts.size}", if (overBudgetAlerts.isEmpty()) "ضمن الحدود" else "بنود حرجة", if (overBudgetAlerts.isEmpty()) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
                )
            },
            highlights = overBudgetAlerts,
            breakdownTitle = if (isEnglish) "Expenses vs Monthly Budget" else "توزيع المصروفات مقابل الميزانية التقديرية",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = sortedExpenses.size,
            categoryFilter = intent.category.takeIf { it.isNotBlank() },
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            minAmount = intent.minAmount,
            maxAmount = intent.maxAmount,
            totalIn = 0.0,
            totalOut = totalExpenses,
            netBalance = -totalExpenses,
            txTypeNames = listOf(TransactionType.EXPENSE.name),
            visualSeriesTitle = if (isEnglish) "Actual Expenses vs Budget" else "المصروفات الفعلية مقابل الميزانية",
            visualPrimaryLabel = if (isEnglish) "Actual Spend" else "المنصرف الفعلي",
            visualSecondaryLabel = if (isEnglish) "Budget Cap" else "الميزانية التقديرية",
            visualUnitLabel = currencySymbol,
            visualSeries = expVisualSeries,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly,
            sortBy = sortBy
        )

        val reply = buildString {
            append("💸 **$title ($dateLabel):**\n")
            if (isEnglish) {
                append("🔴 Total Expenses: **${fmt.format(totalExpenses)} $currencySymbol** (${scopedExpenses.size} entries)\n")
                append("📆 Daily Average: **${fmt.format(dailyAvg)} $currencySymbol**\n")
                if (topCategory != null) {
                    append("🏷️ Highest Spend Category: **${topCategory.key}** (${fmt.format(topCategory.value.sumOf { it.amount })} $currencySymbol)\n")
                }
                if (overBudgetAlerts.isNotEmpty()) append("\n${overBudgetAlerts.joinToString("\n")}\n")
                append("\n📑 Charts and detailed expense table ready for PDF / Excel export below.")
            } else {
                append("🔴 إجمالي المصروفات: **${fmt.format(totalExpenses)} $currencySymbol** (${scopedExpenses.size} عملية)\n")
                append("📆 المتوسط اليومي: **${fmt.format(dailyAvg)} $currencySymbol**\n")
                if (topCategory != null) {
                    append("🏷️ أعلى بند إنفاقاً: **${topCategory.key}** (${fmt.format(topCategory.value.sumOf { it.amount })} $currencySymbol)\n")
                }
                if (overBudgetAlerts.isNotEmpty()) append("\n${overBudgetAlerts.joinToString("\n")}\n")
                append("\n📑 الرسوم البيانية وجدول المصروفات التفصيلي جاهز للتصدير أدناه.")
            }
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildProfitAndLossReport(
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        currencySymbol: String,
        isEnglish: Boolean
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

        val unitWord = if (isEnglish) "units" else "وحدة"
        val breakdown = topProducts.take(6).map { (prodName, lines) ->
            val rev = lines.sumOf { it.lineTotal }
            val qty = lines.sumOf { it.quantity }
            val share = if (invoiceSalesTotal > 0) (rev / invoiceSalesTotal) * 100.0 else 0.0
            ChatReportBreakdownItem(
                label = "$prodName (${fmt.format(qty)} $unitWord)",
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
                    inv.referenceNumber.ifBlank { "-" },
                    dateTimeFmt.format(Date(inv.timestamp)),
                    inv.type.displayTitle(isEnglish),
                    inv.partyName ?: if (isEnglish) "Cash" else "نقدي",
                    inv.warehouseName,
                    "${fmt.format(inv.totalAmount)} $currencySymbol",
                    "${fmt.format(inv.paidAmount)} $currencySymbol",
                    "${fmt.format(inv.remainingAmount)} $currencySymbol",
                    profitText,
                    inv.paymentStatus.displayTitle(isEnglish)
                ),
                transactionId = inv.transactionId,
                tone = if (inv.type == InvoiceType.SALE) ReportMetricTone.INCOME else ReportMetricTone.INFO
            )
        }

        val highlights = if (isEnglish) {
            listOf(
                "Cost of Goods Sold (COGS): ${fmt.format(cogs)} $currencySymbol",
                "Gross Margin: ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}% • Net Margin: ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%",
                "Total Purchases (${purchaseInvoices.size} invoices): ${fmt.format(totalPurchases)} $currencySymbol",
                "Collected from Sales Invoices: ${fmt.format(saleInvoices.sumOf { it.paidAmount })} $currencySymbol | Credit Remaining: ${fmt.format(saleInvoices.sumOf { it.remainingAmount })} $currencySymbol"
            )
        } else {
            listOf(
                "تكلفة البضاعة المباعة (COGS): ${fmt.format(cogs)} $currencySymbol",
                "هامش مجمل الربح: ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}% • هامش الربح الصافي: ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%",
                "إجمالي المشتريات بالفترة (${purchaseInvoices.size} فاتورة): ${fmt.format(totalPurchases)} $currencySymbol",
                "المحصل من الفواتير: ${fmt.format(saleInvoices.sumOf { it.paidAmount })} $currencySymbol | المتبقي آجل: ${fmt.format(saleInvoices.sumOf { it.remainingAmount })} $currencySymbol"
            )
        }

        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Invoice #", "Ref #", "Date", "Type", "Party", "Warehouse", "Total", "Paid", "Remaining", "Profit", "Status")
        } else {
            listOf("#", "رقم الفاتورة", "المرجع", "التاريخ", "النوع", "الطرف", "المخزن", "الإجمالي", "المدفوع", "المتبقي", "الربح", "الحالة")
        }
        val refTaggedCount = scopedInvoices.count { it.referenceNumber.isNotBlank() }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${scopedInvoices.size} inv",
                "$refTaggedCount ref",
                "-",
                "-",
                "-",
                "-",
                "${fmt.format(invoiceSalesTotal)} $currencySymbol",
                "${fmt.format(saleInvoices.sumOf { it.paidAmount })} $currencySymbol",
                "${fmt.format(saleInvoices.sumOf { it.remainingAmount })} $currencySymbol",
                "${fmt.format(grossProfit)} $currencySymbol",
                "Net: ${fmt.format(netProfit)}"
            )
        } else {
            listOf(
                "الإجمالي",
                "${scopedInvoices.size} فاتورة",
                "$refTaggedCount مرجع",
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
        }

        val plVisualSeries = topProducts.take(8).map { (prodName, lines) ->
            val rev = lines.sumOf { it.lineTotal }
            val lineCogs = lines.sumOf { it.quantity * it.costPriceAtTime }
            ChatReportVisualSeriesPoint(
                label = prodName,
                primaryValue = rev,
                secondaryValue = lineCogs,
                category = if (isEnglish) "Profitability" else "الربحية"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.PROFIT_AND_LOSS,
            title = if (isEnglish) "Profit & Loss Statement (P&L)" else "تقرير المبيعات والأرباح والخسائر (P&L)",
            subtitle = if (isEnglish) "${saleInvoices.size} sales invoices • ${purchaseInvoices.size} purchase invoices" else "${saleInvoices.size} فاتورة مبيعات • ${purchaseInvoices.size} فاتورة مشتريات",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Revenue & Sales", "${fmt.format(totalRevenue)} $currencySymbol", "${saleInvoices.size} invoices", ReportMetricTone.INCOME),
                    ChatReportKpi("Gross Profit", "${fmt.format(grossProfit)} $currencySymbol", "Margin ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Operating Expenses", "${fmt.format(operatingExpenses)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Profit / Loss", "${fmt.format(netProfit)} $currencySymbol", "Margin ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%", if (netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي الإيرادات والمبيعات", "${fmt.format(totalRevenue)} $currencySymbol", "${saleInvoices.size} فاتورة", ReportMetricTone.INCOME),
                    ChatReportKpi("مجمل الربح (بعد التكلفة)", "${fmt.format(grossProfit)} $currencySymbol", "هامش ${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%", ReportMetricTone.PRIMARY),
                    ChatReportKpi("المصروفات التشغيلية", "${fmt.format(operatingExpenses)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("صافي الربح / الخسارة", "${fmt.format(netProfit)} $currencySymbol", "هامش ${String.format(Locale.ENGLISH, "%.1f", netMargin)}%", if (netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Top Revenue Products" else "أعلى الأصناف مساهمة في المبيعات",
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
            visualSeriesTitle = if (isEnglish) "Sales Revenue vs Cost by Product" else "إيرادات المبيعات مقابل التكلفة حسب الصنف",
            visualPrimaryLabel = if (isEnglish) "Sales" else "المبيعات",
            visualSecondaryLabel = if (isEnglish) "Cost" else "التكلفة",
            visualUnitLabel = currencySymbol,
            visualSeries = plVisualSeries
        )

        val reply = buildString {
            if (isEnglish) {
                append("📈 **Profit & Loss Statement ($dateLabel):**\n")
                append("🟢 Total Revenue & Sales: **${fmt.format(totalRevenue)} $currencySymbol**\n")
                append("📦 Cost of Goods Sold (COGS): **${fmt.format(cogs)} $currencySymbol**\n")
                append("💹 Gross Profit: **${fmt.format(grossProfit)} $currencySymbol** (${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%)\n")
                append("🔴 Operating Expenses: **${fmt.format(operatingExpenses)} $currencySymbol**\n")
                append("⚖️ Net Operating Profit: **${fmt.format(netProfit)} $currencySymbol**\n")
                append("🛒 Total Purchases: **${fmt.format(totalPurchases)} $currencySymbol**")
            } else {
                append("📈 **تقرير المبيعات والأرباح والخسائر ($dateLabel):**\n")
                append("🟢 إجمالي المبيعات والإيرادات: **${fmt.format(totalRevenue)} $currencySymbol**\n")
                append("📦 تكلفة البضاعة المباعة (COGS): **${fmt.format(cogs)} $currencySymbol**\n")
                append("💹 مجمل الربح: **${fmt.format(grossProfit)} $currencySymbol** (${String.format(Locale.ENGLISH, "%.1f", grossMargin)}%)\n")
                append("🔴 المصروفات التشغيلية: **${fmt.format(operatingExpenses)} $currencySymbol**\n")
                append("⚖️ صافي الربح التشغيلي: **${fmt.format(netProfit)} $currencySymbol**\n")
                append("🛒 إجمالي المشتريات: **${fmt.format(totalPurchases)} $currencySymbol**")
            }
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
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val lower = rawInput.lowercase()
        val lowStockOnly = intent.filterLowStockOnly ||
            lower.contains("نواقص") || lower.contains("ناقصة") || lower.contains("منخفض") || lower.contains("نافد") ||
            lower.contains("low stock") || lower.contains("out of stock")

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

        val targetProdName = intent.productItems.firstOrNull()?.productName
        if (!targetProdName.isNullOrBlank()) {
            val matchedProd = SalesInventoryAssistantHelper.findBestProduct(targetProdName, products)
            if (matchedProd != null) {
                val prodStocks = stocks.filter { it.productId == matchedProd.id }
                val prodMvs = scopedMovements.filter { it.productId == matchedProd.id }
                val mvIn = prodMvs.filter { it.type.isPositive }.sumOf { it.quantity }
                val mvOut = prodMvs.filter { !it.type.isPositive }.sumOf { it.quantity }
                val rows = prodStocks.mapIndexed { idx, ws ->
                    val whName = whMap[ws.warehouseId]?.name ?: if (isEnglish) "Warehouse" else "مخزن"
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
                        label = whMap[ws.warehouseId]?.name ?: if (isEnglish) "Warehouse" else "مخزن",
                        primaryValue = ws.quantity * matchedProd.sellingPrice,
                        secondaryValue = ws.quantity * matchedProd.costPrice,
                        category = if (isEnglish) "Warehouses" else "توزيع المخازن"
                    )
                }
                val columns = if (isEnglish) {
                    listOf("#", "Warehouse", "Product", "Quantity", "Cost", "Sell Price", "Cost Value", "Sales Value")
                } else {
                    listOf("#", "المخزن", "الصنف", "الكمية", "التكلفة", "سعر البيع", "قيمة التكلفة", "القيمة البيعية")
                }
                val payload = ChatReportPayload(
                    kind = ChatReportKind.INVENTORY_VALUATION,
                    title = if (isEnglish) "Product Stock Card: ${matchedProd.name}" else "بطاقة وتقييم الصنف: ${matchedProd.name}",
                    subtitle = if (isEnglish) {
                        "${fmt.format(matchedProd.quantity)} ${matchedProd.unit} across ${prodStocks.size} warehouses"
                    } else {
                        "متوفر ${fmt.format(matchedProd.quantity)} ${matchedProd.unit} في ${prodStocks.size} مخزن"
                    },
                    dateRangeLabel = dateRange.label ?: if (isEnglish) "Current Physical Stock" else "الرصيد الفعلي الحالي",
                    currencySymbol = currencySymbol,
                    kpis = if (isEnglish) {
                        listOf(
                            ChatReportKpi("Total Quantity", "${fmt.format(matchedProd.quantity)} ${matchedProd.unit}", null, ReportMetricTone.PRIMARY),
                            ChatReportKpi("Cost Valuation", "${fmt.format(matchedProd.totalCostValue)} $currencySymbol", "Unit ${fmt.format(matchedProd.costPrice)}", ReportMetricTone.INFO),
                            ChatReportKpi("Expected Sales Value", "${fmt.format(matchedProd.totalSellingValue)} $currencySymbol", "Unit ${fmt.format(matchedProd.sellingPrice)}", ReportMetricTone.INCOME),
                            ChatReportKpi("Recorded Movements", "${prodMvs.size} moves", "+${fmt.format(mvIn)} in | -${fmt.format(mvOut)} out", ReportMetricTone.PRIMARY)
                        )
                    } else {
                        listOf(
                            ChatReportKpi("إجمالي الكمية", "${fmt.format(matchedProd.quantity)} ${matchedProd.unit}", null, ReportMetricTone.PRIMARY),
                            ChatReportKpi("قيمة التكلفة", "${fmt.format(matchedProd.totalCostValue)} $currencySymbol", "سعر ${fmt.format(matchedProd.costPrice)}", ReportMetricTone.INFO),
                            ChatReportKpi("القيمة البيعية المتوقعة", "${fmt.format(matchedProd.totalSellingValue)} $currencySymbol", "سعر ${fmt.format(matchedProd.sellingPrice)}", ReportMetricTone.INCOME),
                            ChatReportKpi("حركة الصنف المسجلة", "${prodMvs.size} حركة", "+${fmt.format(mvIn)} وارد | -${fmt.format(mvOut)} صادر", ReportMetricTone.PRIMARY)
                        )
                    },
                    highlights = if (isEnglish) {
                        listOf(
                            "Estimated Unit Profit: ${fmt.format(matchedProd.profitPerUnit)} $currencySymbol (${String.format(Locale.ENGLISH, "%.1f", matchedProd.profitMarginPercent)}%)",
                            "Total Movements: ${prodMvs.size} (+${fmt.format(mvIn)} in / -${fmt.format(mvOut)} out)"
                        )
                    } else {
                        listOf(
                            "ربح الوحدة التقديري: ${fmt.format(matchedProd.profitPerUnit)} $currencySymbol (${String.format(Locale.ENGLISH, "%.1f", matchedProd.profitMarginPercent)}%)",
                            "إجمالي الحركات المسجلة على الصنف: ${prodMvs.size} حركة (وارد +${fmt.format(mvIn)} / صادر -${fmt.format(mvOut)})"
                        )
                    },
                    columns = columns,
                    rows = rows,
                    totalRowCount = rows.size,
                    warehouseName = matchedWh?.name,
                    productName = matchedProd.name,
                    visualSeriesTitle = if (isEnglish) "[${matchedProd.name}] Valuation by Warehouse" else "تقييم [${matchedProd.name}] حسب المخازن",
                    visualPrimaryLabel = if (isEnglish) "Sales Value" else "القيمة البيعية",
                    visualSecondaryLabel = if (isEnglish) "Cost Value" else "التكلفة",
                    visualUnitLabel = currencySymbol,
                    visualSeries = prodVisualSeries
                )
                val reply = if (isEnglish) {
                    "📦 **Product Stock Card (${matchedProd.name}):**\n• Available Total: **${fmt.format(matchedProd.quantity)} ${matchedProd.unit}**\n• Cost: ${fmt.format(matchedProd.costPrice)} | Sell: ${fmt.format(matchedProd.sellingPrice)} $currencySymbol\n• Total Cost Value: **${fmt.format(matchedProd.totalCostValue)} $currencySymbol** • Movements: ${prodMvs.size}"
                } else {
                    "📦 **بطاقة جرد الصنف (${matchedProd.name}):**\n• الإجمالي المتوفر: **${fmt.format(matchedProd.quantity)} ${matchedProd.unit}**\n• التكلفة: ${fmt.format(matchedProd.costPrice)} | البيع: ${fmt.format(matchedProd.sellingPrice)} $currencySymbol\n• القيمة الإجمالية بالتكلفة: **${fmt.format(matchedProd.totalCostValue)} $currencySymbol** • الحركات: ${prodMvs.size}"
                }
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

        val defaultWhStr = if (isEnglish) "Main Warehouse" else "المخزن الرئيسي"
        scopedProducts.forEachIndexed { idx, prod ->
            val qty = if (matchedWh != null) {
                stocks.filter { it.productId == prod.id && it.warehouseId == matchedWh.id }.sumOf { it.quantity }
            } else prod.quantity

            val distText = if (matchedWh != null) {
                matchedWh.name
            } else {
                stocks.filter { it.productId == prod.id && it.quantity != 0.0 }
                    .joinToString(" | ") { ws -> "${whMap[ws.warehouseId]?.name ?: if (isEnglish) "WH" else "مخزن"}: ${fmt.format(ws.quantity)}" }
                    .ifBlank { defaultWhStr }
            }

            val costVal = qty * prod.costPrice
            val sellVal = qty * prod.sellingPrice
            totalUnits += qty
            totalCostVal += costVal
            totalSellVal += sellVal
            val isLow = qty <= prod.minAlertQuantity
            if (isLow) lowOrOutCount++
            val statusStr = if (isEnglish) {
                when {
                    qty <= 0 -> "Out ⛔"
                    qty <= prod.minAlertQuantity -> "Low ⚠️"
                    else -> "In Stock ✅"
                }
            } else {
                when {
                    qty <= 0 -> "نافد ⛔"
                    qty <= prod.minAlertQuantity -> "منخفض ⚠️"
                    else -> "متوفر ✅"
                }
            }

            rows.add(
                ChatReportTableRow(
                    cells = listOf(
                        "${idx + 1}",
                        prod.name,
                        prod.category.ifBlank { if (isEnglish) "General" else "عام" },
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
        val unitWord = if (isEnglish) "units" else "وحدة"
        val whBreakdown = warehouses.map { wh ->
            val whStocks = stocks.filter { it.warehouseId == wh.id }
            val whQty = whStocks.sumOf { it.quantity }
            val whCostVal = whStocks.sumOf { ws ->
                val pCost = products.firstOrNull { it.id == ws.productId }?.costPrice ?: 0.0
                ws.quantity * pCost
            }
            ChatReportBreakdownItem(
                label = wh.name,
                amountFormatted = "${fmt.format(whCostVal)} $currencySymbol (${fmt.format(whQty)} $unitWord)",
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
                ChatReportVisualSeriesPoint(wh.name, sellSum, costSum, if (isEnglish) "Warehouses" else "المخازن")
            }
        } else {
            scopedProducts.take(8).map { prod ->
                val qty = if (matchedWh != null) {
                    stocks.filter { it.productId == prod.id && it.warehouseId == matchedWh.id }.sumOf { it.quantity }
                } else prod.quantity
                ChatReportVisualSeriesPoint(prod.name, qty * prod.sellingPrice, qty * prod.costPrice, if (isEnglish) "Products" else "الأصناف")
            }
        }

        val scopeTitle = if (isEnglish) {
            when {
                lowStockOnly && matchedWh != null -> "Low Stock Report (${matchedWh.name})"
                lowStockOnly -> "Low & Out-of-Stock Items Report"
                matchedWh != null -> "Warehouse Inventory Valuation (${matchedWh.name})"
                else -> "Comprehensive Inventory Valuation Report"
            }
        } else {
            when {
                lowStockOnly && matchedWh != null -> "تقرير نواقص مخزون (${matchedWh.name})"
                lowStockOnly -> "تقرير النواقص والأصناف تحت حد الطلب"
                matchedWh != null -> "جرد وتقييم مخزون (${matchedWh.name})"
                else -> "التقرير الشامل لجرد وتقييم المخزون"
            }
        }

        val expectedProfit = totalSellVal - totalCostVal
        val columns = if (isEnglish) {
            listOf("#", "Product", "Category", "Warehouse / Dist.", "Quantity", "Cost Price", "Sell Price", "Stock Value", "Status")
        } else {
            listOf("#", "الصنف", "التصنيف", "المخزن/التوزيع", "الكمية", "سعر التكلفة", "سعر البيع", "قيمة المخزون", "الحالة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${scopedProducts.size} items",
                "-",
                "${warehouses.size} warehouses",
                "${fmt.format(totalUnits)} units",
                "-",
                "${fmt.format(totalSellVal)} $currencySymbol",
                "${fmt.format(totalCostVal)} $currencySymbol",
                "Est. Profit: ${fmt.format(expectedProfit)}"
            )
        } else {
            listOf(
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
        }

        val mvInTotal = scopedMovements.filter { it.type.isPositive }.sumOf { it.quantity }
        val mvOutTotal = scopedMovements.filter { !it.type.isPositive }.sumOf { it.quantity }
        val highlights = mutableListOf<String>()
        if (lowOrOutCount > 0) {
            highlights.add(
                if (isEnglish) "⚠️ $lowOrOutCount items are at or below minimum stock alert threshold"
                else "⚠️ يوجد $lowOrOutCount صنف وصل لحد الطلب الأدنى أو نفد من المخزون"
            )
        } else {
            highlights.add(
                if (isEnglish) "✅ All products are at healthy stock levels"
                else "✅ كافة الأصناف بمستويات مخزون آمنة ومستقرة"
            )
        }
        highlights.add(
            if (isEnglish) "Expected retail profit from current stock: ${fmt.format(expectedProfit)} $currencySymbol"
            else "الربح البيعي المتوقع من تصفية المخزون الحالي: ${fmt.format(expectedProfit)} $currencySymbol"
        )
        if (scopedMovements.isNotEmpty()) {
            highlights.add(
                if (isEnglish) "Inventory Turnover: ${scopedMovements.size} moves (+${fmt.format(mvInTotal)} in / -${fmt.format(mvOutTotal)} out)"
                else "ملخص دوران المخزون: ${scopedMovements.size} حركة (وارد +${fmt.format(mvInTotal)} / صادر -${fmt.format(mvOutTotal)} وحدة)"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.INVENTORY_VALUATION,
            title = scopeTitle,
            subtitle = if (isEnglish) {
                "${scopedProducts.size} items • ${warehouses.size} warehouses • ${scopedMovements.size} moves"
            } else {
                "${scopedProducts.size} صنف • ${warehouses.size} مخازن • ${scopedMovements.size} حركة"
            },
            dateRangeLabel = dateRange.label ?: if (isEnglish) "Current Physical Stock" else "الجرد الفعلي الحالي",
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Inventory Value (Cost)", "${fmt.format(totalCostVal)} $currencySymbol", "${scopedProducts.size} items", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Est. Sales Value", "${fmt.format(totalSellVal)} $currencySymbol", "Est. Profit ${fmt.format(expectedProfit)}", ReportMetricTone.INCOME),
                    ChatReportKpi("Total Units", fmt.format(totalUnits), "Across ${warehouses.size} warehouses", ReportMetricTone.INFO),
                    ChatReportKpi("Low Stock Alerts", "$lowOrOutCount", "Below threshold", if (lowOrOutCount > 0) ReportMetricTone.WARNING else ReportMetricTone.INCOME)
                )
            } else {
                listOf(
                    ChatReportKpi("قيمة المخزون (بالتكلفة)", "${fmt.format(totalCostVal)} $currencySymbol", "${scopedProducts.size} صنف", ReportMetricTone.PRIMARY),
                    ChatReportKpi("القيمة البيعية التقديرية", "${fmt.format(totalSellVal)} $currencySymbol", "ربح متوقع ${fmt.format(expectedProfit)}", ReportMetricTone.INCOME),
                    ChatReportKpi("إجمالي الوحدات", fmt.format(totalUnits), "في ${warehouses.size} مخازن", ReportMetricTone.INFO),
                    ChatReportKpi("تنبيهات النواقص", "$lowOrOutCount", "تحت حد الطلب", if (lowOrOutCount > 0) ReportMetricTone.WARNING else ReportMetricTone.INCOME)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Inventory Value by Warehouse" else "توزيع قيمة المخزون حسب المخازن",
            breakdown = whBreakdown,
            columns = columns,
            rows = rows.take(MAX_STORED_TABLE_ROWS),
            totalsRow = totalsRow,
            totalRowCount = rows.size,
            warehouseName = matchedWh?.name,
            totalIn = totalSellVal,
            totalOut = totalCostVal,
            netBalance = expectedProfit,
            visualSeriesTitle = if (isEnglish) "Inventory Valuation (Sales vs Cost)" else "تقييم المخزون (القيمة البيعية مقابل التكلفة)",
            visualPrimaryLabel = if (isEnglish) "Sales Value" else "القيمة البيعية",
            visualSecondaryLabel = if (isEnglish) "Cost Value" else "قيمة التكلفة",
            visualUnitLabel = currencySymbol,
            visualSeries = invVisualSeries
        )

        val reply = buildString {
            append("🏪 **$scopeTitle:**\n")
            if (isEnglish) {
                append("📦 Products: **${scopedProducts.size}** | Total Units: **${fmt.format(totalUnits)}**\n")
                append("💰 Total Cost Value: **${fmt.format(totalCostVal)} $currencySymbol**\n")
                append("💵 Est. Sales Value: **${fmt.format(totalSellVal)} $currencySymbol** (Est. Profit: ${fmt.format(expectedProfit)})\n")
            } else {
                append("📦 عدد الأصناف: **${scopedProducts.size}** | إجمالي الوحدات: **${fmt.format(totalUnits)}**\n")
                append("💰 قيمة المخزون بسعر التكلفة: **${fmt.format(totalCostVal)} $currencySymbol**\n")
                append("💵 القيمة البيعية المتوقعة: **${fmt.format(totalSellVal)} $currencySymbol** (ربح متوقع: ${fmt.format(expectedProfit)})\n")
            }
            append(highlights.joinToString("\n"))
        }

        return ChatReportExecutionResult(payload = payload, replyText = reply, isSuccess = true)
    }

    private suspend fun buildTrialBalanceAndAuditReport(
        rawInput: String,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val trialRows = repository.getTrialBalance()
        val summary = repository.getFinancialSummary()
        val audit = repository.runAudit()
        val allTx = repository.getAllTransactionsList()
        val cashBoxPoints = buildCashBoxAnalyticsPoints(boxes, allTx)
        val debtPoints = buildDebtAnalyticsPoints(parties, allTx, isEnglish = isEnglish)
        val totalReceivables = parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val totalPayables = parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }

        val totalDebit = trialRows.sumOf { it.totalDebit }
        val totalCredit = trialRows.sumOf { it.totalCredit }
        val isBalanced = abs(totalDebit - totalCredit) < 0.01

        val rows = trialRows.mapIndexed { idx, row ->
            val status = if (isEnglish) {
                when {
                    row.netDebit > 0 -> "Debit"
                    row.netCredit > 0 -> "Credit"
                    else -> "Balanced"
                }
            } else {
                when {
                    row.netDebit > 0 -> "مدين"
                    row.netCredit > 0 -> "دائن"
                    else -> "متزن"
                }
            }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    row.accountName,
                    row.category.displayTitle(isEnglish),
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
            if (isBalanced) {
                if (isEnglish) "✅ Trial balance is 100% balanced (Debit = Credit = ${fmt.format(totalDebit)} $currencySymbol)"
                else "✅ ميزان المراجعة متوازن محاسبياً 100% (المدين = الدائن = ${fmt.format(totalDebit)} $currencySymbol)"
            } else {
                if (isEnglish) "⚠️ Unbalanced journal difference detected: ${fmt.format(abs(totalDebit - totalCredit))} $currencySymbol"
                else "⚠️ فارق غير متوازن في دفتر اليومية: ${fmt.format(abs(totalDebit - totalCredit))} $currencySymbol"
            }
        )
        highlights.add(
            if (isEnglish) "Audited: ${audit.totalJournalEntriesAudited} journal entries • ${audit.totalTransactionsAudited} tx • ${audit.totalCashBoxesChecked} cash boxes • ${audit.totalPartiesChecked} parties"
            else "القيود المفحوصة: ${audit.totalJournalEntriesAudited} قيد مزدوج • الحركات: ${audit.totalTransactionsAudited} • الصناديق: ${audit.totalCashBoxesChecked} • الأطراف: ${audit.totalPartiesChecked}"
        )
        audit.anomalies.take(5).forEach { anomaly ->
            val badge = when (anomaly.severity) {
                AnomalySeverity.HIGH -> "🚨"
                AnomalySeverity.MEDIUM -> "⚠️"
                AnomalySeverity.LOW -> "ℹ️"
            }
            highlights.add("$badge [${anomaly.severity.displayTitle(isEnglish)}] ${anomaly.title}: ${anomaly.description}")
        }
        if (audit.anomalies.isEmpty()) {
            highlights.add(
                if (isEnglish) "🎉 Automated audit passed: no overdrafts or unbalanced journal entries found."
                else "🎉 الفحص الآلي سليم: لا توجد صناديق مكشوفة أو قيود غير متزنة."
            )
        }

        val columns = if (isEnglish) {
            listOf("#", "Account Name", "Category", "Total Debit", "Total Credit", "Net Debit", "Net Credit", "Status")
        } else {
            listOf("#", "اسم الحساب", "التصنيف", "مجموع مدين", "مجموع دائن", "صافي مدين", "صافي دائن", "الحالة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${trialRows.size} accounts",
                "Double-Entry",
                "${fmt.format(totalDebit)} $currencySymbol",
                "${fmt.format(totalCredit)} $currencySymbol",
                "${fmt.format(trialRows.sumOf { it.netDebit })} $currencySymbol",
                "${fmt.format(trialRows.sumOf { it.netCredit })} $currencySymbol",
                if (isBalanced) "Balanced ✓" else "Variance"
            )
        } else {
            listOf(
                "الإجمالي",
                "${trialRows.size} حساب",
                "القيد المزدوج",
                "${fmt.format(totalDebit)} $currencySymbol",
                "${fmt.format(totalCredit)} $currencySymbol",
                "${fmt.format(trialRows.sumOf { it.netDebit })} $currencySymbol",
                "${fmt.format(trialRows.sumOf { it.netCredit })} $currencySymbol",
                if (isBalanced) "متوازن ✓" else "فارق"
            )
        }

        val isAuditReq = rawInput.contains("تدقيق") || rawInput.contains("دقق") || rawInput.contains("audit", true)
        val title = if (isAuditReq) {
            if (isEnglish) "Financial Audit & Trial Balance Report" else "تقرير التدقيق المالي وميزان المراجعة"
        } else {
            if (isEnglish) "General Trial Balance & Financial Statements" else "ميزان المراجعة العام والقوائم المالية"
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.TRIAL_BALANCE_AUDIT,
            title = title,
            subtitle = if (isEnglish) "Double-Entry Ledger • ${audit.totalJournalEntriesAudited} entries" else "نظام القيد المزدوج • ${audit.totalJournalEntriesAudited} قيد",
            dateRangeLabel = if (isEnglish) "To Date" else "حتى تاريخه",
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Assets", "${fmt.format(summary.totalAssets)} $currencySymbol", "Liabilities: ${fmt.format(summary.totalLiabilities)}", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Working Capital", "${fmt.format(summary.workingCapital)} $currencySymbol", "Liquidity ${String.format(Locale.ENGLISH, "%.2f", summary.liquidityRatio)}", ReportMetricTone.INFO),
                    ChatReportKpi("Net Profit", "${fmt.format(summary.netProfit)} $currencySymbol", "Revenue ${fmt.format(summary.totalRevenue)}", if (summary.netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
                    ChatReportKpi("Audit Status", if (isBalanced) "Balanced 100%" else "Variance!", "${audit.anomalies.size} findings", if (isBalanced && audit.anomalies.none { it.severity == AnomalySeverity.HIGH }) ReportMetricTone.INCOME else ReportMetricTone.WARNING)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي الأصول", "${fmt.format(summary.totalAssets)} $currencySymbol", "الخصوم: ${fmt.format(summary.totalLiabilities)}", ReportMetricTone.PRIMARY),
                    ChatReportKpi("رأس المال العامل", "${fmt.format(summary.workingCapital)} $currencySymbol", "سيولة ${String.format(Locale.ENGLISH, "%.2f", summary.liquidityRatio)}", ReportMetricTone.INFO),
                    ChatReportKpi("صافي الربح", "${fmt.format(summary.netProfit)} $currencySymbol", "إيرادات ${fmt.format(summary.totalRevenue)}", if (summary.netProfit >= 0) ReportMetricTone.INCOME else ReportMetricTone.EXPENSE),
                    ChatReportKpi("حالة التوازن والتدقيق", if (isBalanced) "متوازن 100%" else "فارق!", "${audit.anomalies.size} ملاحظات", if (isBalanced && audit.anomalies.none { it.severity == AnomalySeverity.HIGH }) ReportMetricTone.INCOME else ReportMetricTone.WARNING)
                )
            },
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
            if (isEnglish) {
                append("• Assets: **${fmt.format(summary.totalAssets)} $currencySymbol** | Liabilities: **${fmt.format(summary.totalLiabilities)} $currencySymbol**\n")
                append("• Working Capital: **${fmt.format(summary.workingCapital)} $currencySymbol**\n")
                append("• Revenue: **${fmt.format(summary.totalRevenue)} $currencySymbol** | Expenses: **${fmt.format(summary.totalExpenses)} $currencySymbol**\n")
                append("• Net Profit: **${fmt.format(summary.netProfit)} $currencySymbol**\n\n")
            } else {
                append("• الأصول: **${fmt.format(summary.totalAssets)} $currencySymbol** | الخصوم: **${fmt.format(summary.totalLiabilities)} $currencySymbol**\n")
                append("• رأس المال العامل: **${fmt.format(summary.workingCapital)} $currencySymbol**\n")
                append("• الإيرادات: **${fmt.format(summary.totalRevenue)} $currencySymbol** | المصروفات: **${fmt.format(summary.totalExpenses)} $currencySymbol**\n")
                append("• صافي الربح: **${fmt.format(summary.netProfit)} $currencySymbol**\n\n")
            }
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
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }
        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()

        val voucherIdFilter = intent.voucherNumberFilter ?: LocalAccountingNLP.extractVoucherNumber(rawInput)
        val refFilter = intent.referenceFilter?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val refOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(lower)
        val sortBy = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(lower)

        val requestedTypes = intent.targetTxTypes.ifEmpty {
            LocalAccountingNLP.detectRequestedVoucherTypes(lower)
        }
        val matchedParty = intent.partyName?.takeIf { it.isNotBlank() }?.let { findMatchingParty(it, parties) }
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.equals(query, ignoreCase = true) }
                ?: boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }

        val effectiveVoucherTypes: Set<TransactionType> = if (requestedTypes.isNotEmpty()) {
            requestedTypes.toSet()
        } else {
            AccountingTaxonomy.voucherTxTypes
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
                txTypes = effectiveVoucherTypes,
                searchKeyword = intent.searchKeyword,
                partyMap = partyMap,
                boxMap = boxMap,
                referenceFilter = refFilter,
                hasReferenceOnly = refOnly
            )
        }

        val receiptsVouchers = filtered.filter { AccountingTaxonomy.isVoucherReceiptType(it.type) }
        val paymentsVouchers = filtered.filter { AccountingTaxonomy.isVoucherPaymentType(it.type) }
        val creditAndOtherVouchers = filtered.filter {
            !AccountingTaxonomy.isVoucherReceiptType(it.type) && !AccountingTaxonomy.isVoucherPaymentType(it.type)
        }

        val receiptsTotal = receiptsVouchers.sumOf { it.amount }
        val paymentsTotal = paymentsVouchers.sumOf { it.amount }
        val otherTotal = creditAndOtherVouchers.sumOf { it.amount }
        val netCashEffect = receiptsTotal - paymentsTotal

        val sortedTx = when (sortBy?.uppercase()) {
            "REFERENCE_ASC" -> filtered.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = true)
                if (cmp != 0) cmp else b.timestamp.compareTo(a.timestamp)
            }
            "REFERENCE_DESC" -> filtered.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = false)
                if (cmp != 0) cmp else b.timestamp.compareTo(a.timestamp)
            }
            "HIGHEST" -> filtered.sortedByDescending { it.amount }
            "OLDEST" -> filtered.sortedWith(compareBy({ it.timestamp }, { it.id }))
            else -> filtered.sortedWith(compareByDescending<TransactionRecord> { it.timestamp }.thenByDescending { it.id })
        }

        val rows = sortedTx.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, tx ->
            val partyName = tx.partyId?.let { partyMap[it]?.name } ?: "-"
            val boxLabel = when {
                tx.type == TransactionType.TRANSFER -> {
                    val fromName = tx.cashBoxId?.let { boxMap[it]?.name } ?: if (isEnglish) "Box" else "صندوق"
                    val toName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: if (isEnglish) "Target" else "هدف"
                    "$fromName -> $toName"
                }
                tx.cashBoxId != null -> boxMap[tx.cashBoxId]?.name ?: "-"
                else -> "-"
            }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            val effectLabel = if (isEnglish) {
                when {
                    AccountingTaxonomy.isVoucherReceiptType(tx.type) -> "Receipt (+)"
                    AccountingTaxonomy.isVoucherPaymentType(tx.type) -> "Payment (-)"
                    tx.type == TransactionType.TRANSFER -> "Box Transfer"
                    tx.type == TransactionType.SETTLEMENT -> "Settlement"
                    else -> "Opening / Credit"
                }
            } else {
                when {
                    AccountingTaxonomy.isVoucherReceiptType(tx.type) -> "قبض/وارد (+)"
                    AccountingTaxonomy.isVoucherPaymentType(tx.type) -> "صرف/دفع (-)"
                    tx.type == TransactionType.TRANSFER -> "تحويل بين صناديق"
                    tx.type == TransactionType.SETTLEMENT -> "تسوية رصيد"
                    else -> "رصيد افتتاحي / قيد"
                }
            }
            val tone = when {
                AccountingTaxonomy.isVoucherReceiptType(tx.type) -> ReportMetricTone.INCOME
                AccountingTaxonomy.isVoucherPaymentType(tx.type) -> ReportMetricTone.EXPENSE
                tx.type == TransactionType.TRANSFER || tx.type == TransactionType.SETTLEMENT -> ReportMetricTone.INFO
                else -> ReportMetricTone.WARNING
            }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    tx.referenceNumber.ifBlank { "-" },
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.type.displayTitle(isEnglish),
                    partyName,
                    boxLabel,
                    tx.category.ifBlank { "-" },
                    tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
                    "${fmt.format(tx.amount)} $txCurr",
                    effectLabel
                ),
                transactionId = tx.id,
                tone = tone
            )
        }

        val refTaggedCount = filtered.count { it.referenceNumber.isNotBlank() }
        val highlights = mutableListOf<String>()
        if (voucherIdFilter != null) {
            val single = filtered.firstOrNull()
            if (single == null) {
                highlights.add(
                    if (isEnglish) "⚠️ No voucher found with ID #$voucherIdFilter."
                    else "⚠️ لم يتم العثور على سند برقم #$voucherIdFilter في قاعدة البيانات."
                )
            } else {
                val pName = single.partyId?.let { partyMap[it]?.name } ?: if (isEnglish) "No party" else "بدون طرف محدد"
                val bName = single.cashBoxId?.let { boxMap[it]?.name } ?: if (isEnglish) "No cash box" else "بدون صندوق"
                val refPart = single.referenceNumber.takeIf { it.isNotBlank() }?.let {
                    if (isEnglish) " • Paper Ref: $it" else " • مرجع ورقي: $it"
                } ?: ""
                highlights.add(
                    if (isEnglish) "✅ Voucher #${single.id} (${single.type.displayTitle(true)}) on ${dateTimeFmt.format(Date(single.timestamp))}$refPart"
                    else "✅ سند رقم #${single.id} (${single.type.titleAr}) بتاريخ ${dateTimeFmt.format(Date(single.timestamp))}$refPart"
                )
                highlights.add(
                    if (isEnglish) "💵 Amount: ${fmt.format(single.amount)} ${single.currency.ifBlank { currencySymbol }} • Box: $bName • Party: $pName"
                    else "💵 المبلغ: ${fmt.format(single.amount)} ${single.currency.ifBlank { currencySymbol }} • الصندوق: $bName • الطرف: $pName"
                )
                if (single.description.isNotBlank()) {
                    highlights.add(if (isEnglish) "📝 Note: ${single.description}" else "📝 البيان: ${single.description}")
                }
            }
        } else {
            val transfersCount = filtered.count { it.type == TransactionType.TRANSFER }
            val settlementsCount = filtered.count { it.type == TransactionType.SETTLEMENT }
            val creditCount = filtered.count { it.type == TransactionType.CUSTOMER_NEW_DEBIT || it.type == TransactionType.SUPPLIER_NEW_CREDIT }
            highlights.add(
                if (isEnglish) "Distribution: ${receiptsVouchers.size} receipt/inflow • ${paymentsVouchers.size} payment/expense • $transfersCount transfer • $creditCount credit • $settlementsCount settlement"
                else "توزيع السندات: ${receiptsVouchers.size} قبض/وارد • ${paymentsVouchers.size} صرف/دفع • $transfersCount تحويل • $creditCount قيد آجل • $settlementsCount تسوية"
            )
            highlights.add(
                if (isEnglish) "Paper-referenced vouchers: $refTaggedCount of ${filtered.size}"
                else "السندات الموثقة برقم مرجع ورقي: $refTaggedCount من أصل ${filtered.size}"
            )
            receiptsVouchers.maxByOrNull { it.amount }?.let { topRec ->
                val refTxt = topRec.referenceNumber.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                highlights.add(
                    if (isEnglish) "Largest receipt voucher: #${topRec.id}$refTxt (${fmt.format(topRec.amount)} $currencySymbol)"
                    else "أكبر سند قبض/وارد: #${topRec.id}$refTxt بقيمة ${fmt.format(topRec.amount)} $currencySymbol"
                )
            }
            paymentsVouchers.maxByOrNull { it.amount }?.let { topPay ->
                val refTxt = topPay.referenceNumber.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                highlights.add(
                    if (isEnglish) "Largest payment voucher: #${topPay.id}$refTxt (${fmt.format(topPay.amount)} $currencySymbol)"
                    else "أكبر سند صرف/دفع: #${topPay.id}$refTxt بقيمة ${fmt.format(topPay.amount)} $currencySymbol"
                )
            }
            if (sortBy.equals("REFERENCE_ASC", true) || sortBy.equals("REFERENCE_DESC", true)) {
                highlights.add(
                    if (isEnglish) "Sorted naturally by Paper Reference Number (${if (sortBy.equals("REFERENCE_ASC", true)) "Ascending" else "Descending"})."
                    else "مرتب طبيعياً حسب رقم المرجع الورقي (${if (sortBy.equals("REFERENCE_ASC", true)) "تصاعدياً" else "تنازلياً"})."
                )
            }
            if (requestedTypes.isEmpty()) {
                val excludedInvoiceTxCount = allTx.count { tx ->
                    (tx.type == TransactionType.PRODUCT_SALE || tx.type == TransactionType.PRODUCT_PURCHASE) &&
                        (dateRange.startMillis == null || tx.timestamp >= dateRange.startMillis) &&
                        (dateRange.endMillis == null || tx.timestamp <= dateRange.endMillis)
                }
                if (excludedInvoiceTxCount > 0) {
                    highlights.add(
                        if (isEnglish) "Merchandise invoices ($excludedInvoiceTxCount entries) are strictly separated into the Sales & Purchases report."
                        else "تم عزل فواتير البضاعة ($excludedInvoiceTxCount قيد بيع/شراء) عن سجل السندات وإفرادها في تقرير المبيعات والمشتريات."
                    )
                }
            }
            if (filtered.isEmpty()) {
                highlights.add(
                    if (isEnglish) "ℹ️ No vouchers match the selected filters."
                    else "ℹ️ لا توجد سندات مطابقة للمعايير المحددة حالياً."
                )
            }
        }

        val title = if (isEnglish) {
            when {
                voucherIdFilter != null -> "Voucher Details Report #$voucherIdFilter"
                refFilter != null -> "Vouchers Report — Paper Ref [$refFilter]"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_RECEIPT || it == TransactionType.INCOME } -> "Receipt & Income Vouchers Report"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.SUPPLIER_PAYMENT || it == TransactionType.EXPENSE } -> "Payment & Expense Vouchers Report"
                requestedTypes == listOf(TransactionType.TRANSFER) -> "Cash Transfer Vouchers Report"
                requestedTypes == listOf(TransactionType.SETTLEMENT) -> "Settlement Vouchers Report"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_NEW_DEBIT || it == TransactionType.SUPPLIER_NEW_CREDIT } -> "Opening Balance & Credit Vouchers Report"
                else -> "Detailed Vouchers & Receipts Register"
            }
        } else {
            when {
                voucherIdFilter != null -> "تقرير تفاصيل السند رقم #$voucherIdFilter"
                refFilter != null -> "تقرير السندات — مرجع ورقي [$refFilter]"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_RECEIPT || it == TransactionType.INCOME } -> "تقرير سندات القبض والإيرادات"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.SUPPLIER_PAYMENT || it == TransactionType.EXPENSE } -> "تقرير سندات الصرف والمدفوعات"
                requestedTypes == listOf(TransactionType.TRANSFER) -> "تقرير سندات التحويل بين الصناديق"
                requestedTypes == listOf(TransactionType.SETTLEMENT) -> "تقرير سندات التسويات"
                requestedTypes.isNotEmpty() && requestedTypes.all { it == TransactionType.CUSTOMER_NEW_DEBIT || it == TransactionType.SUPPLIER_NEW_CREDIT } -> "تقرير سندات الرصيد الافتتاحي والقيد الآجل"
                else -> "تقرير وسجل السندات التفصيلي"
            }
        } + (matchedParty?.let { " — [${it.name}]" } ?: "") + (matchedBox?.let { " — [${it.name}]" } ?: "")

        val filterSummary = buildList {
            dateRange.label?.let { add(it) }
            refFilter?.let { add(if (isEnglish) "Ref: $it" else "مرجع: $it") }
            if (refOnly) add(if (isEnglish) "With Paper Ref Only" else "برقم مرجع ورقي فقط")
            matchedParty?.let { add(if (isEnglish) "Party: ${it.name}" else "الطرف: ${it.name}") }
            matchedBox?.let { add(if (isEnglish) "Box: ${it.name}" else "الصندوق: ${it.name}") }
            intent.category.takeIf { it.isNotBlank() }?.let { add(if (isEnglish) "Category: $it" else "البند: $it") }
            intent.searchKeyword?.takeIf { it.isNotBlank() }?.let { add(if (isEnglish) "Search: $it" else "بحث: $it") }
        }.joinToString(" • ").ifBlank {
            if (requestedTypes.isEmpty()) {
                if (isEnglish) "All voucher types (${filtered.size} vouchers)" else "جميع أنواع السندات (${filtered.size} سند)"
            } else {
                val sep = if (isEnglish) ", " else "، "
                "${requestedTypes.joinToString(sep) { it.displayTitle(isEnglish) }} (${filtered.size})"
            }
        }

        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Voucher #", "Ref #", "Date", "Voucher Type", "Party", "Cash Box", "Category", "Description", "Amount", "Impact")
        } else {
            listOf("#", "رقم السند", "المرجع", "التاريخ", "نوع السند", "الطرف", "الصندوق", "التصنيف", "البيان", "المبلغ", "الأثر")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${filtered.size} vouchers",
                "$refTaggedCount ref",
                "-",
                "-",
                "-",
                "-",
                "-",
                "Net Cash Impact",
                "${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol",
                "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)}"
            )
        } else {
            listOf(
                "الإجمالي",
                "${filtered.size} سند",
                "$refTaggedCount مرجع",
                "-",
                "-",
                "-",
                "-",
                "-",
                "صافي الأثر النقدي",
                "${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol",
                "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)}"
            )
        }

        val visualSeries = filtered.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.amount } }
            .map { (type, list) ->
                val sum = list.sumOf { it.amount }
                ChatReportVisualSeriesPoint(
                    label = type.displayTitle(isEnglish),
                    primaryValue = if (AccountingTaxonomy.isVoucherReceiptType(type)) sum else 0.0,
                    secondaryValue = if (AccountingTaxonomy.isVoucherReceiptType(type)) 0.0 else sum,
                    category = if (isEnglish) "Voucher Types" else "أنواع السندات"
                )
            }

        val payload = ChatReportPayload(
            kind = ChatReportKind.VOUCHERS_REPORT,
            title = title,
            subtitle = filterSummary,
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Vouchers", "${filtered.size}", "Sum ${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol", ReportMetricTone.PRIMARY),
                    ChatReportKpi("Receipts & Inflow", "${fmt.format(receiptsTotal)} $currencySymbol", "${receiptsVouchers.size} vouchers", ReportMetricTone.INCOME),
                    ChatReportKpi("Payments & Expenses", "${fmt.format(paymentsTotal)} $currencySymbol", "${paymentsVouchers.size} vouchers", ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Cash / Other", "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)} $currencySymbol", "Other entries: ${creditAndOtherVouchers.size}", ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي السندات", "${filtered.size} سند", "إجمالي القيم ${fmt.format(receiptsTotal + paymentsTotal + otherTotal)} $currencySymbol", ReportMetricTone.PRIMARY),
                    ChatReportKpi("سندات القبض والوارد", "${fmt.format(receiptsTotal)} $currencySymbol", "${receiptsVouchers.size} سند", ReportMetricTone.INCOME),
                    ChatReportKpi("سندات الصرف والدفع", "${fmt.format(paymentsTotal)} $currencySymbol", "${paymentsVouchers.size} سند", ReportMetricTone.EXPENSE),
                    ChatReportKpi("صافي النقد / القيود الأخرى", "${if (netCashEffect >= 0) "+" else ""}${fmt.format(netCashEffect)} $currencySymbol", "تحويل وآجل: ${creditAndOtherVouchers.size} سند", ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Vouchers Distribution by Type" else "توزيع السندات حسب النوع",
            breakdown = buildTypeBreakdown(filtered, currencySymbol, isEnglish),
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
            visualSeriesTitle = if (isEnglish) "Voucher Volume by Type" else "حجم السندات حسب نوع الحركة",
            visualPrimaryLabel = if (isEnglish) "Receipts & Inflow" else "قبض ووارد",
            visualSecondaryLabel = if (isEnglish) "Payments & Transfers" else "صرف وتحويلات/قيود",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries,
            searchKeyword = intent.searchKeyword,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly,
            sortBy = sortBy
        )

        val reply = buildString {
            append("🧾 **$title**\n")
            if (isEnglish) {
                append("🗓️ Period: $dateLabel | Vouchers: **${filtered.size}**\n")
                append("🟢 Receipt & Inflow Vouchers (${receiptsVouchers.size}): **+${fmt.format(receiptsTotal)} $currencySymbol**\n")
                append("🔴 Payment & Expense Vouchers (${paymentsVouchers.size}): **-${fmt.format(paymentsTotal)} $currencySymbol**\n")
                if (creditAndOtherVouchers.isNotEmpty()) {
                    append("🔄 Transfers, Credit & Settlements (${creditAndOtherVouchers.size}): **${fmt.format(otherTotal)} $currencySymbol**\n")
                }
                if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
                append("\n📑 Tap any voucher row to view/print or export PDF / Excel below.")
            } else {
                append("🗓️ الفترة: $dateLabel | عدد السندات: **${filtered.size}**\n")
                append("🟢 سندات القبض والوارد (${receiptsVouchers.size}): **+${fmt.format(receiptsTotal)} $currencySymbol**\n")
                append("🔴 سندات الصرف والدفع (${paymentsVouchers.size}): **-${fmt.format(paymentsTotal)} $currencySymbol**\n")
                if (creditAndOtherVouchers.isNotEmpty()) {
                    append("🔄 تحويلات وقيود وتسويات (${creditAndOtherVouchers.size}): **${fmt.format(otherTotal)} $currencySymbol**\n")
                }
                if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}\n")
                append("\n📑 اضغط على أي صف سند لاستعراض تفاصيله وطباعته أو تصدير التقرير PDF / Excel.")
            }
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
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<CashBox>,
        currencySymbol: String,
        isEnglish: Boolean
    ): ChatReportExecutionResult {
        val allTx = repository.getAllTransactionsList()
        val matchedParty = intent.partyName?.takeIf { it.isNotBlank() }?.let { findMatchingParty(it, parties) }
        val matchedBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { query ->
            boxes.firstOrNull { it.name.contains(query, ignoreCase = true) }
        }
        val partyMap = parties.associateBy { it.id }
        val boxMap = boxes.associateBy { it.id }

        val refFilter = intent.referenceFilter?.takeIf { it.isNotBlank() }
            ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val refOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(rawInput.lowercase())
        val sortBy = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(rawInput.lowercase())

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
            boxMap = boxMap,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly
        )

        val totalIn = filtered.filter { isCashInflow(it.type) }.sumOf { it.amount }
        val totalOut = filtered.filter { isCashOutflow(it.type) }.sumOf { it.amount }
        val net = totalIn - totalOut

        val highestFirst = sortBy.equals("HIGHEST", ignoreCase = true)
        val oldestFirst = sortBy.equals("OLDEST", ignoreCase = true)
        val tableData = buildLedgerTable(
            txList = filtered,
            partyMap = partyMap,
            boxMap = boxMap,
            currencySymbol = currencySymbol,
            newestFirst = !oldestFirst,
            highestFirst = highestFirst,
            sortBy = sortBy,
            isEnglish = isEnglish
        )

        val filtersDesc = buildList {
            dateRange.label?.let { add(it) }
            refFilter?.let { add(if (isEnglish) "Ref: $it" else "مرجع: $it") }
            if (refOnly) add(if (isEnglish) "With Ref Only" else "برقم مرجع فقط")
            matchedParty?.let { add(if (isEnglish) "Party: ${it.name}" else "الطرف: ${it.name}") }
            matchedBox?.let { add(if (isEnglish) "Box: ${it.name}" else "الصندوق: ${it.name}") }
            intent.category.takeIf { it.isNotBlank() }?.let { add(if (isEnglish) "Category: $it" else "بند: $it") }
            intent.searchKeyword?.takeIf { it.isNotBlank() }?.let { add(if (isEnglish) "Keyword: $it" else "كلمة البحث: $it") }
            intent.minAmount?.let { add(if (isEnglish) "Above ${fmt.format(it)}" else "أكبر من ${fmt.format(it)}") }
            intent.maxAmount?.let { add(if (isEnglish) "Below ${fmt.format(it)}" else "أصغر من ${fmt.format(it)}") }
        }.joinToString(" • ").ifBlank { if (isEnglish) "All Records" else "كافة السجلات" }

        val title = intent.searchKeyword?.takeIf { it.isNotBlank() }?.let {
            if (isEnglish) "Search Results Report: $it" else "تقرير نتائج البحث عن: $it"
        } ?: if (isEnglish) "Custom Ledger Report" else "تقرير العمليات المخصص"
        val highlights = if (filtered.isEmpty()) {
            listOf(
                if (isEnglish) "ℹ️ No records match the current search filters ($filtersDesc)."
                else "ℹ️ لم يتم العثور على عمليات مطابقة لمعايير البحث الحالية ($filtersDesc)."
            )
        } else emptyList()

        val payload = ChatReportPayload(
            kind = ChatReportKind.CUSTOM_LEDGER,
            title = title,
            subtitle = filtersDesc,
            dateRangeLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات",
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Inflow (+)", "${fmt.format(totalIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("Outflow (-)", "${fmt.format(totalOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Balance", "${fmt.format(net)} $currencySymbol", null, ReportMetricTone.PRIMARY),
                    ChatReportKpi("Matching Records", "${filtered.size}", null, ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("الوارد (+)", "${fmt.format(totalIn)} $currencySymbol", null, ReportMetricTone.INCOME),
                    ChatReportKpi("المنصرف (-)", "${fmt.format(totalOut)} $currencySymbol", null, ReportMetricTone.EXPENSE),
                    ChatReportKpi("الصافي", "${fmt.format(net)} $currencySymbol", null, ReportMetricTone.PRIMARY),
                    ChatReportKpi("السجلات المطابقة", "${filtered.size}", null, ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Results by Transaction Type" else "توزيع النتائج حسب نوع الحركة",
            breakdown = buildTypeBreakdown(filtered, currencySymbol, isEnglish),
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
            searchKeyword = intent.searchKeyword,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly,
            sortBy = sortBy
        )

        val reply = if (isEnglish) {
            """
                🔎 **$title**
                📌 Filters: $filtersDesc
                🟢 Inflow (+): **${fmt.format(totalIn)} $currencySymbol**
                🔴 Outflow (-): **${fmt.format(totalOut)} $currencySymbol**
                ⚖️ Net: **${fmt.format(net)} $currencySymbol** (${filtered.size} entries)
            """.trimIndent()
        } else {
            """
                🔎 **$title**
                📌 الفلاتر: $filtersDesc
                🟢 الوارد (+): **${fmt.format(totalIn)} $currencySymbol**
                🔴 الصادر (-): **${fmt.format(totalOut)} $currencySymbol**
                ⚖️ الصافي: **${fmt.format(net)} $currencySymbol** (${filtered.size} عملية)
            """.trimIndent()
        }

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

    private data class ComputedLedgerEntry(
        val row: ChatReportTableRow,
        val amount: Double,
        val referenceNumber: String,
        val timestamp: Long
    )

    private fun buildLedgerTable(
        txList: List<TransactionRecord>,
        partyMap: Map<Long, Party>,
        boxMap: Map<Long, CashBox>,
        currencySymbol: String,
        newestFirst: Boolean = true,
        highestFirst: Boolean = false,
        sortBy: String? = null,
        isEnglish: Boolean = false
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
                    val fromName = tx.cashBoxId?.let { boxMap[it]?.name } ?: if (isEnglish) "Box" else "صندوق"
                    val toName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: if (isEnglish) "Target" else "هدف"
                    "$fromName -> $toName"
                }
                tx.cashBoxId != null -> boxMap[tx.cashBoxId]?.name ?: "-"
                else -> "-"
            }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            val debitCell = if (debit > 0) "${fmt.format(debit)} $txCurr" else if (tx.type == TransactionType.TRANSFER) "${fmt.format(tx.amount)} (${if (isEnglish) "Transfer" else "تحويل"})" else "-"
            val creditCell = if (credit > 0) "${fmt.format(credit)} $txCurr" else "-"

            val row = ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    "#${tx.id}",
                    tx.referenceNumber.ifBlank { "-" },
                    dateTimeFmt.format(Date(tx.timestamp)),
                    tx.type.displayTitle(isEnglish),
                    tx.category.ifBlank { "-" },
                    partyName,
                    boxLabel,
                    tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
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
            )
            ComputedLedgerEntry(row, tx.amount, tx.referenceNumber, tx.timestamp)
        }

        val orderedRows = when {
            sortBy.equals("REFERENCE_ASC", ignoreCase = true) -> computed.sortedWith { a, b ->
                val c = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = true)
                if (c != 0) c else b.timestamp.compareTo(a.timestamp)
            }.map { it.row }
            sortBy.equals("REFERENCE_DESC", ignoreCase = true) -> computed.sortedWith { a, b ->
                val c = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = false)
                if (c != 0) c else b.timestamp.compareTo(a.timestamp)
            }.map { it.row }
            highestFirst || sortBy.equals("HIGHEST", ignoreCase = true) ->
                computed.sortedByDescending { it.amount }.map { it.row }
            newestFirst && !sortBy.equals("OLDEST", ignoreCase = true) ->
                computed.asReversed().map { it.row }
            else -> computed.map { it.row }
        }.take(MAX_STORED_TABLE_ROWS)

        val totalD = chronological.filter { isLedgerDebit(it.type) }.sumOf { it.amount }
        val totalC = chronological.filter { !isLedgerDebit(it.type) && it.type != TransactionType.TRANSFER }.sumOf { it.amount }
        val net = totalD - totalC
        val refCount = chronological.count { it.referenceNumber.isNotBlank() }

        val columns = if (isEnglish) {
            listOf("#", "Voucher", "Ref #", "Date", "Type", "Category", "Party", "Cash Box", "Description", "Debit / In", "Credit / Out", "Cumulative")
        } else {
            listOf("#", "سند", "المرجع", "التاريخ", "النوع", "التصنيف", "الطرف", "الصندوق", "البيان", "مدين / وارد", "دائن / منصرف", "التراكمي")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${txList.size} tx",
                "$refCount ref",
                "-",
                "-",
                "-",
                "-",
                "-",
                "Grand Total",
                "${fmt.format(totalD)} $currencySymbol",
                "${fmt.format(totalC)} $currencySymbol",
                "${fmt.format(net)} $currencySymbol"
            )
        } else {
            listOf(
                "الإجمالي",
                "${txList.size} حركة",
                "$refCount مرجع",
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
        }
        return LedgerTableResult(columns, orderedRows, totalsRow)
    }

    private fun buildTypeBreakdown(
        txList: List<TransactionRecord>,
        currencySymbol: String,
        isEnglish: Boolean = false
    ): List<ChatReportBreakdownItem> {
        val total = txList.sumOf { it.amount }.coerceAtLeast(1.0)
        return txList.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.amount } }
            .map { (type, list) ->
                val sum = list.sumOf { it.amount }
                ChatReportBreakdownItem(
                    label = type.displayTitle(isEnglish),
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
        boxMap: Map<Long, CashBox> = emptyMap(),
        referenceFilter: String? = null,
        hasReferenceOnly: Boolean = false
    ): List<TransactionRecord> {
        val kw = searchKeyword?.trim()?.takeIf { it.isNotBlank() }
        return allTx.filter { tx ->
            val matchesKw = if (kw == null) true else {
                val pName = tx.partyId?.let { partyMap[it]?.name } ?: ""
                val bName = tx.cashBoxId?.let { boxMap[it]?.name } ?: ""
                val tbName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: ""
                tx.description.contains(kw, ignoreCase = true) ||
                    tx.category.contains(kw, ignoreCase = true) ||
                    tx.referenceNumber.contains(kw, ignoreCase = true) ||
                    tx.type.titleAr.contains(kw, ignoreCase = true) ||
                    tx.type.displayTitle(true).contains(kw, ignoreCase = true) ||
                    pName.contains(kw, ignoreCase = true) ||
                    bName.contains(kw, ignoreCase = true) ||
                    tbName.contains(kw, ignoreCase = true) ||
                    "#${tx.id}".contains(kw)
            }
            val matchesRef = (!hasReferenceOnly || tx.referenceNumber.isNotBlank()) &&
                ReferenceNumberUtils.matchesReferenceFilter(tx.referenceNumber, referenceFilter)
            (startMillis == null || tx.timestamp >= startMillis) &&
                (endMillis == null || tx.timestamp <= endMillis) &&
                (partyId == null || tx.partyId == partyId) &&
                (cashBoxId == null || tx.cashBoxId == cashBoxId || tx.targetCashBoxId == cashBoxId) &&
                (category.isNullOrBlank() || tx.category.contains(category, ignoreCase = true) || tx.description.contains(category, ignoreCase = true)) &&
                (minAmount == null || tx.amount >= minAmount) &&
                (maxAmount == null || tx.amount <= maxAmount) &&
                (txType == null || tx.type == txType) &&
                (txTypes == null || txTypes.contains(tx.type)) &&
                matchesKw &&
                matchesRef
        }
    }

    internal fun findMatchingParty(queryOrText: String, parties: List<Party>): Party? {
        val clean = queryOrText.trim()
        if (clean.isBlank() || parties.isEmpty()) return null
        AccountingTaxonomy.findStrictEntityMatch(clean, parties, relaxAlPrefix = true) { it.name }?.let { return it }
        val inText = AccountingTaxonomy.findMatchingNameInText(clean, parties.map { it.name })
        if (inText != null) {
            parties.firstOrNull { it.name == inText }?.let { return it }
        }
        val tokenCount = clean.split(Regex("\\s+")).count { it.isNotBlank() }
        if (tokenCount <= 3) {
            return AccountingTaxonomy.findBestEntityMatch(clean, parties, allowContainerPrefixStrip = false) { it.name }
        }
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
        limit: Int = 12,
        isEnglish: Boolean = false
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
                    partyRole = party.type.displayTitle(isEnglish),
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
