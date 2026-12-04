package com.example.ai

import com.example.data.model.TransactionType

/**
 * Canonical Bilingual Accounting Taxonomy (Arabic + English)
 * Defines document & operation terms, aliases, and deterministic intent helpers
 * so user queries and commands resolve accurately regardless of phrasing.
 */
object AccountingTaxonomy {

    enum class DocumentCategory {
        VOUCHER,
        INVOICE,
        INVENTORY,
        ENTITY,
        ANALYTICS
    }

    data class OperationSpec(
        val id: String,
        val titleAr: String,
        val titleEn: String,
        val category: DocumentCategory,
        val transactionType: TransactionType? = null,
        val arabicAliases: List<String>,
        val englishAliases: List<String>
    )

    val specs: List<OperationSpec> = listOf(
        OperationSpec(
            id = "CUSTOMER_RECEIPT",
            titleAr = "سند قبض من عميل",
            titleEn = "Customer Receipt Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.CUSTOMER_RECEIPT,
            arabicAliases = listOf(
                "سند قبض", "سند قبض عميل", "سند قبض من عميل", "قبض عميل",
                "قبض من عميل", "قبض من زبون", "قبض زبون", "سند قبض زبون",
                "استلام من عميل", "استلام من زبون", "استلام مبلغ من عميل",
                "استلمت من", "قبضت من", "سدد لي", "تحصيل من عميل",
                "دفعة من عميل", "دفعة من زبون", "إيصال قبض", "ايصال قبض",
                "سند استلام", "وصل استلام"
            ),
            englishAliases = listOf(
                "receipt voucher", "customer receipt", "client receipt",
                "received from", "collected from", "payment from customer",
                "cash receipt", "receive from client"
            )
        ),
        OperationSpec(
            id = "SUPPLIER_PAYMENT",
            titleAr = "سند صرف / دفع لمورد",
            titleEn = "Supplier Payment Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.SUPPLIER_PAYMENT,
            arabicAliases = listOf(
                "سند صرف لمورد", "سند دفع لمورد", "دفع لمورد", "دفع للمورد",
                "دفعت للمورد", "سداد لمورد", "سداد للمورد", "سددت للمورد",
                "أعطيت للمورد", "اعطيت للمورد", "صرفت للمورد", "تسديد مورد",
                "دفعة لمورد", "إيصال دفع", "ايصال دفع"
            ),
            englishAliases = listOf(
                "payment voucher", "supplier payment", "vendor payment",
                "paid to supplier", "paid to vendor", "settle supplier"
            )
        ),
        OperationSpec(
            id = "CUSTOMER_NEW_DEBIT",
            titleAr = "رصيد افتتاحي / ذمة عميل",
            titleEn = "Customer Opening Balance",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.CUSTOMER_NEW_DEBIT,
            arabicAliases = listOf(
                "رصيد افتتاحي", "رصيد افتتاحي عميل", "رصيد افتتاحي على عميل",
                "رصيد افتتاحي للعميل", "رصيد سابق عميل", "رصيد سابق على",
                "سجل رصيد افتتاحي", "قيد رصيد افتتاحي", "دين على",
                "سجل على", "سلفت", "أقرضت", "سلف ل"
            ),
            englishAliases = listOf(
                "opening balance", "customer opening balance", "initial customer balance",
                "beginning receivable", "debt on", "loaned", "lent"
            )
        ),
        OperationSpec(
            id = "SUPPLIER_NEW_CREDIT",
            titleAr = "رصيد افتتاحي / التزام لمورد",
            titleEn = "Supplier Opening Balance",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.SUPPLIER_NEW_CREDIT,
            arabicAliases = listOf(
                "رصيد افتتاحي مورد", "رصيد افتتاحي لمورد", "رصيد افتتاحي للمورد",
                "رصيد سابق للمورد", "دين من", "دين علي ل", "التزام لمورد",
                "تداينت من", "استلفت من"
            ),
            englishAliases = listOf(
                "supplier opening balance", "vendor opening balance",
                "beginning payable", "debt from", "payable to", "borrowed"
            )
        ),
        OperationSpec(
            id = "EXPENSE",
            titleAr = "سند صرف مصروفات",
            titleEn = "Expense Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.EXPENSE,
            arabicAliases = listOf(
                "سند صرف", "مصروف", "مصاريف", "مصروفات", "نفقات", "صرفت",
                "صرف نقدي", "دفعت مصروف", "بند مصروف", "فائدة قرض", "مصروف فائدة",
                "فوائد مدينة", "فاتورة كهرباء", "فاتورة ماء", "فاتورة نت"
            ),
            englishAliases = listOf(
                "expense voucher", "cash expense", "paid for", "spent on",
                "operating expense", "interest expense", "loan interest"
            )
        ),
        OperationSpec(
            id = "INCOME",
            titleAr = "سند قبض إيراد / فائدة",
            titleEn = "Cash Income & Interest Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.INCOME,
            arabicAliases = listOf(
                "سند إيراد", "سند ايراد", "إيراد نقدي", "ايراد نقدي",
                "دخل إضافي", "إيرادات أخرى", "أرباح نقدية",
                "فائدة", "فائدة بنكية", "فائدة وديعة", "فوائد", "فوائد ودائع",
                "فوائد دائنة", "عائد", "عوائد"
            ),
            englishAliases = listOf(
                "income voucher", "cash income", "misc revenue", "earned", "salary",
                "bonus", "interest", "bank interest", "interest income", "interest earned", "yield"
            )
        ),
        OperationSpec(
            id = "TRANSFER",
            titleAr = "سند تحويل بين الصناديق",
            titleEn = "Cash Box Transfer Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.TRANSFER,
            arabicAliases = listOf(
                "سند تحويل", "تحويل بين الصناديق", "تحويل نقدي", "مناقلة نقدية",
                "حولت من صندوق", "نقل رصيد بين صناديق", "إشعار تحويل"
            ),
            englishAliases = listOf(
                "cash transfer", "box transfer", "transfer voucher", "fund transfer"
            )
        ),
        OperationSpec(
            id = "SETTLEMENT",
            titleAr = "سند تسوية حساب",
            titleEn = "Account Settlement Voucher",
            category = DocumentCategory.VOUCHER,
            transactionType = TransactionType.SETTLEMENT,
            arabicAliases = listOf(
                "سند تسوية", "تسوية حساب", "تسوية رصيد", "إقفال حساب", "مخالصة"
            ),
            englishAliases = listOf(
                "settlement voucher", "account settlement", "balance write-off"
            )
        ),
        OperationSpec(
            id = "SALE_INVOICE",
            titleAr = "فاتورة مبيعات",
            titleEn = "Sales Invoice",
            category = DocumentCategory.INVOICE,
            transactionType = TransactionType.PRODUCT_SALE,
            arabicAliases = listOf(
                "فاتورة مبيعات", "فواتير المبيعات", "فاتورة بيع", "مبيعات", "مبيع",
                "بعت", "تقرير المبيعات", "سجل المبيعات", "فواتير بيع"
            ),
            englishAliases = listOf(
                "sales invoice", "sale invoice", "sales report", "sold", "sales"
            )
        ),
        OperationSpec(
            id = "PURCHASE_INVOICE",
            titleAr = "فاتورة مشتريات",
            titleEn = "Purchase Invoice",
            category = DocumentCategory.INVOICE,
            transactionType = TransactionType.PRODUCT_PURCHASE,
            arabicAliases = listOf(
                "فاتورة مشتريات", "فواتير المشتريات", "فاتورة شراء", "فاتورة توريد",
                "مشتريات", "توريدات", "تقرير المشتريات", "سجل المشتريات", "فواتير شراء"
            ),
            englishAliases = listOf(
                "purchase invoice", "purchase bill", "supply invoice", "purchases report", "purchases"
            )
        ),
        OperationSpec(
            id = "WAREHOUSE_MOVEMENT",
            titleAr = "حركة صنف / مخزون",
            titleEn = "Product & Warehouse Movement",
            category = DocumentCategory.INVENTORY,
            arabicAliases = listOf(
                "حركة صنف", "حركة الصنف", "حركة منتج", "حركة المنتج",
                "حركة مخزون", "حركة المخزون", "حركات المخزون",
                "حركة مخازن", "حركة المخازن", "حركة مستودع", "تحويلات المخازن"
            ),
            englishAliases = listOf(
                "item movement", "product movement", "stock movement",
                "inventory movement", "warehouse movement", "stock card"
            )
        ),
        OperationSpec(
            id = "SMART_ANALYTICS",
            titleAr = "التحليل الذكي ومؤشرات الأداء",
            titleEn = "Smart Executive Analytics",
            category = DocumentCategory.ANALYTICS,
            arabicAliases = listOf(
                "تحليل ذكي", "تقرير ذكي", "تحليلات ذكية", "تحليل الأداء", "تحليل الاداء",
                "مؤشرات الأداء", "مؤشرات الاداء", "أفضل الأصناف", "افضل الاصناف",
                "أكثر الأصناف ربحية", "اكثر الاصناف ربحية", "الأكثر مبيعاً", "الاكثر مبيعا",
                "تقييم العملاء", "تقييم الموردين", "تحليل الربحية", "أفضل العملاء", "افضل العملاء",
                "الأصناف الراكدة", "الاصناف الراكدة"
            ),
            englishAliases = listOf(
                "smart analytics", "smart report", "executive analytics", "kpi dashboard",
                "performance analysis", "top profitable", "best selling", "profitability analysis"
            )
        )
    )

