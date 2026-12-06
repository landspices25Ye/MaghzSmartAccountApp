package com.example.ai

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ExtractedDateResult(
    val timestampMillis: Long?,
    val formattedLabel: String?,
    val strippedText: String
)

data class ExtractedDateRange(
    val startMillis: Long?,
    val endMillis: Long?,
    val label: String?,
    val strippedText: String
)

data class TabularRowParseResult(
    val entityName: String,
    val balance: Double,
    val balanceRaw: String,
    val dateMillis: Long?,
    val dateLabel: String?,
    val explicitCommandText: String,
    val phone: String? = null,
    val extraColumnsText: String? = null
)

/**
 * Deterministic, anti-hallucination date & tabular-row parser for Arabic/English accounting commands.
 * - Extracts explicit dates (dd-MM-yyyy, dd/MM/yyyy, yyyy-MM-dd, Arabic month names) and relative dates (أمس، أول أمس، قبل X أيام).
 * - Cleanly strips matched date tokens from textForExtraction so numeric amount/quantity extractors never pick up day/month/year numbers.
 * - Defaults to null timestamp when no date is given, allowing the execution engine to apply live device time (System.currentTimeMillis()).
 */
object ArabicDateParser {

    private const val DIGITS = "[0-9٠-٩]"

    private val GREGORIAN_MONTHS = mapOf(
        "يناير" to 1, "كانون الثاني" to 1, "january" to 1, "jan" to 1,
        "فبراير" to 2, "شباط" to 2, "february" to 2, "feb" to 2,
        "مارس" to 3, "آذار" to 3, "اذار" to 3, "march" to 3, "mar" to 3,
        "أبريل" to 4, "ابريل" to 4, "نيسان" to 4, "april" to 4, "apr" to 4,
        "مايو" to 5, "أيار" to 5, "ايار" to 5, "may" to 5,
        "يونيو" to 6, "حزيران" to 6, "june" to 6, "jun" to 6,
        "يوليو" to 7, "تموز" to 7, "july" to 7, "jul" to 7,
        "أغسطس" to 8, "اغسطس" to 8, "آب" to 8, "اب" to 8, "august" to 8, "aug" to 8,
        "سبتمبر" to 9, "أيلول" to 9, "ايلول" to 9, "september" to 9, "sep" to 9, "sept" to 9,
        "أكتوبر" to 10, "اكتوبر" to 10, "تشرين الأول" to 10, "تشرين الاول" to 10, "october" to 10, "oct" to 10,
        "نوفمبر" to 11, "تشرين الثاني" to 11, "november" to 11, "nov" to 11,
        "ديسمبر" to 12, "كانون الأول" to 12, "كانون الاول" to 12, "december" to 12, "dec" to 12
    )

    // Matches yyyy-MM-dd / yyyy/MM/dd / yyyy.MM.dd with optional Arabic date preposition
    private val YMD_REGEX = Regex(
        """(?:(?:في\s+تاريخ|بتاريخ|تاريخ|ليوم|يوم)\s*[:：]?\s*)?(?<!$DIGITS)($DIGITS{4})\s*[-/\.]\s*($DIGITS{1,2})\s*[-/\.]\s*($DIGITS{1,2})(?!$DIGITS)"""
    )

    // Matches dd-MM-yyyy / dd/MM/yyyy / dd.MM.yyyy with optional Arabic date preposition
    private val DMY_REGEX = Regex(
        """(?:(?:في\s+تاريخ|بتاريخ|تاريخ|ليوم|يوم)\s*[:：]?\s*)?(?<!$DIGITS)($DIGITS{1,2})\s*[-/\.]\s*($DIGITS{1,2})\s*[-/\.]\s*($DIGITS{4})(?!$DIGITS)"""
    )

