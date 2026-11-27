package com.example.data.model

import com.example.ai.ArabicDateParser

/**
 * Utilities for paper document reference numbers (`referenceNumber`) on Invoices and Vouchers/Transactions:
 * - Natural alphanumeric comparison (e.g., "REF-2" < "REF-10", "9" < "10", empty values always LAST)
 * - Arabic & English phrase extraction for paper reference numbers and sort directives
 */
object ReferenceNumberUtils {

    private val chunkRegex = Regex("(\\d+|\\D+)")

    private val refQueryPatterns = listOf(
        Regex("""(?:رقم\s*المرجع|مرجع\s*رقمي|مرجع\s*ورقي|المرجع\s*الورقي|مرجع|مستند\s*رقم|دفتر\s*رقم|برقم\s*مرجع)(\s*[:#\-]\s*|\s+)([A-Za-z0-9\u0660-\u0669\u06F0-\u06F9/_-]{1,32})""", RegexOption.IGNORE_CASE),
        Regex("""(?:paper\s*ref(?:erence)?|ref(?:erence)?\s*(?:no|num|number|#)?)(\s*[:#\-]\s*|\s+)([A-Za-z0-9\u0660-\u0669\u06F0-\u06F9/_-]{1,32})""", RegexOption.IGNORE_CASE)
    )

    private val stopRefWords = setOf(
        "الكل", "كافة", "جميع", "اليوم", "أمس", "امس", "فقط", "مرتب", "مرتبة",
        "حسب", "فرز", "العمليات", "الفواتير", "السندات", "سند", "فاتورة",
        "تصاعدي", "تصاعديا", "تصاعدياً", "تنازلي", "تنازليا", "تنازلياً",
        "الأعلى", "الاعلى", "الأقل", "الاقل", "الأكبر", "الاكبر", "الأحدث", "الاحدث",
        "all", "only", "sort", "sorted", "by", "order", "the", "for", "from", "to", "with",
        "ascending", "descending", "asc", "desc", "report", "vouchers", "voucher",
        "invoices", "invoice", "transactions", "list", "table", "column", "number", "no", "num",
        "and", "or", "paper", "ref", "reference", "is", "are", "was", "has", "have"
    )

    fun normalizeReference(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return ArabicDateParser.normalizeDigits(raw)
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    /**
     * Natural alphanumeric comparator.
     * Blank/empty references are ALWAYS placed AFTER populated references (both ascending and descending),
     * so users working from paper documents always see numbered documents first.
     */
    fun compareNatural(a: String, b: String, ascending: Boolean = true): Int {
        val normA = normalizeReference(a)
        val normB = normalizeReference(b)
        val blankA = normA.isBlank()
        val blankB = normB.isBlank()
        if (blankA && blankB) return 0
        if (blankA) return 1
        if (blankB) return -1

        val chunksA = chunkRegex.findAll(normA).map { it.value }.toList()
        val chunksB = chunkRegex.findAll(normB).map { it.value }.toList()
        val count = minOf(chunksA.size, chunksB.size)

        for (i in 0 until count) {
            val partA = chunksA[i]
            val partB = chunksB[i]
            val numA = partA.toLongOrNull()
            val numB = partB.toLongOrNull()
            val cmp = if (numA != null && numB != null) {
                val nCmp = numA.compareTo(numB)
                if (nCmp != 0) nCmp else partA.length.compareTo(partB.length)
            } else {
                partA.lowercase().compareTo(partB.lowercase())
            }
            if (cmp != 0) return if (ascending) cmp else -cmp
        }

        val lenCmp = chunksA.size.compareTo(chunksB.size)
        return if (ascending) lenCmp else -lenCmp
    }

    fun extractReferenceNumber(rawText: String): String? {
        val normalized = ArabicDateParser.normalizeDigits(rawText).trim()
        for (pattern in refQueryPatterns) {
            val match = pattern.find(normalized)
            val separator = match?.groupValues?.getOrNull(1).orEmpty()
            val candidate = match?.groupValues?.getOrNull(2)?.trim()?.trimEnd('.', ',', '،', ';', ':', ')')
            val hasExplicitDelimiter = separator.contains(':') || separator.contains('#') || separator.contains('-')
            if (!candidate.isNullOrBlank() &&
                candidate.lowercase() !in stopRefWords &&
                (candidate.any { it.isDigit() } || (hasExplicitDelimiter && candidate.any { it in 'A'..'Z' || it in 'a'..'z' }))
            ) {
                return candidate
            }
        }
        return null
    }

    fun hasReferenceOnlyKeyword(lowerNormalized: String): Boolean {
        return lowerNormalized.contains("برقم مرجع") ||
            lowerNormalized.contains("لها رقم مرجع") ||
            lowerNormalized.contains("بمرجع ورقي") ||
            lowerNormalized.contains("مستندات ورقية") ||
            lowerNormalized.contains("with reference") ||
            lowerNormalized.contains("has reference") ||
            lowerNormalized.contains("paper ref only")
    }

    fun detectReferenceSortOrder(lowerNormalized: String): String? {
        val mentionsRef = lowerNormalized.contains("رقم المرجع") ||
            lowerNormalized.contains("المرجع") ||
            lowerNormalized.contains("مرجع") ||
            lowerNormalized.contains("reference") ||
            lowerNormalized.contains("ref")
        val mentionsSort = lowerNormalized.contains("رتب") ||
            lowerNormalized.contains("ترتيب") ||
            lowerNormalized.contains("مرتب") ||
            lowerNormalized.contains("مرتبة") ||
            lowerNormalized.contains("فرز") ||
            lowerNormalized.contains("مفروزة") ||
            lowerNormalized.contains("حسب المرجع") ||
            lowerNormalized.contains("حسب رقم المرجع") ||
            lowerNormalized.contains("بالمرجع") ||
            lowerNormalized.contains("sort") ||
            lowerNormalized.contains("order by")
        if (!mentionsRef || !mentionsSort) return null

        val desc = lowerNormalized.contains("تنازلي") ||
            lowerNormalized.contains("الأكبر") ||
            lowerNormalized.contains("الاكبر") ||
            lowerNormalized.contains("الأحدث") ||
            lowerNormalized.contains("desc") ||
            lowerNormalized.contains("descending")
        return if (desc) "REFERENCE_DESC" else "REFERENCE_ASC"
    }

    fun matchesReferenceFilter(txReference: String, filterQuery: String?): Boolean {
        if (filterQuery.isNullOrBlank()) return true
        val normTx = normalizeReference(txReference).lowercase()
        val normFilter = normalizeReference(filterQuery).lowercase()
        if (normTx.isBlank()) return false
        return normTx == normFilter || normTx.contains(normFilter)
    }
}
