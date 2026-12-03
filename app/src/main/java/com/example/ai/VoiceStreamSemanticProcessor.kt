package com.example.ai

import com.example.data.model.TransactionType

/**
 * Internal semantic operation types mapped in real time from dictated Arabic & English
 * accounting speech streams (partial and final recognition frames).
 */
enum class SemanticOperationType(
    val titleAr: String,
    val titleEn: String,
    val internalCode: String,
    val linkedTransactionType: TransactionType? = null,
    val linkedAction: String = "TRANSACTION"
) {
    CUSTOMER_RECEIPT(
        titleAr = "سند قبض عميل",
        titleEn = "Customer Receipt Voucher",
        internalCode = "CUSTOMER_RECEIPT",
        linkedTransactionType = TransactionType.CUSTOMER_RECEIPT,
        linkedAction = "TRANSACTION"
    ),
    SUPPLIER_PAYMENT(
        titleAr = "سند صرف لمورد",
        titleEn = "Supplier Payment Voucher",
        internalCode = "SUPPLIER_PAYMENT",
        linkedTransactionType = TransactionType.SUPPLIER_PAYMENT,
        linkedAction = "TRANSACTION"
    ),
    CUSTOMER_OPENING_BALANCE(
        titleAr = "رصيد افتتاحي عميل",
        titleEn = "Customer Opening Balance",
        internalCode = "CUSTOMER_NEW_DEBIT",
        linkedTransactionType = TransactionType.CUSTOMER_NEW_DEBIT,
        linkedAction = "TRANSACTION"
    ),
    SUPPLIER_OPENING_BALANCE(
        titleAr = "رصيد افتتاحي مورد",
        titleEn = "Supplier Opening Balance",
        internalCode = "SUPPLIER_NEW_CREDIT",
        linkedTransactionType = TransactionType.SUPPLIER_NEW_CREDIT,
        linkedAction = "TRANSACTION"
    ),
    INCOME_INTEREST_OR_REVENUE(
        titleAr = "إيراد / فائدة مكتسبة",
        titleEn = "Income / Interest Revenue",
        internalCode = "INCOME",
        linkedTransactionType = TransactionType.INCOME,
        linkedAction = "TRANSACTION"
    ),
    EXPENSE_OR_BILL(
        titleAr = "مصروف / فاتورة تشغيل",
        titleEn = "Expense / Operating Bill",
        internalCode = "EXPENSE",
        linkedTransactionType = TransactionType.EXPENSE,
        linkedAction = "TRANSACTION"
    ),
    SALE_INVOICE(
        titleAr = "فاتورة مبيعات",
        titleEn = "Sales Invoice",
        internalCode = "PRODUCT_SALE",
        linkedTransactionType = TransactionType.PRODUCT_SALE,
        linkedAction = "SALE_INVOICE"
    ),
    PURCHASE_INVOICE(
        titleAr = "فاتورة مشتريات",
        titleEn = "Purchase Invoice",
        internalCode = "PRODUCT_PURCHASE",
        linkedTransactionType = TransactionType.PRODUCT_PURCHASE,
        linkedAction = "PURCHASE_INVOICE"
    ),
    CASH_TRANSFER(
        titleAr = "سند تحويل نقدي",
        titleEn = "Cash Box Transfer",
        internalCode = "TRANSFER",
        linkedTransactionType = TransactionType.TRANSFER,
        linkedAction = "MANAGE_ENTITY"
    ),
    WAREHOUSE_TRANSFER(
        titleAr = "تحويل مخزني",
        titleEn = "Warehouse Transfer",
        internalCode = "WAREHOUSE_TRANSFER",
        linkedTransactionType = null,
        linkedAction = "WAREHOUSE_TRANSFER"
    ),
    SETTLEMENT(
        titleAr = "سند تسوية حساب",
        titleEn = "Account Settlement",
        internalCode = "SETTLEMENT",
        linkedTransactionType = TransactionType.SETTLEMENT,
        linkedAction = "TRANSACTION"
    ),
    REPORT_QUERY(
        titleAr = "تقرير / استعلام ذكي",
        titleEn = "Smart Report / Query",
        internalCode = "REPORT",
        linkedTransactionType = null,
        linkedAction = "REPORT"
    ),
    ENTITY_MANAGEMENT(
        titleAr = "إدارة حساب / صنف / مخزن",
        titleEn = "Entity Management",
        internalCode = "MANAGE_ENTITY",
        linkedTransactionType = null,
        linkedAction = "MANAGE_ENTITY"
    ),
    UNKNOWN(
        titleAr = "بانتظار مصطلح محاسبي...",
        titleEn = "Listening for accounting terms...",
        internalCode = "UNKNOWN",
        linkedTransactionType = null,
        linkedAction = "CHAT"
    )
}

