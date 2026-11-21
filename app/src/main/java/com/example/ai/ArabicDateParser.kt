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

data class TabularRowParseResult(
    val entityName: String,
    val balance: Double,
    val balanceRaw: String,
    val dateMillis: Long?,
    val dateLabel: String?,
    val explicitCommandText: String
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
        val trimmed = rawRow.trim()
        if (trimmed.isBlank()) return null

        val dateInfo = extractDateInfo(trimmed, nowMillis)
        val withoutDate = dateInfo.strippedText
            .replace(Regex("""\b(?:ريال سعودي|ريال|ر\.س|دولار|SAR|USD|YER|EGP|AED)\b""", RegexOption.IGNORE_CASE), " ")
            .replace("$", " ")
            .trim()

        // Try column-based split first (tabs or 2+ spaces)
        val columns = withoutDate.split(Regex("""\t+|\s{2,}"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        var entityName = ""
        var balanceRaw = ""
        var balance = 0.0

        if (columns.size >= 2) {
            val numericColIdx = columns.indexOfLast { col ->
                normalizeDigits(col).replace(",", "").matches(Regex("""^-?\d+(?:\.\d+)?$"""))
            }
            if (numericColIdx > 0) {
                balanceRaw = normalizeDigits(columns[numericColIdx]).replace(",", "")
                balance = balanceRaw.toDoubleOrNull() ?: 0.0
                entityName = columns.subList(0, numericColIdx).joinToString(" ").trim()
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
                entityName = listOf(beforeNum, afterNum).filter { it.isNotBlank() }.joinToString(" ").trim()
            }
        }

        if (entityName.isBlank() || balanceRaw.isBlank()) return null

        val dateSuffix = dateInfo.formattedLabel?.let { " بتاريخ $it" } ?: ""
        val explicitCommand = "أضف $roleLabel جديد باسم $entityName برصيد $balanceRaw$dateSuffix"

        return TabularRowParseResult(
            entityName = entityName,
            balance = balance,
            balanceRaw = balanceRaw,
            dateMillis = dateInfo.timestampMillis,
            dateLabel = dateInfo.formattedLabel,
            explicitCommandText = explicitCommand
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
