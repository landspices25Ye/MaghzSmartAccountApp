package com.example.search

import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

data class SearchCriteria(
    val rawQuery: String = "",
    val keywords: List<String> = emptyList(),
    val targetTypes: Set<TransactionType>? = null,
    val minAmount: Double? = null,
    val maxAmount: Double? = null,
    val exactAmount: Double? = null,
    val startDate: Long? = null,
    val endDate: Long? = null,
    val matchedPartyIds: Set<Long> = emptySet(),
    val matchedCashBoxIds: Set<Long> = emptySet(),
    val referenceQuery: String? = null,
    val description: String = ""
)

data class SearchSummary(
    val transactions: List<TransactionRecord>,
    val count: Int,
    val totalAmount: Double,
    val totalInflow: Double,
    val totalOutflow: Double,
    val netBalance: Double,
    val matchedCriteriaDescription: String
)

object IntelligentSearchEngine {

    private val dateFormatYmdThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
    private val dateFormatDmyThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH) }
    private val dateFormatYmd: SimpleDateFormat get() = dateFormatYmdThreadLocal.get()!!
    private val dateFormatDmy: SimpleDateFormat get() = dateFormatDmyThreadLocal.get()!!

    private val arabicMonths = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    fun parseSearchQuery(
        query: String,
        parties: List<Party>,
        cashBoxes: List<CashBox>
    ): SearchCriteria {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchCriteria()

        val normalized = normalizeArabicNumbers(trimmed)
        val criteriaKeywords = mutableListOf<String>()
        var targetTypes: MutableSet<TransactionType>? = null
        var minAmount: Double? = null
        var maxAmount: Double? = null
        var exactAmount: Double? = null
        var startDate: Long? = null
        var endDate: Long? = null
        val matchedPartyIds = mutableSetOf<Long>()
        val matchedCashBoxIds = mutableSetOf<Long>()
        val explanations = mutableListOf<String>()
        val referenceQuery = ReferenceNumberUtils.extractReferenceNumber(normalized)
        if (!referenceQuery.isNullOrBlank()) {
            explanations.add("المرجع / Ref: $referenceQuery")
        }

        // 1. Amount comparisons: e.g. "> 500", "أكبر من 500", "< 200", "أقل من 200", "بين 100 و 500"
        val betweenPattern = Pattern.compile("(?:بين|من|between)\\s*(\\d+(?:\\.\\d+)?)\\s*(?:و|إلى|and|-)\\s*(\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE)
        val betweenMatcher = betweenPattern.matcher(normalized)
        if (betweenMatcher.find()) {
            val a = betweenMatcher.group(1)?.toDoubleOrNull() ?: 0.0
            val b = betweenMatcher.group(2)?.toDoubleOrNull() ?: 0.0
            minAmount = minOf(a, b)
            maxAmount = maxOf(a, b)
            explanations.add("المبلغ بين $minAmount و $maxAmount")
        } else {
            val greaterPattern = Pattern.compile("(?:>|أكبر من|أكثر من|above|over|greater than|\\+)\\s*(\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE)
            val greaterMatcher = greaterPattern.matcher(normalized)
            if (greaterMatcher.find()) {
                minAmount = greaterMatcher.group(1)?.toDoubleOrNull()
                explanations.add("> $minAmount")
            }

            val lesserPattern = Pattern.compile("(?:<|أقل من|أصغر من|under|below|less than)\\s*(\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE)
            val lesserMatcher = lesserPattern.matcher(normalized)
            if (lesserMatcher.find()) {
                maxAmount = lesserMatcher.group(1)?.toDoubleOrNull()
                explanations.add("< $maxAmount")
            }
        }

        // 2. Date presets in query
        val nowCal = Calendar.getInstance()
        val lowerPreset = normalized.lowercase()
        if (normalized.contains("اليوم") || lowerPreset.contains("today")) {
            val todayStart = getStartOfDay(nowCal.timeInMillis)
            startDate = todayStart
            endDate = nowCal.timeInMillis
            explanations.add("اليوم / Today")
        } else if (normalized.contains("أمس") || normalized.contains("الامس") || lowerPreset.contains("yesterday")) {
            val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
            startDate = getStartOfDay(yesterdayCal.timeInMillis)
            endDate = getEndOfDay(yesterdayCal.timeInMillis)
            explanations.add("أمس / Yesterday")
        } else if (normalized.contains("هذا الأسبوع") || normalized.contains("هذا الاسبوع") || lowerPreset.contains("this week")) {
            val weekCal = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            }
            startDate = getStartOfDay(weekCal.timeInMillis)
            endDate = nowCal.timeInMillis
            explanations.add("هذا الأسبوع / This Week")
        } else if (normalized.contains("هذا الشهر") || lowerPreset.contains("this month")) {
            val monthCal = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
            }
            startDate = getStartOfDay(monthCal.timeInMillis)
            endDate = nowCal.timeInMillis
            explanations.add("هذا الشهر / This Month")
        } else if (normalized.contains("الشهر الماضي") || lowerPreset.contains("last month")) {
            val lastMonthStart = Calendar.getInstance().apply {
                add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val lastMonthEnd = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.DAY_OF_MONTH, -1)
            }
            startDate = getStartOfDay(lastMonthStart.timeInMillis)
            endDate = getEndOfDay(lastMonthEnd.timeInMillis)
            explanations.add("الشهر الماضي / Last Month")
        } else {
            // Check for Arabic Month names: e.g. "سبتمبر", "أغسطس"
            arabicMonths.forEachIndexed { index, monthName ->
                if (normalized.contains(monthName)) {
                    val mCal = Calendar.getInstance().apply {
                        set(Calendar.MONTH, index)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    val endMCal = Calendar.getInstance().apply {
                        set(Calendar.MONTH, index)
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    }
                    startDate = getStartOfDay(mCal.timeInMillis)
                    endDate = getEndOfDay(endMCal.timeInMillis)
                    explanations.add("شهر $monthName")
                }
            }
        }

        // Check for specific date format (e.g. 2026-09-27 or 27/09/2026)
        val datePattern = Pattern.compile("(\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}/\\d{1,2}/\\d{4})")
        val dateMatcher = datePattern.matcher(normalized)
        if (dateMatcher.find()) {
            val dateStr = dateMatcher.group(1)
            if (!dateStr.isNullOrBlank()) {
                val parsedDate = try {
                    if (dateStr.contains("-")) dateFormatYmd.parse(dateStr)
                    else dateFormatDmy.parse(dateStr)
                } catch (e: Exception) {
                    null
                }
                if (parsedDate != null) {
                    startDate = getStartOfDay(parsedDate.time)
                    endDate = getEndOfDay(parsedDate.time)
                    explanations.add("بتاريخ $dateStr")
                }
            }
        }

        // 3. Category / Type keywords
        val lower = normalized.lowercase()
        if (lower.contains("قبض") || lower.contains("مقبوضات") || lower.contains("استلام") || lower.contains("تحصيل") || lower.contains("receipt")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.CUSTOMER_RECEIPT)
                add(TransactionType.INCOME)
            }
            explanations.add("مقبوضات / Receipts")
        }
        if (lower.contains("صرف") || lower.contains("مدفوعات") || lower.contains("سداد") || lower.contains("payment")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.SUPPLIER_PAYMENT)
                add(TransactionType.EXPENSE)
            }
            explanations.add("مدفوعات / Payments")
        }
        if (lower.contains("مصروف") || lower.contains("مصاريف") || lower.contains("expense")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.EXPENSE)
            }
            explanations.add("مصروفات / Expenses")
        }
        if (lower.contains("إيراد") || lower.contains("دخل") || lower.contains("income") || lower.contains("revenue")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.INCOME)
            }
            explanations.add("إيرادات / Income")
        }
        if (lower.contains("رصيد افتتاحي") || lower.contains("افتتاحي") || lower.contains("opening balance")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.CUSTOMER_NEW_DEBIT)
                add(TransactionType.SUPPLIER_NEW_CREDIT)
            }
            explanations.add("رصيد افتتاحي / Opening Balance")
        }
        if (lower.contains("دين") || lower.contains("آجل") || lower.contains("سلف") || lower.contains("credit") || lower.contains("debt")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.CUSTOMER_NEW_DEBIT)
                add(TransactionType.SUPPLIER_NEW_CREDIT)
            }
            explanations.add("ديون وافتتاحي / Credit")
        }
        if (lower.contains("مبيعات") || lower.contains("بيع") || lower.contains("فاتورة بيع") || lower.contains("sale")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.PRODUCT_SALE)
            }
            explanations.add("فواتير المبيعات / Sales")
        }
        if (lower.contains("مشتريات") || lower.contains("شراء") || lower.contains("توريد") || lower.contains("فاتورة شراء") || lower.contains("purchase")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.PRODUCT_PURCHASE)
            }
            explanations.add("فواتير المشتريات / Purchases")
        }
        if (lower.contains("تحويل") || lower.contains("transfer")) {
            targetTypes = (targetTypes ?: mutableSetOf()).apply {
                add(TransactionType.TRANSFER)
            }
            explanations.add("تحويلات / Transfers")
        }

        // 4. Exact amount if simply a number with no comparator (and not extracted as referenceNumber)
        if (minAmount == null && maxAmount == null && referenceQuery == null) {
            val singleNumberPattern = Pattern.compile("(?:^|\\s)(\\d+(?:\\.\\d+)?)(?:\\s|$)")
            val numMatcher = singleNumberPattern.matcher(normalized)
            if (numMatcher.find()) {
                val num = numMatcher.group(1)?.toDoubleOrNull()
                // Only consider exact amount if it doesn't look like a year
                if (num != null && (num < 1900 || num > 2100)) {
                    exactAmount = num
                    explanations.add("المبلغ: $exactAmount")
                }
            }
        }

        // 5. Match with Parties (Customers / Suppliers)
        parties.forEach { party ->
            if (normalized.contains(party.name, ignoreCase = true) ||
                (party.phone.isNotBlank() && normalized.contains(party.phone))
            ) {
                matchedPartyIds.add(party.id)
                explanations.add(party.name)
            }
        }

        // 6. Match with Cash Boxes
        cashBoxes.forEach { box ->
            if (normalized.contains(box.name, ignoreCase = true)) {
                matchedCashBoxIds.add(box.id)
                explanations.add(box.name)
            }
        }

        // 7. General remaining keywords (words not absorbed by special tokens)
        val stopWords = setOf(
            "في", "من", "إلى", "على", "عن", "مع", "أو", "و", "اليوم", "أمس", "الامس",
            "هذا", "الأسبوع", "الاسبوع", "الشهر", "الماضي", "ريال", "ر.س", "دين",
            "قبض", "صرف", "مصروف", "إيراد", "تحويل", "أكبر", "أقل", "أصغر", "أكثر",
            "بين", "سداد", "دفعة", "مبيعات", "بيع", "مشتريات", "شراء", "توريد",
            "رصيد", "افتتاحي", "سند", "زبون", "عميل", "مورد",
            "مرجع", "المرجع", "رقم", "in", "from", "to", "with", "today", "yesterday",
            "this", "week", "month", "last", "receipt", "payment", "expense", "income",
            "transfer", "sale", "purchase", "ref", "reference", "no", "number", "credit", "debt", "opening", "balance"
        )
        val refLower = referenceQuery?.lowercase()
        val tokens = normalized.split(Regex("[\\s,،]+")).filter { token ->
            val tLower = token.lowercase()
            token.length > 1 &&
                !stopWords.contains(tLower) &&
                tLower != refLower &&
                !token.matches(Regex("\\d+(\\.\\d+)?"))
        }
        criteriaKeywords.addAll(tokens)

        return SearchCriteria(
            rawQuery = query,
            keywords = criteriaKeywords,
            targetTypes = targetTypes,
            minAmount = minAmount,
            maxAmount = maxAmount,
            exactAmount = exactAmount,
            startDate = startDate,
            endDate = endDate,
            matchedPartyIds = matchedPartyIds,
            matchedCashBoxIds = matchedCashBoxIds,
            referenceQuery = referenceQuery,
            description = explanations.joinToString(" • ")
        )
    }

    fun executeSearch(
        query: String,
        transactions: List<TransactionRecord>,
        parties: List<Party>,
        cashBoxes: List<CashBox>
    ): SearchSummary {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return calculateSummary(transactions, "جميع العمليات المسجلة")
        }

        val criteria = parseSearchQuery(trimmed, parties, cashBoxes)
        val partyMap = parties.associateBy { it.id }
        val boxMap = cashBoxes.associateBy { it.id }

        val filtered = transactions.filter { tx ->
            // Check Date Range
            if (criteria.startDate != null && tx.timestamp < criteria.startDate) return@filter false
            if (criteria.endDate != null && tx.timestamp > criteria.endDate) return@filter false

            // Check Transaction Type
            if (criteria.targetTypes != null && !criteria.targetTypes.contains(tx.type)) {
                return@filter false
            }

            // Check Reference Query if explicitly parsed
            if (!criteria.referenceQuery.isNullOrBlank()) {
                if (!ReferenceNumberUtils.matchesReferenceFilter(tx.referenceNumber, criteria.referenceQuery)) {
                    return@filter false
                }
            }

            // Check Amount comparisons
            if (criteria.minAmount != null && tx.amount < criteria.minAmount) return@filter false
            if (criteria.maxAmount != null && tx.amount > criteria.maxAmount) return@filter false
            if (criteria.exactAmount != null) {
                val isExact = Math.abs(tx.amount - criteria.exactAmount) < 0.01
                val matchesPartially = tx.amount.toString().contains(criteria.exactAmount.toString())
                val matchesRef = ReferenceNumberUtils.matchesReferenceFilter(tx.referenceNumber, criteria.exactAmount.toLong().toString())
                if (!isExact && !matchesPartially && !matchesRef) return@filter false
            }

            // Check Party match if party was specifically identified
            if (criteria.matchedPartyIds.isNotEmpty()) {
                val matchesParty = tx.partyId != null && criteria.matchedPartyIds.contains(tx.partyId)
                if (!matchesParty) return@filter false
            }

            // Check Cash Box match if box was specifically identified
            if (criteria.matchedCashBoxIds.isNotEmpty()) {
                val matchesBox = (tx.cashBoxId != null && criteria.matchedCashBoxIds.contains(tx.cashBoxId)) ||
                        (tx.targetCashBoxId != null && criteria.matchedCashBoxIds.contains(tx.targetCashBoxId))
                if (!matchesBox) return@filter false
            }

            // Check Keywords against description, party name, cashbox name, referenceNumber
            if (criteria.keywords.isNotEmpty()) {
                val partyName = tx.partyId?.let { partyMap[it]?.name } ?: ""
                val boxName = tx.cashBoxId?.let { boxMap[it]?.name } ?: ""
                val textToSearch = "${tx.description} ${tx.referenceNumber} $partyName $boxName ${tx.type.titleAr}".lowercase()

                val matchesAllKeywords = criteria.keywords.all { kw ->
                    textToSearch.contains(kw.lowercase())
                }
                if (!matchesAllKeywords) return@filter false
            }

            true
        }

        val desc = if (criteria.description.isNotBlank()) criteria.description else "نتائج البحث عن: \"$query\""
        return calculateSummary(filtered, desc)
    }

    private fun calculateSummary(list: List<TransactionRecord>, desc: String): SearchSummary {
        var total = 0.0
        var inflow = 0.0
        var outflow = 0.0

        list.forEach { tx ->
            total += tx.amount
            when (tx.type) {
                TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> inflow += tx.amount
                TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> outflow += tx.amount
                else -> {}
            }
        }

        return SearchSummary(
            transactions = list,
            count = list.size,
            totalAmount = total,
            totalInflow = inflow,
            totalOutflow = outflow,
            netBalance = inflow - outflow,
            matchedCriteriaDescription = desc
        )
    }

    private fun normalizeArabicNumbers(text: String): String {
        return text
            .replace('٠', '0')
            .replace('١', '1')
            .replace('٢', '2')
            .replace('٣', '3')
            .replace('٤', '4')
            .replace('٥', '5')
            .replace('٦', '6')
            .replace('٧', '7')
            .replace('٨', '8')
            .replace('٩', '9')
    }

    private fun getStartOfDay(timeMillis: Long): Long {
        return Calendar.getInstance().apply {
            this.timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun getEndOfDay(timeMillis: Long): Long {
        return Calendar.getInstance().apply {
            this.timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
}