enum class VoiceRecognitionStatus {
    IDLE,
    LISTENING,
    PARTIAL_STREAMING,
    FINALIZED,
    ERROR
}

data class VoiceSemanticTermHit(
    val matchedPhrase: String,
    val operationType: SemanticOperationType,
    val priority: Int
)

data class VoiceStreamAnalysis(
    val normalizedTranscript: String,
    val primaryOperation: SemanticOperationType,
    val matchedTerms: List<VoiceSemanticTermHit>,
    val previewIntent: ParsedAccountingIntent,
    val extractedAmount: Double?,
    val extractedParty: String?,
    val extractedProduct: String?,
    val extractedCashBox: String?,
    val isReadyToExecute: Boolean
)

data class VoiceStreamState(
    val status: VoiceRecognitionStatus = VoiceRecognitionStatus.IDLE,
    val isSpeechApiAvailable: Boolean = true,
    val languageTag: String = "ar-SA",
    val partialTranscript: String = "",
    val committedTranscript: String = "",
    val combinedTranscript: String = "",
    val rmsNormalized: Float = 0.15f,
    val detectedOperation: SemanticOperationType = SemanticOperationType.UNKNOWN,
    val matchedTerms: List<VoiceSemanticTermHit> = emptyList(),
    val previewIntent: ParsedAccountingIntent? = null,
    val extractedAmount: Double? = null,
    val extractedParty: String? = null,
    val extractedProduct: String? = null,
    val extractedCashBox: String? = null,
    val errorMessage: String? = null
)

/**
 * Pure Kotlin real-time semantic stream processor for Android Speech-to-Text partial & final results.
 * Maps dictated Arabic and English accounting terminology (e.g. 'سند قبض', 'فائدة', 'فاتورة',
 * 'رصيد افتتاحي', 'سند صرف', 'تقرير') instantaneously to internal SemanticOperationType values.
 */
object VoiceStreamSemanticProcessor {

    private data class TermRule(
        val phrases: List<String>,
        val operation: SemanticOperationType,
        val priority: Int
    )