    fun normalizeDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(
                when (ch) {
                    in '٠'..'٩' -> ('0' + (ch - '٠'))
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    fun formatDateLabel(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH)
        return fmt.format(Date(timestampMillis))
    }

    fun formatIsoDate(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        return fmt.format(Date(timestampMillis))
    }

    fun extractDateInfo(
        input: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ExtractedDateResult {
        if (input.isBlank()) return ExtractedDateResult(null, null, input)
        val norm = normalizeDigits(input)

        // 1. Check YYYY-MM-DD
        YMD_REGEX.find(norm)?.let { match ->
            val year = match.groupValues[1].toIntOrNull()
            val month = match.groupValues[2].toIntOrNull()
            val day = match.groupValues[3].toIntOrNull()
            val millis = buildValidatedDateMillis(year, month, day, nowMillis)
            if (millis != null) {
                val stripped = removeMatchCleanly(input, match.range)
                return ExtractedDateResult(millis, formatDateLabel(millis), stripped)
            }
        }

        // 2. Check DD-MM-YYYY
        DMY_REGEX.find(norm)?.let { match ->
            val first = match.groupValues[1].toIntOrNull()
            val second = match.groupValues[2].toIntOrNull()
            val year = match.groupValues[3].toIntOrNull()
            // In Arabic convention, first=day second=month; if second > 12 and first <= 12, handle MM-dd-yyyy gracefully
            val (day, month) = if (second != null && first != null && second > 12 && first in 1..12) {
                second to first
            } else {
                first to second
            }
            val millis = buildValidatedDateMillis(year, month, day, nowMillis)
            if (millis != null) {
                val stripped = removeMatchCleanly(input, match.range)
                return ExtractedDateResult(millis, formatDateLabel(millis), stripped)
            }
        }

        // 3. Check Arabic / English month names: e.g. "بتاريخ 15 أغسطس 2026" or "27 يناير 2026"
        val monthNamesPattern = GREGORIAN_MONTHS.keys
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        val namedMonthRegex = Regex(
            """(?:(?:في\s+تاريخ|بتاريخ|تاريخ|ليوم|يوم)\s*[:：]?\s*)?(?<!\d)(\d{1,2})\s+($monthNamesPattern)(?:\s+(\d{4}))?(?!\d)""",
            RegexOption.IGNORE_CASE
        )
        namedMonthRegex.find(norm)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val monthName = match.groupValues[2].lowercase().trim()
            val month = GREGORIAN_MONTHS[monthName]
            val currentCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val year = match.groupValues[3].toIntOrNull() ?: currentCal.get(Calendar.YEAR)
            val millis = buildValidatedDateMillis(year, month, day, nowMillis)
            if (millis != null) {
                val stripped = removeMatchCleanly(input, match.range)
                return ExtractedDateResult(millis, formatDateLabel(millis), stripped)
            }
        }

        // 4. Relative Arabic & English dates (do not touch query phrases like "تقرير اليوم")
        val twoDaysRegex = Regex("""(?:(?:في\s+تاريخ|بتاريخ|تاريخ|يوم)\s+)?(?:أول أمس|اول امس|أول امس|قبل يومين|day before yesterday)""", RegexOption.IGNORE_CASE)
        twoDaysRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -2)
            }
            val millis = cal.timeInMillis
            return ExtractedDateResult(millis, formatDateLabel(millis), removeMatchCleanly(input, match.range))
        }

        val nDaysRegex = Regex("""(?:(?:في\s+تاريخ|بتاريخ|تاريخ)\s+)?قبل\s+(\d+)\s+(?:أيام|ايام|يوم)""")
        nDaysRegex.find(norm)?.let { match ->
            val daysAgo = match.groupValues[1].toIntOrNull()?.coerceIn(1, 3650)
            if (daysAgo != null) {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    add(Calendar.DAY_OF_YEAR, -daysAgo)
                }
                val millis = cal.timeInMillis
                return ExtractedDateResult(millis, formatDateLabel(millis), removeMatchCleanly(input, match.range))
            }
        }

        val weekAgoRegex = Regex("""(?:(?:في\s+تاريخ|بتاريخ|تاريخ)\s+)?(?:قبل أسبوع|قبل اسبوع|الأسبوع الماضي|الاسبوع الماضي|last week)""", RegexOption.IGNORE_CASE)
        weekAgoRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -7)
            }
            val millis = cal.timeInMillis
            return ExtractedDateResult(millis, formatDateLabel(millis), removeMatchCleanly(input, match.range))
        }

        val monthAgoRegex = Regex("""(?:(?:في\s+تاريخ|بتاريخ|تاريخ)\s+)?(?:قبل شهر|الشهر الماضي|last month)""", RegexOption.IGNORE_CASE)
        monthAgoRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.MONTH, -1)
            }
            val millis = cal.timeInMillis
            return ExtractedDateResult(millis, formatDateLabel(millis), removeMatchCleanly(input, match.range))
        }

        val yesterdayRegex = Regex("""(?:(?:في\s+تاريخ|بتاريخ|تاريخ|يوم)\s+)?(?<![\p{L}])(?:أمس|امس|البارحة|yesterday)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        yesterdayRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -1)
            }
            val millis = cal.timeInMillis
            return ExtractedDateResult(millis, formatDateLabel(millis), removeMatchCleanly(input, match.range))
        }

        val explicitTodayRegex = Regex("""(?:في\s+تاريخ|بتاريخ|تاريخ)\s+(?:اليوم|today)""", RegexOption.IGNORE_CASE)
        explicitTodayRegex.find(norm)?.let { match ->
            return ExtractedDateResult(nowMillis, formatDateLabel(nowMillis), removeMatchCleanly(input, match.range))
        }

        return ExtractedDateResult(null, null, input)
    }

    /**
     * Parses a date string returned by Gemini (primarily YYYY-MM-DD, with dd-MM-yyyy fallback).
     */
    fun parseIsoDate(
        rawDate: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, String>? {
        val clean = rawDate?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: return null
        val extracted = extractDateInfo(clean, nowMillis)
        if (extracted.timestampMillis != null && extracted.formattedLabel != null) {
            return extracted.timestampMillis to extracted.formattedLabel
        }
        return null
    }

    fun startOfDayMillis(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDayMillis(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun extractDateRange(
        input: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ExtractedDateRange {
        if (input.isBlank()) return ExtractedDateRange(null, null, null, input)
        val norm = normalizeDigits(input)

        // 1. Explicit dual range: "من <date1> إلى/الى/حتى <date2>"
        val betweenRegex = Regex(
            """من\s+(?:تاريخ\s+)?(.+?)\s+(?:إلى|الى|إلي|الي|حتى|to|-)\s+(?:تاريخ\s+)?(.+?)(?=\s+(?:للعميل|للمورد|في|على|فوق|تحت|أكبر|أقل|من|$)|$)""",
            RegexOption.IGNORE_CASE
        )
        betweenRegex.find(norm)?.let { match ->
            val leftPart = match.groupValues[1].trim()
            val rightPart = match.groupValues[2].trim()
            val leftDate = resolveFlexibleBoundDate(leftPart, nowMillis)
            val rightDate = resolveFlexibleBoundDate(rightPart, nowMillis)
            if (leftDate != null && rightDate != null) {
                val start = startOfDayMillis(minOf(leftDate, rightDate))
                val end = endOfDayMillis(maxOf(leftDate, rightDate))
                val label = "من ${formatDateLabel(start)} إلى ${formatDateLabel(end)}"
                return ExtractedDateRange(start, end, label, removeMatchCleanly(input, match.range))
            }
        }

        // 2. Last N days / weeks / months: "آخر 7 أيام", "خلال 30 يوم", "آخر شهرين"
        val lastNRegex = Regex(
            """(?:خلال|في\s+آخر|آخر|اخر|last)\s+(\d+)\s+(أيام|ايام|يوم|أسابيع|اسابيع|أسبوع|اسبوع|أشهر|اشهر|شهور|شهر|days|day|weeks|week|months|month)""",
            RegexOption.IGNORE_CASE
        )
        lastNRegex.find(norm)?.let { match ->
            val n = match.groupValues[1].toIntOrNull()?.coerceIn(1, 3650)
            val unit = match.groupValues[2].lowercase()
            if (n != null) {
                val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
                val labelAr = when {
                    unit.contains("أسبوع") || unit.contains("اسبوع") || unit.contains("أسابيع") || unit.contains("اسابيع") || unit.contains("week") -> {
                        cal.add(Calendar.DAY_OF_YEAR, -(n * 7 - 1))
                        "آخر $n أسابيع"
                    }
                    unit.contains("شهر") || unit.contains("أشهر") || unit.contains("اشهر") || unit.contains("month") -> {
                        cal.add(Calendar.MONTH, -n)
                        "آخر $n أشهر"
                    }
                    else -> {
                        cal.add(Calendar.DAY_OF_YEAR, -(n - 1))
                        "آخر $n أيام"
                    }
                }
                val start = startOfDayMillis(cal.timeInMillis)
                val end = endOfDayMillis(nowMillis)
                return ExtractedDateRange(start, end, labelAr, removeMatchCleanly(input, match.range))
            }
        }

        // 3. Presets: Yesterday / Day before yesterday / Today
        val twoDaysRegex = Regex("""(?<![\p{L}])(?:أول أمس|اول امس|أول امس|day before yesterday)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        twoDaysRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -2)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            val end = endOfDayMillis(cal.timeInMillis)
            return ExtractedDateRange(start, end, "أول أمس (${formatDateLabel(start)})", removeMatchCleanly(input, match.range))
        }

        val yesterdayRegex = Regex("""(?<![\p{L}])(?:أمس|امس|البارحة|yesterday)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        yesterdayRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -1)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            val end = endOfDayMillis(cal.timeInMillis)
            return ExtractedDateRange(start, end, "أمس (${formatDateLabel(start)})", removeMatchCleanly(input, match.range))
        }

        val todayRegex = Regex("""(?<![\p{L}])(?:اليوم|اليومية|today|daily)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        todayRegex.find(norm)?.let { match ->
            val start = startOfDayMillis(nowMillis)
            val end = endOfDayMillis(nowMillis)
            return ExtractedDateRange(start, end, "اليوم (${formatDateLabel(start)})", removeMatchCleanly(input, match.range))
        }

        // 4. Week presets (Saturday-based Arabic business week)
        val lastWeekRegex = Regex("""(?:الأسبوع الماضي|الاسبوع الماضي|الأسبوع السابق|الاسبوع السابق|last week)""", RegexOption.IGNORE_CASE)
        lastWeekRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val daysSinceSaturday = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
            cal.add(Calendar.DAY_OF_YEAR, -(daysSinceSaturday + 7))
            val start = startOfDayMillis(cal.timeInMillis)
            cal.add(Calendar.DAY_OF_YEAR, 6)
            val end = endOfDayMillis(cal.timeInMillis)
            return ExtractedDateRange(start, end, "الأسبوع الماضي", removeMatchCleanly(input, match.range))
        }

        val thisWeekRegex = Regex("""(?:هذا الأسبوع|هذا الاسبوع|الأسبوع الحالي|الاسبوع الحالي|خلال الأسبوع|خلال الاسبوع|this week)""", RegexOption.IGNORE_CASE)
        thisWeekRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val daysSinceSaturday = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
            cal.add(Calendar.DAY_OF_YEAR, -daysSinceSaturday)
            val start = startOfDayMillis(cal.timeInMillis)
            val end = endOfDayMillis(nowMillis)
            return ExtractedDateRange(start, end, "هذا الأسبوع", removeMatchCleanly(input, match.range))
        }

        // 5. Month & Year presets
        val lastMonthRegex = Regex("""(?:الشهر الماضي|الشهر السابق|الشهر الفائت|الشهر الي فات|الشهر اللي فات|last month)""", RegexOption.IGNORE_CASE)
        lastMonthRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
            val end = endOfDayMillis(cal.timeInMillis)
            return ExtractedDateRange(start, end, "الشهر الماضي", removeMatchCleanly(input, match.range))
        }

        val thisMonthRegex = Regex("""(?:هذا الشهر|الشهر الحالي|الشهر الجاري|خلال الشهر|تقرير الشهر|مصروفات الشهر|مبيعات الشهر|this month)""", RegexOption.IGNORE_CASE)
        thisMonthRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            val end = endOfDayMillis(nowMillis)
            return ExtractedDateRange(start, end, "هذا الشهر", removeMatchCleanly(input, match.range))
        }

        val lastYearRegex = Regex("""(?:السنة الماضية|العام الماضي|السنة السابقة|العام السابق|last year)""", RegexOption.IGNORE_CASE)
        lastYearRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.YEAR, -1)
                set(Calendar.MONTH, Calendar.JANUARY)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            cal.set(Calendar.MONTH, Calendar.DECEMBER)
            cal.set(Calendar.DAY_OF_MONTH, 31)
            val end = endOfDayMillis(cal.timeInMillis)
            return ExtractedDateRange(start, end, "العام الماضي (${cal.get(Calendar.YEAR)})", removeMatchCleanly(input, match.range))
        }

        val thisYearRegex = Regex("""(?:هذه السنة|هذا العام|السنة الحالية|العام الحالي|خلال العام|خلال السنة|this year)""", RegexOption.IGNORE_CASE)
        thisYearRegex.find(norm)?.let { match ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.MONTH, Calendar.JANUARY)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val start = startOfDayMillis(cal.timeInMillis)
            val end = endOfDayMillis(nowMillis)
            return ExtractedDateRange(start, end, "هذا العام (${cal.get(Calendar.YEAR)})", removeMatchCleanly(input, match.range))
        }

        // 6. Named or numeric month: "شهر أغسطس 2026" or "شهر 8"
        val monthNamesPattern = GREGORIAN_MONTHS.keys
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        val namedMonthOnlyRegex = Regex(
            """(?:شهر|خلال|في)\s+($monthNamesPattern)(?:\s+(\d{4}))?""",
            RegexOption.IGNORE_CASE
        )
        namedMonthOnlyRegex.find(norm)?.let { match ->
            val monthName = match.groupValues[1].lowercase().trim()
            val monthNum = GREGORIAN_MONTHS[monthName]
            if (monthNum != null) {
                val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
                val year = match.groupValues[2].toIntOrNull() ?: nowCal.get(Calendar.YEAR)
                val cal = Calendar.getInstance().apply {
                    isLenient = false
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, monthNum - 1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val start = startOfDayMillis(cal.timeInMillis)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = endOfDayMillis(cal.timeInMillis)
                return ExtractedDateRange(start, end, "شهر ${match.groupValues[1]} $year", removeMatchCleanly(input, match.range))
            }
        }

        val numericMonthRegex = Regex("""شهر\s+(\d{1,2})(?:\s+(\d{4}))?""")
        numericMonthRegex.find(norm)?.let { match ->
            val monthNum = match.groupValues[1].toIntOrNull()
            if (monthNum != null && monthNum in 1..12) {
                val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
                val year = match.groupValues[2].toIntOrNull() ?: nowCal.get(Calendar.YEAR)
                val cal = Calendar.getInstance().apply {
                    isLenient = false
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, monthNum - 1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val start = startOfDayMillis(cal.timeInMillis)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = endOfDayMillis(cal.timeInMillis)
                return ExtractedDateRange(start, end, "شهر $monthNum/$year", removeMatchCleanly(input, match.range))
            }
        }

        // 7. Single explicit date
        val singleDate = extractDateInfo(input, nowMillis)
        if (singleDate.timestampMillis != null && singleDate.formattedLabel != null) {
            val start = startOfDayMillis(singleDate.timestampMillis)
            val end = endOfDayMillis(singleDate.timestampMillis)
            return ExtractedDateRange(start, end, "يوم ${singleDate.formattedLabel}", singleDate.strippedText)
        }

        return ExtractedDateRange(null, null, null, input)
    }

    private fun resolveFlexibleBoundDate(token: String, nowMillis: Long): Long? {
        val clean = normalizeDigits(token).trim()
        if (clean.equals("اليوم", ignoreCase = true) || clean.equals("today", ignoreCase = true)) {
            return nowMillis
        }
        return extractDateInfo(clean, nowMillis).timestampMillis
    }

    /**
     * Parses tabular entity rows like:
     *   "العميل 1    56644    27-8-2026"
     *   "شركة النور التجارية رقم 2   12500.50   15/08/2026"
     *   "أحمد علي   500"
     * Preserves embedded digits inside the entity name (e.g. "العميل 1") and preserves dates cleanly.
     */
    fun parseTabularEntityRow(
        rawRow: String,
        roleLabel: String,
        nowMillis: Long = System.currentTimeMillis()
    ): TabularRowParseResult? {
        var trimmed = rawRow.trim()
        if (trimmed.isBlank()) return null

        // Ignore Markdown separator rows like |---|---|---| or ---
        if (trimmed.matches(Regex("""^[\s|\-:+=]+$"""))) return null

        var dateInfo = ExtractedDateResult(null, null, trimmed)
        val rawCells = when {
            trimmed.contains("|") -> trimmed.trim('|', ' ')
                .split('|')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            Regex("""\t+|\s{2,}""").containsMatchIn(trimmed) -> trimmed.split(Regex("""\t+|\s{2,}"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            else -> emptyList()
        }

        val columns = if (rawCells.size >= 2) {
            rawCells.mapNotNull { cell ->
                val cellDate = extractDateInfo(cell, nowMillis)
                if (cellDate.timestampMillis != null && dateInfo.timestampMillis == null) {
                    dateInfo = cellDate
                }
                val cleanedCell = cellDate.strippedText
                    .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|دولار|SAR|USD|YER|EGP|AED)\b""", RegexOption.IGNORE_CASE), " ")
                    .replace("$", " ")
                    .trim()
                cleanedCell.takeIf { it.isNotBlank() }
            }
        } else {
            dateInfo = extractDateInfo(trimmed, nowMillis)
            val withoutDateSingle = dateInfo.strippedText
                .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|دولار|SAR|USD|YER|EGP|AED)\b""", RegexOption.IGNORE_CASE), " ")
                .replace("$", " ")
                .trim()
            listOf(withoutDateSingle).filter { it.isNotBlank() }
        }

        val withoutDate = dateInfo.strippedText
            .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|دولار|SAR|USD|YER|EGP|AED)\b""", RegexOption.IGNORE_CASE), " ")
            .replace("$", " ")
            .trim()

        var entityName = ""
        var balanceRaw = ""
        var balance = 0.0
        var phone: String? = null
        val extraParts = mutableListOf<String>()

        fun looksLikePhoneColumn(col: String, otherNumericCount: Int): Boolean {
            val cleaned = normalizeDigits(col).replace(Regex("""[\s\-()]"""), "")
            if (cleaned.startsWith("+") || cleaned.startsWith("00")) {
                return cleaned.trimStart('+').all { it.isDigit() } && cleaned.length >= 8
            }
            if (!cleaned.matches(Regex("""^\d{7,14}$"""))) return false
            if (cleaned.startsWith("0") && cleaned.length in 8..12) return true
            if ((cleaned.startsWith("966") || cleaned.startsWith("967") || cleaned.startsWith("971") || cleaned.startsWith("20")) && cleaned.length in 9..14) return true
            // When another numeric column exists (e.g. balance=5000 alongside phone=777112233), treat 8-12 digit integer starting with 7/5/3/1 as phone
            return otherNumericCount > 1 && cleaned.length in 8..12 && (cleaned.startsWith("7") || cleaned.startsWith("5"))
        }

        if (columns.size >= 2) {
            val numericIndices = columns.indices.filter { idx ->
                idx > 0 && normalizeDigits(columns[idx]).replace(",", "").matches(Regex("""^-?\d+(?:\.\d+)?$"""))
            }
            val balanceCandidates = numericIndices.filter { idx ->
                !looksLikePhoneColumn(columns[idx], numericIndices.size)
            }
            val numericColIdx = balanceCandidates.lastOrNull() ?: numericIndices.firstOrNull() ?: -1
            if (numericColIdx > 0) {
                balanceRaw = normalizeDigits(columns[numericColIdx]).replace(",", "")
                balance = balanceRaw.toDoubleOrNull() ?: 0.0
                entityName = columns.subList(0, numericColIdx)
                    .filterIndexed { i, col ->
                        if (i > 0 && looksLikePhoneColumn(col, numericIndices.size)) {
                            phone = normalizeDigits(col).replace(Regex("""[\s\-()]"""), "")
                            false
                        } else true
                    }
                    .joinToString(" ")
                    .trim()

                if (numericColIdx + 1 < columns.size) {
                    for (col in columns.subList(numericColIdx + 1, columns.size)) {
                        val normCol = normalizeDigits(col).trim()
                        val phoneMatch = Regex("""(?:\+?\d{1,4}[\-\s]?)?\d{7,14}""").find(normCol)
                        if (phone == null && phoneMatch != null && normCol.replace(phoneMatch.value, "").replace(Regex("""(?:هاتف|جوال|رقم|تواصل|phone|tel|:)""", RegexOption.IGNORE_CASE), "").isBlank()) {
                            phone = phoneMatch.value.replace(Regex("""[\s\-]"""), "")
                        } else {
                            if (phone == null && phoneMatch != null) {
                                phone = phoneMatch.value.replace(Regex("""[\s\-]"""), "")
                                val rem = normCol.replace(phoneMatch.value, "").trim()
                                if (rem.isNotBlank()) extraParts.add(rem)
                            } else if (col.isNotBlank()) {
                                extraParts.add(col.trim())
                            }
                        }
                    }
                }
            }
        }

        // Single-spaced fallback: take the LAST standalone number token as balance, keeping everything before it as verbatim name
        if (entityName.isBlank()) {
            val normWithoutDate = normalizeDigits(withoutDate)
            val allNumMatches = Regex("""(?<!\S)-?\d+(?:[.,]\d+)?(?!\S)""").findAll(normWithoutDate).toList()
            if (allNumMatches.isNotEmpty()) {
                val lastMatch = allNumMatches.last()
                balanceRaw = lastMatch.value.replace(",", "")
                balance = balanceRaw.toDoubleOrNull() ?: 0.0
                val beforeNum = withoutDate.substring(0, lastMatch.range.first).trim()
                val afterNum = withoutDate.substring((lastMatch.range.last + 1).coerceAtMost(withoutDate.length)).trim()
                entityName = beforeNum.ifBlank { afterNum }
                if (beforeNum.isNotBlank() && afterNum.isNotBlank()) {
                    extraParts.add(afterNum)
                }
            }
        }

        if (entityName.isBlank() || balanceRaw.isBlank()) return null

        val extraColumnsText = extraParts
            .map { it.trim().trim(':', '-', '،', '|') }
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .takeIf { it.isNotBlank() }

        val phoneSuffix = phone?.let { " برقمه $it" } ?: ""
        val dateSuffix = dateInfo.formattedLabel?.let { " بتاريخ $it" } ?: ""
        val extraSuffix = extraColumnsText?.let { " ملاحظة: $it" } ?: ""
        val explicitCommand = "أضف $roleLabel جديد باسم $entityName برصيد $balanceRaw$phoneSuffix$dateSuffix$extraSuffix"

        return TabularRowParseResult(
            entityName = entityName,
            balance = balance,
            balanceRaw = balanceRaw,
            dateMillis = dateInfo.timestampMillis,
            dateLabel = dateInfo.formattedLabel,
            explicitCommandText = explicitCommand,
            phone = phone,
            extraColumnsText = extraColumnsText
        )
    }

    private fun buildValidatedDateMillis(
        year: Int?,
        month: Int?,
        day: Int?,
        nowMillis: Long
    ): Long? {
        if (year == null || month == null || day == null) return null
        if (year !in 1990..2100 || month !in 1..12 || day !in 1..31) return null

        return try {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                isLenient = false
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
            }
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    private fun removeMatchCleanly(original: String, range: IntRange): String {
        val safeStart = range.first.coerceIn(0, original.length)
        val safeEnd = (range.last + 1).coerceIn(safeStart, original.length)
        return (original.substring(0, safeStart) + " " + original.substring(safeEnd))
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