    val voucherTxTypes: Set<TransactionType> = setOf(
        TransactionType.CUSTOMER_RECEIPT,
        TransactionType.SUPPLIER_PAYMENT,
        TransactionType.INCOME,
        TransactionType.EXPENSE,
        TransactionType.CUSTOMER_NEW_DEBIT,
        TransactionType.SUPPLIER_NEW_CREDIT,
        TransactionType.TRANSFER,
        TransactionType.SETTLEMENT
    )

    fun isVoucherReceiptType(type: TransactionType): Boolean =
        type == TransactionType.CUSTOMER_RECEIPT || type == TransactionType.INCOME

    fun isVoucherPaymentType(type: TransactionType): Boolean =
        type == TransactionType.SUPPLIER_PAYMENT || type == TransactionType.EXPENSE

    fun normalizeForMatching(text: String): String {
        return ArabicDateParser.normalizeDigits(text)
            .replace("ـ", "")
            .replace(Regex("[\u064B-\u065F\u0670]"), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .lowercase()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private val CONTAINER_ENTITY_PREFIX_REGEX = Regex(
        "^(?:مخزن|المخزن|مستودع|المستودع|صندوق|الصندوق|خزينة|خزينه|الخزينة|الخزينه|بنك|البنك|محفظة|محفظه|المحفظة|المحفظه)\\s+"
    )

    private val NON_ALNUM_AR_EN_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")

    fun stripArabicAlPrefix(normText: String): String {
        if (normText.isBlank()) return ""
        return normText.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { token ->
                if (token.startsWith("ال") && token.length >= 4 && token != "الله") {
                    token.removePrefix("ال")
                } else {
                    token
                }
            }
    }

    /**
     * Canonical normalized key for deduplicating & tracking entities across orthography variants:
     * normalizes أ/إ/آ->ا, ى->ي, ة->ه, removes diacritics/punctuation, and trims redundant spaces.
     */
    fun normalizeEntityKey(text: String, stripContainerPrefix: Boolean = false): String {
        var cleaned = normalizeForMatching(text)
            .replace(NON_ALNUM_AR_EN_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (stripContainerPrefix && cleaned.isNotBlank()) {
            cleaned = cleaned.replace(CONTAINER_ENTITY_PREFIX_REGEX, "").trim()
        }
        return cleaned
    }

    fun normalizedEquals(a: String?, b: String?, relaxAlPrefix: Boolean = false): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val keyA = normalizeEntityKey(a)
        val keyB = normalizeEntityKey(b)
        if (keyA == keyB) return true
        return relaxAlPrefix && stripArabicAlPrefix(keyA) == stripArabicAlPrefix(keyB)
    }

    /**
     * Exact normalized match (handles أ/ا, ى/ي, ة/ه, diacritics, extra spaces & optional "ال" difference)
     * without accidentally merging distinct entities like "أحمد" and "أحمد علي".
     */
    fun <T> findStrictEntityMatch(
        query: String,
        candidates: List<T>,
        relaxAlPrefix: Boolean = true,
        nameSelector: (T) -> String
    ): T? {
        val normQ = normalizeEntityKey(query)
        if (normQ.isBlank()) return null
        candidates.firstOrNull { normalizeEntityKey(nameSelector(it)) == normQ }?.let { return it }
        if (!relaxAlPrefix) return null
        val noAlQ = stripArabicAlPrefix(normQ)
        return candidates.firstOrNull { stripArabicAlPrefix(normalizeEntityKey(nameSelector(it))) == noAlQ }
    }

    /**
     * Scored bilingual entity matcher handling Arabic orthography (أ/ا, ة/ه, ى/ي),
     * optional "ال" prefix, container prefixes (مخزن/صندوق/بنك), and whole-phrase containment
     * while preventing accidental cross-person collisions ("أحمد علي" vs "علي").
     */
    fun <T> findBestEntityMatch(
        query: String,
        candidates: List<T>,
        allowContainerPrefixStrip: Boolean = false,
        nameSelector: (T) -> String
    ): T? {
        val normQ = normalizeEntityKey(query)
        if (normQ.isBlank() || candidates.isEmpty()) return null
        val noAlQ = stripArabicAlPrefix(normQ)
        val containerStrippedQ = if (allowContainerPrefixStrip) {
            stripArabicAlPrefix(normalizeEntityKey(query, stripContainerPrefix = true))
        } else noAlQ
        val qTokens = noAlQ.split(' ').filter { it.length >= 2 }

        var bestCandidate: T? = null
        var bestScore = Int.MIN_VALUE

        for (candidate in candidates) {
            val rawName = nameSelector(candidate)
            val normC = normalizeEntityKey(rawName)
            if (normC.isBlank()) continue
            val noAlC = stripArabicAlPrefix(normC)
            val containerStrippedC = if (allowContainerPrefixStrip) {
                stripArabicAlPrefix(normalizeEntityKey(rawName, stripContainerPrefix = true))
            } else noAlC

            val score = when {
                normC == normQ -> 1000
                noAlC == noAlQ -> 920
                allowContainerPrefixStrip && containerStrippedC.isNotBlank() && containerStrippedC == containerStrippedQ -> 860
                noAlQ.length >= 2 && noAlC.contains(noAlQ) -> {
                    val isWordBoundary = (" $noAlC ").contains(" $noAlQ ")
                    (if (isWordBoundary) 760 else 700) - kotlin.math.abs(noAlC.length - noAlQ.length)
                }
                qTokens.size == 1 && noAlC.length >= 3 && noAlQ.contains(noAlC) -> {
                    620 - kotlin.math.abs(noAlQ.length - noAlC.length)
                }
                allowContainerPrefixStrip && containerStrippedQ.length >= 2 &&
                    (containerStrippedC.contains(containerStrippedQ) ||
                        (containerStrippedC.length >= 3 && containerStrippedQ.contains(containerStrippedC))) -> {
                    580 - kotlin.math.abs(containerStrippedC.length - containerStrippedQ.length)
                }
                qTokens.isNotEmpty() -> {
                    val cTokens = noAlC.split(' ').filter { it.length >= 2 }
                    val matchedTokens = qTokens.count { qt ->
                        cTokens.any { ct -> ct == qt || (qt.length >= 3 && ct.startsWith(qt)) }
                    }
                    // Require all query tokens to match when query has >= 2 tokens to avoid "أحمد علي" -> "أحمد محمد"
                    if ((qTokens.size >= 2 && matchedTokens == qTokens.size) ||
                        (qTokens.size == 1 && matchedTokens == 1 && qTokens[0].length >= 3)
                    ) {
                        500 + matchedTokens * 40 - kotlin.math.abs(cTokens.size - qTokens.size) * 15
                    } else {
                        Int.MIN_VALUE
                    }
                }
                else -> Int.MIN_VALUE
            }

            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
            }
        }
        return bestCandidate
    }

    /**
     * Finds the longest candidate name mentioned inside raw text using normalized Arabic/English matching
     * (أ/ا, ة/ه, ى/ي, optional "ال"). Returns the canonical candidate name as stored in DB.
     */
    fun findMatchingNameInText(rawText: String, candidates: List<String>): String? {
        val paddedRaw = " ${normalizeEntityKey(rawText)} "
        val paddedRawNoAl = " ${stripArabicAlPrefix(paddedRaw.trim())} "
        if (paddedRaw.isBlank()) return null

        val sorted = candidates.distinct().sortedByDescending { it.length }
        // Pass 1: exact normalized phrase with space boundaries
        sorted.firstOrNull { cand ->
            val key = normalizeEntityKey(cand)
            key.length >= 2 && paddedRaw.contains(" $key ")
        }?.let { return it }

        // Pass 2: relaxed "ال" prefix match with space boundaries
        sorted.firstOrNull { cand ->
            val key = stripArabicAlPrefix(normalizeEntityKey(cand))
            key.length >= 2 && paddedRawNoAl.contains(" $key ")
        }?.let { return it }

        // Pass 3: fallback containment for multi-char names (e.g., attached prefix like "لأحمد" / "بالقهوة")
        return sorted.firstOrNull { cand ->
            val key = stripArabicAlPrefix(normalizeEntityKey(cand))
            key.length >= 3 && paddedRawNoAl.contains(key)
        }
    }

    /**
     * Normalizes "زبون" / "الزبون" / "للزبون" and common spoken variants for uniform pattern matching,
     * while returning original text intact when party/product names are extracted.
     */
    fun hasAnyNormalized(rawText: String, phrases: List<String>): Boolean {
        val normText = normalizeForMatching(rawText)
        return phrases.any { p -> normText.contains(normalizeForMatching(p)) }
    }

    fun detectTradeDirection(rawText: String): String? {
        val norm = normalizeForMatching(rawText)
        val hasSales = listOf(
            "مبيعات", "فواتير البيع", "فاتورة بيع", "فاتورة مبيعات", "بيع", "مبيع",
            "sales", "sale invoice", "sold"
        ).any { norm.contains(normalizeForMatching(it)) }
        val hasPurchases = listOf(
            "مشتريات", "فواتير الشراء", "فاتورة شراء", "فاتورة مشتريات", "فاتورة توريد",
            "توريد", "purchases", "purchase invoice", "bought"
        ).any { norm.contains(normalizeForMatching(it)) }
        return when {
            hasSales && !hasPurchases -> "SALE"
            hasPurchases && !hasSales -> "PURCHASE"
            else -> null
        }
    }

    fun isSmartAnalyticsQuery(rawText: String): Boolean {
        val spec = specs.firstOrNull { it.id == "SMART_ANALYTICS" } ?: return false
        return hasAnyNormalized(rawText, spec.arabicAliases + spec.englishAliases)
    }

    /**
     * Disambiguates 'فائدة / فوائد / interest': defaults to Income/Yield unless paired
     * with outflow/loan-expense indicators (e.g. 'دفعت فائدة', 'مصروف فائدة', 'فائدة قرض').
     */
    fun isInterestExpenseContext(rawText: String): Boolean {
        val norm = normalizeForMatching(rawText)
        val hasInterestWord = listOf("فائدة", "فايدة", "فوائد", "interest").any {
            norm.contains(normalizeForMatching(it))
        }
        if (!hasInterestWord) return false
        val expenseCues = listOf(
            "دفعت", "سددت", "صرفت", "مصروف", "مصاريف", "قرض", "تمويل", "دفع", "سداد",
            "فوائد مدينة", "paid", "expense", "loan", "fee"
        )
        return expenseCues.any { norm.contains(normalizeForMatching(it)) }
    }

    /**
     * Extracts explicit invoice numbers such as INV-1001, SL-12, PR-5, "فاتورة رقم 105",
     * "فواتير رقم SL-1 و SL-2", or "invoice #12". Ignores dates (yyyy-mm-dd / dd/mm/yyyy).
     */
    fun extractInvoiceNumbers(rawText: String): String? {
        val norm = ArabicDateParser.normalizeDigits(rawText)
        val results = linkedSetOf<String>()

        // 1. Prefixed invoice codes like SL-1001, PR-204, INV-55
        val codeRegex = Regex("""\b((?:SL|PR|INV|SR|PU)-\d{1,12})\b""", RegexOption.IGNORE_CASE)
        codeRegex.findAll(norm).forEach { m ->
            results.add(m.groupValues[1].uppercase())
        }

        // 2. Numeric/alphanumeric after explicit invoice label: "فاتورة رقم 105" or "invoice #55"
        val explicitRegex = Regex(
            """(?:فواتير|فاتورة|الفاتورة|الفواتير|invoice|invoices|inv)\s*(?:مبيعات|مشتريات|بيع|شراء)?\s*(?:رقم|برقم|num|number|no\.?|#)\s*[:#\-]?\s*([A-Za-z]{0,5}-?\d{1,10}(?:\s*(?:,|،|و|and)\s*[A-Za-z]{0,5}-?\d{1,10})*)""",
            RegexOption.IGNORE_CASE
        )
        explicitRegex.findAll(norm).forEach { m ->
            val rawGroup = m.groupValues[1]
            rawGroup.split(Regex("""\s*(?:,|،|و|and)\s*""", RegexOption.IGNORE_CASE)).forEach { token ->
                val clean = token.trim().trim('#')
                // Exclude 4-digit standalone year or date fragments
                if (clean.isNotBlank() && !clean.matches(Regex("""^(19|20)\d{2}$"""))) {
                    results.add(clean.uppercase())
                }
            }
        }

        return results.takeIf { it.isNotEmpty() }?.joinToString(",")
    }

    fun isExplicitInvoiceQuery(rawText: String): Boolean {
        val norm = normalizeForMatching(rawText)
        val hasVoucherWord = listOf(
            "سند", "سندات", "سند قبض", "سند صرف", "ايصال", "إيصال", "voucher", "vouchers"
        ).any { norm.contains(normalizeForMatching(it)) }
        val hasInvoiceWord = listOf(
            "فاتورة", "فواتير", "مبيعات", "مشتريات", "invoice", "invoices", "sales", "purchase", "purchases"
        ).any { norm.contains(normalizeForMatching(it)) }
        return hasInvoiceWord && !hasVoucherWord
    }

    fun toGeminiSystemGlossary(): String = buildString {
        appendLine("قاموس المستندات والعمليات القياسي (Arabic & English Taxonomy — التزم به لمنع أي خلط):")
        specs.forEach { s ->
            val ar = s.arabicAliases.take(6).joinToString(" = ")
            val en = s.englishAliases.take(4).joinToString(" = ")
            appendLine("• [${s.id}] (${s.titleAr} / ${s.titleEn}): $ar | $en")
        }
        appendLine("• قاعدة الفصل الصارمة: سندات القبض/الصرف/التحويل/الرصيد الافتتاحي (CUSTOMER_RECEIPT, SUPPLIER_PAYMENT, EXPENSE, INCOME, TRANSFER, SETTLEMENT, CUSTOMER_NEW_DEBIT, SUPPLIER_NEW_CREDIT) تُطلب بتقرير [VOUCHERS]، بينما فواتير المبيعات والمشتريات وعروض مبيعات/مشتريات صنف لعميل أو لفاتورة معينة تُطلب بتقرير [SALES_PURCHASES_DETAILED] وليس [VOUCHERS].")
        appendLine("• قاعدة الرصيد الافتتاحي: أي عبارة 'رصيد افتتاحي عميل/على عميل/opening balance' تترجم إلى transactionType = \"CUSTOMER_NEW_DEBIT\" (وللمورد SUPPLIER_NEW_CREDIT).")
        appendLine("• قاعدة التحليل الذكي: أي طلب تحليل أداء، ربحية، أفضل الأصناف/العملاء، أو تقرير ذكي/مؤشرات أداء يُوجه إلى action=\"REPORT\", reportType=\"SMART_ANALYTICS\".")
    }
}