    private val termRules: List<TermRule> = listOf(
        // Highest priority: explicit report / smart query triggers
        TermRule(
            phrases = listOf(
                "تقرير السندات", "كشف حساب", "تقرير المبيعات", "تقرير المشتريات",
                "حركة صنف", "حركة الصنف", "حركة مخزون", "حركة المخزون",
                "تحليل ذكي", "تقرير ذكي", "مؤشرات الأداء", "مؤشرات الاداء",
                "أفضل الأصناف", "افضل الاصناف", "ميزان المراجعة", "الأرباح والخسائر",
                "تقرير", "كشف", "اعرض", "استعلام",
                "report", "statement", "smart analytics", "inventory movement"
            ),
            operation = SemanticOperationType.REPORT_QUERY,
            priority = 95
        ),
        // Entity creation / management
        TermRule(
            phrases = listOf(
                "أضف عميل", "اضف عميل", "أضف مورد", "اضف مورد", "أضف صندوق", "اضف صندوق",
                "أضف مخزن", "اضف مخزن", "أضف صنف", "اضف صنف", "أضف منتج", "اضف منتج",
                "add customer", "add supplier", "add product", "add warehouse"
            ),
            operation = SemanticOperationType.ENTITY_MANAGEMENT,
            priority = 92
        ),
        // Opening balances (Customer & Supplier)
        TermRule(
            phrases = listOf(
                "رصيد افتتاحي للمورد", "رصيد افتتاحي مورد", "رصيد سابق للمورد",
                "دين من", "تداينت من", "استلفت من", "supplier opening balance"
            ),
            operation = SemanticOperationType.SUPPLIER_OPENING_BALANCE,
            priority = 90
        ),
        TermRule(
            phrases = listOf(
                "رصيد افتتاحي عميل", "رصيد افتتاحي على العميل", "رصيد افتتاحي للعميل",
                "رصيد افتتاحي", "رصيد سابق", "دين على", "customer opening balance", "opening balance"
            ),
            operation = SemanticOperationType.CUSTOMER_OPENING_BALANCE,
            priority = 88
        ),
        // Customer Receipt Voucher & aliases
        TermRule(
            phrases = listOf(
                "سند قبض عميل", "سند قبض من عميل", "سند قبض زبون", "سند قبض",
                "قبض عميل", "قبض من عميل", "قبض من زبون", "قبض زبون",
                "استلام من عميل", "استلام من زبون", "إيصال قبض", "ايصال قبض",
                "وصل استلام", "سند استلام", "استلمت من", "قبضت من", "تحصيل من",
                "receipt voucher", "customer receipt", "received from"
            ),
            operation = SemanticOperationType.CUSTOMER_RECEIPT,
            priority = 86
        ),
        // Supplier Payment Voucher & aliases
        TermRule(
            phrases = listOf(
                "سند صرف لمورد", "سند دفع لمورد", "دفع للمورد", "دفع لمورد",
                "دفعت للمورد", "سداد للمورد", "سداد لمورد", "سددت للمورد",
                "صرفت للمورد", "تسديد مورد", "supplier payment", "vendor payment"
            ),
            operation = SemanticOperationType.SUPPLIER_PAYMENT,
            priority = 85
        ),
        // Cash & Warehouse Transfers
        TermRule(
            phrases = listOf(
                "تحويل مخزني", "حول من مخزن", "نقل من مخزن", "تحويل بضاعة", "warehouse transfer"
            ),
            operation = SemanticOperationType.WAREHOUSE_TRANSFER,
            priority = 84
        ),
        TermRule(
            phrases = listOf(
                "سند تحويل", "تحويل نقدي", "تحويل بين الصناديق", "حولت من صندوق",
                "cash transfer", "transfer voucher"
            ),
            operation = SemanticOperationType.CASH_TRANSFER,
            priority = 83
        ),
        // Settlements
        TermRule(
            phrases = listOf("سند تسوية", "تسوية حساب", "تسوية رصيد", "مخالصة", "settlement voucher"),
            operation = SemanticOperationType.SETTLEMENT,
            priority = 82
        ),
        // Specific Utility / Loan-Interest Bills -> EXPENSE
        TermRule(
            phrases = listOf(
                "فاتورة كهرباء", "فاتورة ماء", "فاتورة مياه", "فاتورة نت", "فاتورة انترنت",
                "فاتورة اتصالات", "فاتورة جوال", "فاتورة هاتف",
                "فائدة قرض", "مصروف فائدة", "دفعت فائدة", "سددت فائدة", "فوائد مدينة",
                "interest expense", "loan interest", "electricity bill", "water bill"
            ),
            operation = SemanticOperationType.EXPENSE_OR_BILL,
            priority = 81
        ),
        // Purchase Invoices
        TermRule(
            phrases = listOf(
                "فاتورة مشتريات", "فاتورة شراء", "فاتورة توريد", "فواتير المشتريات",
                "اشتريت", "شريت", "purchase invoice", "purchase bill"
            ),
            operation = SemanticOperationType.PURCHASE_INVOICE,
            priority = 80
        ),
        // Sale Invoices (including bare dictated 'فاتورة' when not utility/purchase)
        TermRule(
            phrases = listOf(
                "فاتورة مبيعات", "فاتورة بيع", "فواتير المبيعات", "بعت",
                "فاتورة", "sales invoice", "sale invoice", "invoice"
            ),
            operation = SemanticOperationType.SALE_INVOICE,
            priority = 78
        ),
        // Income / Bank Interest Yield ('فائدة' / 'فوائد' / 'عائد' / 'إيراد')
        TermRule(
            phrases = listOf(
                "فائدة بنكية", "فائدة وديعة", "فوائد ودائع", "فوائد دائنة",
                "فائدة", "فايدة", "فوائد", "عائد", "عوائد",
                "سند إيراد", "سند ايراد", "إيراد", "ايراد", "دخل إضافي", "أرباح", "مكافأة",
                "bank interest", "interest income", "interest earned", "interest", "yield", "income"
            ),
            operation = SemanticOperationType.INCOME_INTEREST_OR_REVENUE,
            priority = 76
        ),
        // Generic Operating Expenses
        TermRule(
            phrases = listOf(
                "سند صرف", "مصروف", "مصاريف", "مصروفات", "صرفت", "دفعت",
                "إيجار", "ايجار", "بنزين", "ديزل", "رواتب", "صيانة",
                "expense voucher", "expense", "spent", "paid for"
            ),
            operation = SemanticOperationType.EXPENSE_OR_BILL,
            priority = 74
        )
    )

    private val spokenArabicNumbers: List<Pair<String, String>> = listOf(
        "عشرة آلاف" to "10000", "عشر الاف" to "10000",
        "خمسة آلاف" to "5000", "خمس الاف" to "5000",
        "ثلاثة آلاف" to "3000", "ثلاث الاف" to "3000",
        "ألفين" to "2000", "الفين" to "2000", "ألفان" to "2000",
        "ألف" to "1000", "الف" to "1000",
        "تسعمائة" to "900", "تسعمية" to "900",
        "ثمانمائة" to "800", "ثمانمية" to "800",
        "سبعمائة" to "700", "سبعمية" to "700",
        "ستمائة" to "600", "ستمية" to "600",
        "خمسمائة" to "500", "خمسمية" to "500", "خمسميه" to "500",
        "أربعمائة" to "400", "اربعمائة" to "400", "اربعمية" to "400",
        "ثلاثمائة" to "300", "ثلاثمية" to "300", "تلتماية" to "300",
        "مئتين" to "200", "مائتين" to "200", "ميتين" to "200",
        "مائة" to "100", "مئة" to "100", "مية" to "100", "ميه" to "100",
        "تسعين" to "90", "ثمانين" to "80", "سبعين" to "70", "ستين" to "60",
        "خمسين" to "50", "أربعين" to "40", "اربعين" to "40", "ثلاثين" to "30", "عشرين" to "20"
    )

    /**
     * Converts standalone spoken Arabic number words into Western digits when no numeric
     * digits are present yet so NLP amount extraction succeeds cleanly on dictated speech.
     */
    fun normalizeSpokenArabicNumbers(rawText: String): String {
        val digitNormalized = LocalAccountingNLP.normalizeArabicDigits(rawText.trim())
        if (digitNormalized.isBlank()) return ""
        var out = digitNormalized
        for ((word, replacement) in spokenArabicNumbers) {
            val regex = Regex("(?<=^|\\s)${Regex.escape(word)}(?=\\s|$)")
            out = regex.replace(out, replacement)
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Analyzes a live partial or finalized SpeechRecognizer transcript in real time and returns
     * all matched accounting terms, the resolved SemanticOperationType, and a live LocalAccountingNLP preview.
     */
    fun analyzeStream(
        rawTranscript: String,
        availableParties: List<String> = emptyList(),
        availableCashBoxes: List<String> = emptyList(),
        availableCategories: List<String> = emptyList(),
        availableProducts: List<String> = emptyList(),
        availableWarehouses: List<String> = emptyList(),
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultCurrency: String = "ر.ي"
    ): VoiceStreamAnalysis {
        val normalized = normalizeSpokenArabicNumbers(rawTranscript)
        if (normalized.isBlank()) {
            val emptyIntent = ParsedAccountingIntent(action = "CHAT")
            return VoiceStreamAnalysis(
                normalizedTranscript = "",
                primaryOperation = SemanticOperationType.UNKNOWN,
                matchedTerms = emptyList(),
                previewIntent = emptyIntent,
                extractedAmount = null,
                extractedParty = null,
                extractedProduct = null,
                extractedCashBox = null,
                isReadyToExecute = false
            )
        }

        val normLower = AccountingTaxonomy.normalizeForMatching(normalized)
        val hits = mutableListOf<VoiceSemanticTermHit>()
        val seenOps = mutableSetOf<SemanticOperationType>()

        for (rule in termRules) {
            val bestPhrase = rule.phrases
                .sortedByDescending { it.length }
                .firstOrNull { phrase ->
                    val pNorm = AccountingTaxonomy.normalizeForMatching(phrase)
                    normLower.contains(pNorm)
                }
            if (bestPhrase != null) {
                var resolvedOp = rule.operation
                // Dynamic disambiguation for 'فائدة / interest' in expense context
                if (resolvedOp == SemanticOperationType.INCOME_INTEREST_OR_REVENUE &&
                    AccountingTaxonomy.isInterestExpenseContext(normalized)
                ) {
                    resolvedOp = SemanticOperationType.EXPENSE_OR_BILL
                }
                if (seenOps.add(resolvedOp)) {
                    hits.add(
                        VoiceSemanticTermHit(
                            matchedPhrase = bestPhrase,
                            operationType = resolvedOp,
                            priority = rule.priority
                        )
                    )
                }
            }
        }

        val previewIntent = LocalAccountingNLP.parse(
            input = normalized,
            availableCategories = availableCategories,
            availableParties = availableParties,
            availableCashBoxes = availableCashBoxes,
            availableProducts = availableProducts,
            availableWarehouses = availableWarehouses,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrency
        )

        val topRuleHit = hits.maxByOrNull { it.priority }
        val intentOperation = mapIntentToSemanticOperation(previewIntent, normalized)
        val primaryOperation = when {
            topRuleHit != null &&
                topRuleHit.operationType == SemanticOperationType.EXPENSE_OR_BILL &&
                topRuleHit.priority >= 80 &&
                previewIntent.productItems.isEmpty() -> SemanticOperationType.EXPENSE_OR_BILL
            intentOperation != SemanticOperationType.UNKNOWN -> intentOperation
            topRuleHit != null -> topRuleHit.operationType
            else -> SemanticOperationType.UNKNOWN
        }

        val resolvedHits = if (hits.none { it.operationType == primaryOperation } &&
            primaryOperation != SemanticOperationType.UNKNOWN
        ) {
            listOf(VoiceSemanticTermHit(primaryOperation.titleAr, primaryOperation, 100)) + hits
        } else {
            hits.sortedByDescending { it.priority }
        }

        val amount = previewIntent.amount.takeIf { it > 0.0 }
            ?: LocalAccountingNLP.extractAmount(normalized).takeIf { it > 0.0 }

        val product = previewIntent.productItems.firstOrNull()?.productName?.takeIf { it.isNotBlank() }
        val party = previewIntent.partyName?.takeIf { it.isNotBlank() }
        val box = previewIntent.cashBoxName?.takeIf { it.isNotBlank() }

        val ready = when (previewIntent.action) {
            "REPORT", "FINANCIAL_STATEMENTS", "AUDIT", "TRIAL_BALANCE", "INVENTORY_QUERY", "QUERY" -> true
            "SALE_INVOICE", "PURCHASE_INVOICE" -> previewIntent.productItems.isNotEmpty()
            "WAREHOUSE_TRANSFER" -> previewIntent.productItems.isNotEmpty() && !previewIntent.warehouseName.isNullOrBlank()
            "MANAGE_ENTITY" -> !previewIntent.entityOperation.isNullOrBlank()
            "TRANSACTION" -> previewIntent.transactionType != null && (amount ?: 0.0) > 0.0
            else -> false
        }

        return VoiceStreamAnalysis(
            normalizedTranscript = normalized,
            primaryOperation = primaryOperation,
            matchedTerms = resolvedHits,
            previewIntent = previewIntent,
            extractedAmount = amount,
            extractedParty = party,
            extractedProduct = product,
            extractedCashBox = box,
            isReadyToExecute = ready
        )
    }

    fun mapIntentToSemanticOperation(intent: ParsedAccountingIntent, rawText: String = ""): SemanticOperationType {
        return when (intent.action) {
            "REPORT", "FINANCIAL_STATEMENTS", "AUDIT", "TRIAL_BALANCE", "INVENTORY_QUERY", "QUERY" ->
                SemanticOperationType.REPORT_QUERY
            "SALE_INVOICE" -> SemanticOperationType.SALE_INVOICE
            "PURCHASE_INVOICE" -> SemanticOperationType.PURCHASE_INVOICE
            "WAREHOUSE_TRANSFER" -> SemanticOperationType.WAREHOUSE_TRANSFER
            "MANAGE_ENTITY" -> {
                if (intent.entityOperation == "TRANSFER_CASH") SemanticOperationType.CASH_TRANSFER
                else SemanticOperationType.ENTITY_MANAGEMENT
            }
            "TRANSACTION" -> when (intent.transactionType) {
                TransactionType.CUSTOMER_RECEIPT -> SemanticOperationType.CUSTOMER_RECEIPT
                TransactionType.SUPPLIER_PAYMENT -> SemanticOperationType.SUPPLIER_PAYMENT
                TransactionType.CUSTOMER_NEW_DEBIT -> SemanticOperationType.CUSTOMER_OPENING_BALANCE
                TransactionType.SUPPLIER_NEW_CREDIT -> SemanticOperationType.SUPPLIER_OPENING_BALANCE
                TransactionType.INCOME -> SemanticOperationType.INCOME_INTEREST_OR_REVENUE
                TransactionType.EXPENSE -> {
                    if (AccountingTaxonomy.isExplicitInvoiceQuery(rawText) &&
                        !AccountingTaxonomy.isInterestExpenseContext(rawText)
                    ) {
                        if (AccountingTaxonomy.detectTradeDirection(rawText) == "PURCHASE") {
                            SemanticOperationType.PURCHASE_INVOICE
                        } else {
                            SemanticOperationType.SALE_INVOICE
                        }
                    } else {
                        SemanticOperationType.EXPENSE_OR_BILL
                    }
                }
                TransactionType.TRANSFER -> SemanticOperationType.CASH_TRANSFER
                TransactionType.SETTLEMENT -> SemanticOperationType.SETTLEMENT
                TransactionType.PRODUCT_SALE -> SemanticOperationType.SALE_INVOICE
                TransactionType.PRODUCT_PURCHASE -> SemanticOperationType.PURCHASE_INVOICE
                null -> SemanticOperationType.UNKNOWN
            }
            else -> SemanticOperationType.UNKNOWN
        }
    }
}
