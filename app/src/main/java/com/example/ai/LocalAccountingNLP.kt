package com.example.ai

import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionType
import java.util.regex.Pattern

data class ParsedInvoiceItem(
    val productName: String,
    val quantity: Double = 1.0,
    val unitPrice: Double? = null,
    val unit: String = ""
)

data class ParsedAccountingIntent(
    val action: String, // "TRANSACTION", "QUERY", "CHAT", "QUESTION", "REMEMBER", "ADVICE", "REPORT", "MANAGE_ENTITY", "AUDIT", "RECONCILE", "FINANCIAL_STATEMENTS", "SALE_INVOICE", "PURCHASE_INVOICE", "WAREHOUSE_TRANSFER", "ADJUST_STOCK", "INVENTORY_QUERY"
    val transactionType: TransactionType? = null,
    val partyName: String? = null,
    val partyType: PartyType? = null,
    val partyPhone: String? = null,
    val cashBoxName: String? = null,
    val targetCashBoxName: String? = null,
    val category: String = "",
    val currency: String = "",
    val amount: Double = 0.0,
    val description: String = "",
    val replyMessage: String = "",
    val learnedMemoryCategory: String? = null,
    val learnedMemoryKey: String? = null,
    val learnedMemoryFact: String? = null,
    val reportType: String? = null, // "DAILY", "PARTY", "CASH", "CUSTOM"
    val entityOperation: String? = null,
    val entityType: String? = null,
    val newName: String? = null,
    val initialBalance: Double = 0.0,
    // Sales, Purchases & Multi-Warehouse fields
    val warehouseName: String? = null,
    val targetWarehouseName: String? = null,
    val productItems: List<ParsedInvoiceItem> = emptyList(),
    val isCash: Boolean? = null,
    val paidAmount: Double? = null,
    val discount: Double = 0.0,
    val productUnit: String? = null,
    val costPrice: Double? = null,
    val sellingPrice: Double? = null,
    val initialQuantity: Double = 0.0,
    val transactionDateMillis: Long? = null,
    val transactionDateLabel: String? = null,
    val subCommands: List<String> = emptyList(),
    // Rich Reporting Engine filters & bounds
    val reportStartDateMillis: Long? = null,
    val reportEndDateMillis: Long? = null,
    val reportDateRangeLabel: String? = null,
    val minAmount: Double? = null,
    val maxAmount: Double? = null,
    val sortBy: String? = null,
    val filterLowStockOnly: Boolean = false,
    val filterPartyTypeOnly: PartyType? = null,
    val targetTxTypes: List<TransactionType> = emptyList(),
    val voucherNumberFilter: Long? = null,
    val searchKeyword: String? = null,
    // Paper reference & trade query filters
    val referenceNumber: String = "",
    val referenceFilter: String? = null,
    val hasReferenceOnly: Boolean = false,
    val invoiceNumberFilter: String? = null,
    val tradeDirectionFilter: String? = null,
    val isCashBoxExplicit: Boolean = false,
    val isWarehouseExplicit: Boolean = false,
    // Deep DB Schema & Validation fields
    val productSku: String? = null,
    val minAlertQuantity: Double? = null,
    val warehouseLocation: String? = null,
    val warehouseManager: String? = null,
    val monthlyBudget: Double? = null,
    val extraNotes: String? = null,
    val hasExplicitQuantityOrAmount: Boolean? = null,
    val missingRequiredFields: List<String> = emptyList(),
    val defaultedFields: List<String> = emptyList()
)

object LocalAccountingNLP {

    private val KNOWN_UNITS = listOf(
        "كرتون", "كراتين", "كيلو", "كجم", "كغ", "حبة", "حبات", "قطعة", "قطع",
        "علبة", "علب", "طرد", "طرود", "لتر", "متر", "باكيت", "درزن", "شدة", "كيس", "أكياس", "جالون"
    )

    fun parse(
        input: String,
        defaultCurrencySymbol: String = "ر.ي",
        defaultCashBoxName: String = "الصندوق الرئيسي",
        availableCategories: List<String> = emptyList(),
        activeMemories: List<com.example.data.model.AiMemoryFact> = emptyList(),
        availableProducts: List<String> = emptyList(),
        availableWarehouses: List<String> = emptyList(),
        defaultWarehouseName: String = "المخزن الرئيسي",
        nowMillis: Long = System.currentTimeMillis(),
        availableParties: List<String> = emptyList(),
        availableCashBoxes: List<String> = emptyList()
    ): ParsedAccountingIntent {
        val rawIntent = parseCore(
            input = input,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = defaultCashBoxName,
            availableCategories = availableCategories,
            activeMemories = activeMemories,
            availableProducts = availableProducts,
            availableWarehouses = availableWarehouses,
            defaultWarehouseName = defaultWarehouseName,
            nowMillis = nowMillis,
            availableParties = availableParties,
            availableCashBoxes = availableCashBoxes
        )
        if (rawIntent.action !in setOf(
                "TRANSACTION",
                "SALE_INVOICE",
                "PURCHASE_INVOICE",
                "WAREHOUSE_TRANSFER",
                "ADJUST_STOCK",
                "RECONCILE",
                "MANAGE_ENTITY"
            )
        ) {
            return rawIntent
        }
        if (rawIntent.entityOperation in setOf(
                "PIN_SESSION_WAREHOUSE",
                "PIN_SESSION_CASH_BOX",
                "UNPIN_SESSION_CONTEXT",
                "DELETE_TRANSACTION",
                "ADD_CURRENCY",
                "SET_DEFAULT_CURRENCY"
            )
        ) {
            return rawIntent
        }
        return BatchSchemaMapper.enrichAndInspect(
            intent = rawIntent,
            rawText = input,
            defaultCashBoxName = defaultCashBoxName,
            defaultWarehouseName = defaultWarehouseName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            nowMillis = nowMillis
        ).enrichedIntent
    }

    private fun parseCore(
        input: String,
        defaultCurrencySymbol: String = "ر.ي",
        defaultCashBoxName: String = "الصندوق الرئيسي",
        availableCategories: List<String> = emptyList(),
        activeMemories: List<com.example.data.model.AiMemoryFact> = emptyList(),
        availableProducts: List<String> = emptyList(),
        availableWarehouses: List<String> = emptyList(),
        defaultWarehouseName: String = "المخزن الرئيسي",
        nowMillis: Long = System.currentTimeMillis(),
        availableParties: List<String> = emptyList(),
        availableCashBoxes: List<String> = emptyList()
    ): ParsedAccountingIntent {
        val text = input.trim()
        val lowerText = normalizeArabicDigits(text).lowercase()
        val normLower = AccountingTaxonomy.normalizeForMatching(text)

        // 0. Explicit memory instruction
        if (text.startsWith("تذكر ان", ignoreCase = true) ||
            text.startsWith("تذكر أن", ignoreCase = true) ||
            text.startsWith("احفظ عندك", ignoreCase = true) ||
            text.startsWith("احفظ ان", ignoreCase = true) ||
            text.startsWith("احفظ أن", ignoreCase = true) ||
            lowerText.startsWith("remember that") ||
            lowerText.startsWith("remember:")
        ) {
            val fact = text.replace(
                Regex("^(تذكر أن|تذكر ان|احفظ عندك أن|احفظ عندك ان|احفظ عندك|احفظ أن|احفظ ان|remember that|remember:)\\s*", RegexOption.IGNORE_CASE),
                ""
            ).trim()
            if (fact.isNotBlank()) {
                val key = if (fact.length > 25) fact.take(25) + "..." else fact
                return ParsedAccountingIntent(
                    action = "REMEMBER",
                    replyMessage = "🧠 تم حفظ هذه المعلومة في ذاكرة المحاسب بنجاح: \"$fact\". سأعتمدها في المعاملات والاستشارات القادمة!",
                    learnedMemoryCategory = "USER_PREFERENCE",
                    learnedMemoryKey = key,
                    learnedMemoryFact = fact
                )
            }
        }

        // Memory query
        if (lowerText.contains("ماذا تتذكر") || lowerText.contains("ايش تتذكر") || lowerText.contains("شو بتتذكر") || lowerText.contains("ذاكرتك") || lowerText.contains("what do you remember")) {
            val memoriesSummary = if (activeMemories.isNotEmpty()) {
                "🧠 إليك أهم ما أتذكره في ذاكرتي المحاسبية:\n" + activeMemories.take(8).joinToString("\n") { "• [${it.category.titleAr}] ${it.fact}" }
            } else {
                "🧠 ذاكرتي حالياً نظيفة وجاهزة! يمكنك إخباري بأي تفاصيل مثل 'تذكر أن المحل اسمه متجر الأمانة' أو 'تذكر أن محمد مورد البضاعة' وسأحفظها فوراً."
            }
            return ParsedAccountingIntent(
                action = "CHAT",
                replyMessage = memoriesSummary
            )
        }

        // 0.05 Session Context Pinning / Unpinning Directives
        if (matchesAny(normLower, listOf("الغاء التثبيت", "الغاء تثبيت", "الغ التثبيت", "الغ تثبيت", "ارجع للافتراضي", "فك التثبيت", "فك تثبيت", "ازاله التثبيت", "ازالة التثبيت", "reset session context", "unpin warehouse", "unpin cash box", "unpin session"))) {
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UNPIN_SESSION_CONTEXT",
                replyMessage = "🔄 تم إلغاء التثبيت المؤقت وإرجاع الجلسة للإعدادات الافتراضية."
            )
        }
        val hasSessionPinVerb = matchesAny(normLower, listOf("اعتمد", "ثبت", "استخدم", "use ")) &&
            !matchesAny(normLower, listOf("افتراضي", "default")) &&
            !matchesAny(normLower, listOf("بعت", "بيع", "اشتريت", "شراء", "قبضت", "صرفت", "دفعت", "سددت", "sold", "bought", "paid", "received"))
        if (hasSessionPinVerb) {
            val pinWh = extractWarehouseName(text, availableWarehouses)
            if (pinWh != null && matchesAny(normLower, listOf("مخزن", "مستودع", "warehouse"))) {
                return ParsedAccountingIntent(
                    action = "MANAGE_ENTITY",
                    entityOperation = "PIN_SESSION_WAREHOUSE",
                    warehouseName = pinWh,
                    isWarehouseExplicit = true,
                    replyMessage = "📌 تم اعتماد **$pinWh** تلقائياً لجميع عمليات المخزون والفواتير القادمة في هذه الجلسة."
                )
            }
            val pinBox = extractCashBoxName(text, availableCashBoxes)
            if (pinBox != null && matchesAny(normLower, listOf("صندوق", "خزينة", "خزينه", "بنك", "cash box", "bank", "box"))) {
                return ParsedAccountingIntent(
                    action = "MANAGE_ENTITY",
                    entityOperation = "PIN_SESSION_CASH_BOX",
                    cashBoxName = pinBox,
                    isCashBoxExplicit = true,
                    replyMessage = "📌 تم اعتماد **$pinBox** تلقائياً لجميع السندات والعمليات النقدية القادمة في هذه الجلسة."
                )
            }
        }

        val dateInfo = ArabicDateParser.extractDateInfo(text)
        val rawDateStripped = dateInfo.strippedText.ifBlank { text }
        val extractedPaperRef = ReferenceNumberUtils.extractReferenceNumber(rawDateStripped).orEmpty()
        val normalizedPaperRef = ReferenceNumberUtils.normalizeReference(extractedPaperRef)
        val textForExtraction = stripReferencePhrases(rawDateStripped).ifBlank { rawDateStripped }
        val refOnlyFlag = ReferenceNumberUtils.hasReferenceOnlyKeyword(lowerText)
        val refSortOrder = ReferenceNumberUtils.detectReferenceSortOrder(lowerText)
        val amount = extractAmount(textForExtraction)
        val extractedCurrency = extractCurrency(textForExtraction).ifBlank { defaultCurrencySymbol }
        val explicitCashBoxName = extractCashBoxName(textForExtraction, availableCashBoxes)
        val effectiveCashBox = explicitCashBoxName ?: defaultCashBoxName
        val hasExplicitCashBox = explicitCashBoxName != null

        val extractedInvoiceNums = AccountingTaxonomy.extractInvoiceNumbers(text)
        val tradeDirFilter = AccountingTaxonomy.detectTradeDirection(lowerText)
        val isSmartAnalytics = AccountingTaxonomy.isSmartAnalyticsQuery(lowerText)

        val looksLikeReportOrQuery = matchesAny(
            lowerText,
            listOf(
                "تقرير", "كشف حساب", "كشف ", "ملخص ", "تحليل ", "تحليلات", "أرصدة ", "ارصدة ",
                "سندات", "السندات", "سجل السندات", "دفتر السندات", "دفتر اليومية", "سجل اليومية",
                "قيود اليومية", "إيصالات", "ايصالات", "الإيصالات", "الايصالات",
                "المقبوضات", "المدفوعات", "التحويلات النقدية", "التسويات",
                "حالة المخزون", "حركة المخزون", "حركات المخزون", "حركة المخازن", "حركات المخازن",
                "حركة المستودع", "حركة الصنف", "حركة صنف", "حركة الأصناف", "حركة الاصناف",
                "حركة المنتجات", "حركة منتج", "حركات الأصناف", "حركات الصنف", "تحويلات المخازن",
                "النواقص", "المنتجات الناقصة", "كم باقي", "كم المتبقي", "كم متوفر",
                "الأرباح والخسائر", "أرباح وخسائر", "قائمة الدخل", "ميزان المراجعة", "الميزانية",
                "المركز المالي", "ديون العملاء", "التزامات الموردين", "مصروفات ", "مصاريف ",
                "فواتير المبيعات", "فواتير المشتريات", "فواتير بيع", "فواتير شراء",
                "مبيعات صنف", "مبيعات الصنف", "مبيعات منتج", "مبيعات عميل", "مبيعات العميل",
                "مشتريات صنف", "مشتريات الصنف", "مشتريات منتج", "مشتريات مورد", "مشتريات المورد",
                "سجل المبيعات", "سجل المشتريات", "تقرير المبيعات", "تقرير المشتريات",
                "تفاصيل فاتورة", "تفاصيل الفاتورة", "فاتورة رقم", "فواتير رقم",
                "مؤشرات الأداء", "مؤشرات الاداء", "تحليل ذكي", "تقرير ذكي",
                "أكثر الأصناف", "اكثر الاصناف", "أفضل العملاء", "افضل العملاء", "الأصناف الراكدة",
                "عمليات فوق", "عمليات أكبر", "حركة صندوق", "تصدير", "أظهر", "اظهر",
                "بين لي", "وضح لي", "ابحث", "استعلام", "استخرج", "تفاصيل ",
                "report", "statement", "summary", "vouchers", "voucher report",
                "receipts report", "payments report", "receipts", "payments",
                "inventory movement", "stock movement", "product movement", "item movement",
                "sales report", "purchases report", "invoice #", "invoice number", "smart analytics", "kpi",
                "paper ref", "with reference", "sorted by reference", "sort by reference", "sort by ref"
            )
        ) || (amount == 0.0 && matchesAny(lowerText, listOf("voucher", "receipt voucher", "payment voucher"))) ||
            extractedInvoiceNums != null || isSmartAnalytics ||
            (normLower.contains("حركه") && findMatchingProductName(text, availableProducts) != null)

        // 0.1 Audit Trigger
        if (matchesAny(lowerText, listOf("تدقيق", "دقق", "فحص الحسابات", "راجع الحسابات", "مراجعة مالية", "audit", "كشف الأخطاء", "شذوذ مالي", "فحص القيود"))) {
            return ParsedAccountingIntent(
                action = "AUDIT",
                reportType = "AUDIT",
                replyMessage = "جاري تنفيذ التدقيق المالي المحاسبي لكافة العمليات والصناديق والقيود والمخازن..."
            )
        }

        // 0.2 Stock Adjustment vs Cash Box Reconciliation (never intercept read-only report/query requests!)
        val mentionsWarehouseOrProduct = matchesAny(lowerText, listOf("مخزن", "مستودع", "منتج", "صنف", "بضاعة", "مخزون", "warehouse", "product", "stock", "inventory")) ||
                findMatchingProductName(text, availableProducts) != null

        if (!looksLikeReportOrQuery && (
                matchesAny(lowerText, listOf("جرد الصنف", "جرد منتج", "جرد البضاعة", "تسوية كمية", "تعديل كمية", "تسوية مخزون", "adjust stock")) ||
                    (matchesAny(lowerText, listOf("جرد", "تسوية")) && mentionsWarehouseOrProduct && !normLower.contains("صندوق"))
            )
        ) {
            val explicitWh = extractWarehouseName(textForExtraction, availableWarehouses)
            val whName = explicitWh ?: defaultWarehouseName
            val matchedProduct = findMatchingProductName(textForExtraction, availableProducts)
                ?: extractEntityNameAfterKeywords(
                    textForExtraction,
                    listOf("الصنف", "صنف", "المنتج", "منتج", "مخزون", "كمية", "stock"),
                    stopWords = listOf("أصبح", "اصبح", "إلى", "الى", "في", "بمخزن", "مخزن", "مستودع", "بمستودع", "to")
                )
            val numbers = extractAllNumbers(textForExtraction)
            val hasExplicitQty = numbers.isNotEmpty()
            val qty = numbers.lastOrNull() ?: 0.0
            return ParsedAccountingIntent(
                action = "ADJUST_STOCK",
                warehouseName = whName,
                isWarehouseExplicit = explicitWh != null,
                amount = qty,
                hasExplicitQuantityOrAmount = hasExplicitQty,
                productItems = if (matchedProduct.isNotBlank()) listOf(ParsedInvoiceItem(productName = matchedProduct, quantity = qty)) else emptyList(),
                description = text,
                replyMessage = "تسوية وجرد كمية الصنف [$matchedProduct] إلى $qty في $whName",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // Cash Box Reconciliation
        if (!looksLikeReportOrQuery && matchesAny(lowerText, listOf("تسوية صندوق", "جرد الصندوق", "جردت الصندوق", "تسوية الرصيد الفعلي", "reconcile", "تطابق الصندوق"))) {
            val extractedBox = explicitCashBoxName
                ?: extractEntityNameAfterKeywords(
                    textForExtraction,
                    listOf("الصندوق", "صندوق", "الخزينة", "البنك", "cash box"),
                    stopWords = listOf("بمبلغ", "مبلغ", "برصيد", "رصيد", "إلى", "الى", "to", "balance")
                ).takeIf { it.isNotBlank() }
            val boxName = extractedBox ?: defaultCashBoxName
            val hasExplicitAmt = extractAllNumbers(textForExtraction).isNotEmpty()
            return ParsedAccountingIntent(
                action = "RECONCILE",
                cashBoxName = boxName,
                isCashBoxExplicit = extractedBox != null,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitAmt,
                description = text,
                replyMessage = "تسوية وجرد رصيد الصندوق $boxName",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        val reportDateRange = ArabicDateParser.extractDateRange(text, nowMillis)
        val reportTextClean = reportDateRange.strippedText.ifBlank { text }
        val minAmountFilter = extractNumberAfterKeywords(
            reportTextClean,
            listOf("فوق مبلغ", "فوق", "أكبر من", "اكبر من", "أكثر من", "اكثر من", "أعلى من", "اعلى من", "above", "over", "min")
        )
        val maxAmountFilter = extractNumberAfterKeywords(
            reportTextClean,
            listOf("تحت مبلغ", "تحت", "أقل من", "اقل من", "أصغر من", "اصغر من", "below", "under", "max")
        )

        // 0.3 Financial Statements / Trial Balance / Profit & Loss
        if (matchesAny(lowerText, listOf("قائمة الدخل", "الأرباح والخسائر", "أرباح وخسائر", "صافي الربح", "هامش الربح", "income statement", "profit and loss", "p&l"))) {
            return ParsedAccountingIntent(
                action = "FINANCIAL_STATEMENTS",
                reportType = "PROFIT_LOSS",
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                replyMessage = "تقرير الأرباح والخسائر وقائمة الدخل"
            )
        }

        if (matchesAny(lowerText, listOf("ميزان المراجعة", "ميزان مراجعه", "الميزانية العمومية", "المركز المالي", "القوائم المالية", "trial balance", "balance sheet"))) {
            return ParsedAccountingIntent(
                action = "FINANCIAL_STATEMENTS",
                reportType = "TRIAL_BALANCE",
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                replyMessage = "استعراض ميزان المراجعة والقوائم المالية المزدوجة"
            )
        }

        val matchedKnownParty = findMatchingEntityName(reportTextClean, availableParties)
        val matchedKnownBox = findMatchingEntityName(reportTextClean, availableCashBoxes)
        val matchedKnownWh = extractWarehouseName(reportTextClean, availableWarehouses)
        val matchedKnownProduct = findMatchingProductName(reportTextClean, availableProducts)
        val isComprehensiveMultiDomain = matchesAny(
            lowerText,
            listOf(
                "ملخص شامل", "تقرير شامل", "تقرير عام", "الوضع المالي العام", "كل شيء",
                "شامل لكل", "للأموال والأصناف", "للاموال والاصناف"
            )
        )

        // 0.35 Product Movements with Suppliers & Customers OR Warehouse Inventory Movements
        val mentionsPartyRoleOrEntity = !matchedKnownParty.isNullOrBlank() ||
            matchesAny(lowerText, listOf("عميل", "عملاء", "العملاء", "زبون", "الزبون", "زبائن", "مورد", "موردين", "الموردين", "customer", "client", "supplier"))
        val mentionsProductOrCategory = !matchedKnownProduct.isNullOrBlank() ||
            matchesAny(lowerText, listOf("الأصناف", "الاصناف", "أصناف", "اصناف", "صنف", "المنتجات", "منتجات", "منتج", "product", "item"))
        val mentionsTradeMovementWord = matchesAny(
            lowerText,
            listOf(
                "حركة", "حركات", "تداول", "توريد", "توريدات", "مسحوبات",
                "اشتراه", "اشترى", "باع", "باعه", "مبيعاً", "مبيعا",
                "مع المورد", "مع العميل", "الموردين والعملاء", "العملاء والموردين"
            )
        )
        val isReadOnlyQuerySignal = looksLikeReportOrQuery ||
            lowerText.contains("؟") || lowerText.contains("?") ||
            matchesWordTrigger(
                lowerText,
                listOf(
                    "ما هي", "ما هو", "ماهي", "ماهو", "وش ", "ايش ", "شو ",
                    "كم ", "من أكثر", "من اكثر", "أكثر ", "اكثر ", "أعطني", "اعطني",
                    "اعرض", "عرض ", "وريني", "هات", "سجل ", "تفاصيل",
                    "أظهر", "اظهر", "بين لي", "وضح", "ابحث", "استعلام", "استخرج",
                    "كل ", "جميع ", "آخر ", "اخر ", "شوف", "طلع لي"
                )
            )
        val extractedVoucherNum = extractVoucherNumber(text)
        val isCreateVoucherImperative = matchesAny(
            lowerText,
            listOf("سجل سند", "سجل لي سند", "أضف سند", "اضف سند", "اعمل سند", "أنشئ سند", "انشئ سند", "حرر سند", "create voucher", "record voucher")
        ) && amount > 0 && extractedVoucherNum == null
        val isPureInvoiceQuery = AccountingTaxonomy.isExplicitInvoiceQuery(lowerText) || extractedInvoiceNums != null
        val isVoucherReportRequest = !isCreateVoucherImperative && !isPureInvoiceQuery && (
            extractedVoucherNum != null ||
                matchesAny(
                    lowerText,
                    listOf(
                        "سندات", "السندات", "سجل السندات", "دفتر السندات", "دفتر اليومية",
                        "سجل اليومية", "قيود اليومية", "إيصالات", "ايصالات", "الإيصالات", "الايصالات",
                        "مقبوضات", "المقبوضات", "مدفوعات", "المدفوعات",
                        "vouchers", "voucher report", "receipts report", "payments report",
                        "receipts", "payments"
                    )
                ) ||
                (matchesAny(lowerText, listOf("سند", "إيصال", "ايصال", "voucher", "receipt voucher", "payment voucher")) &&
                    isReadOnlyQuerySignal && (amount == 0.0 || looksLikeReportOrQuery))
            )

        // Direct explicit invoice number / specific sales or purchases query takes precedence over PRODUCT_PARTY_MOVEMENTS
        val isSpecificSalesOrPurchaseInvoiceQuery = !isComprehensiveMultiDomain && !isSmartAnalytics &&
            (looksLikeReportOrQuery || isReadOnlyQuerySignal) &&
            (extractedInvoiceNums != null || matchesAny(
                lowerText,
                listOf(
                    "فواتير المبيعات", "فواتير المشتريات", "فواتير بيع", "فواتير شراء",
                    "فاتورة رقم", "فواتير رقم", "تفاصيل فاتورة", "تفاصيل الفاتورة",
                    "مبيعات صنف", "مبيعات الصنف", "مبيعات منتج", "مبيعات المنتج",
                    "مشتريات صنف", "مشتريات الصنف", "مشتريات منتج", "مشتريات المنتج",
                    "مبيعات للعميل", "مبيعات العميل", "مشتريات من المورد", "مشتريات المورد",
                    "sales report", "purchases report", "sales of", "purchases of", "invoice #"
                )
            ))

        if (!isComprehensiveMultiDomain && !isSmartAnalytics && !isSpecificSalesOrPurchaseInvoiceQuery && isReadOnlyQuerySignal &&
            (
                matchesAny(lowerText, listOf("مع الموردين", "مع العملاء", "الموردين والعملاء", "العملاء والموردين", "ما اشتراه العميل", "ما باعه المورد", "أكثر الأصناف مبيعاً", "اكثر الاصناف مبيعا", "أكثر المنتجات مبيعاً", "توريدات الموردين للأصناف", "مسحوبات العميل")) ||
                    (mentionsProductOrCategory && mentionsPartyRoleOrEntity && (mentionsTradeMovementWord || !lowerText.contains("جرد")))
                )
        ) {
            val resolvedParty = matchedKnownParty
                ?: extractPartyNameFromReportQuery(reportTextClean).takeIf {
                    it.isNotBlank() && it !in listOf("والعملاء", "والموردين", "العملاء", "الموردين", "مع")
                }
            val pTypeFilter = when {
                matchesAny(lowerText, listOf("عملاء", "العملاء", "للعملاء", "العميل", "زبون", "الزبون", "customer")) &&
                    !matchesAny(lowerText, listOf("مورد", "موردين", "الموردين", "supplier")) -> PartyType.CUSTOMER
                matchesAny(lowerText, listOf("مورد", "موردين", "الموردين", "للموردين", "supplier")) &&
                    !matchesAny(lowerText, listOf("عميل", "عملاء", "العملاء", "customer")) -> PartyType.SUPPLIER
                else -> null
            }
            return ParsedAccountingIntent(
                action = "REPORT",
                reportType = "PRODUCT_PARTY_MOVEMENTS",
                partyName = resolvedParty,
                filterPartyTypeOnly = pTypeFilter,
                warehouseName = matchedKnownWh,
                productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                replyMessage = "تقرير حركة الأصناف مع العملاء والموردين"
            )
        }

        if ((isReadOnlyQuerySignal || !matchedKnownProduct.isNullOrBlank()) &&
            !isSpecificSalesOrPurchaseInvoiceQuery &&
            (
                matchesAny(
                    lowerText,
                    listOf(
                        "حركة المخزون", "حركات المخزون", "حركة المخازن", "حركات المخازن",
                        "حركة المستودع", "حركات المستودع", "تحويلات المخازن", "تحويلات المخزون",
                        "حركة الصنف", "حركة صنف", "حركة المنتج", "حركة منتج",
                        "حركة البضاعة", "صرف وإضافة", "inventory movement", "stock movement",
                        "item movement", "product movement"
                    )
                ) || (!matchedKnownProduct.isNullOrBlank() && lowerText.contains("حركة"))
            )
        ) {
            return ParsedAccountingIntent(
                action = "REPORT",
                reportType = "INVENTORY_MOVEMENTS",
                warehouseName = matchedKnownWh,
                partyName = matchedKnownParty,
                productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                replyMessage = "تقرير حركة المخزون والمستودعات"
            )
        }

        // 0.4 Inventory & Warehouses Queries / Reports
        if (matchesAny(lowerText, listOf(
                "أرصدة المخازن", "ارصدة المخازن", "جرد المخازن", "جرد المخزون", "حالة المخزون",
                "تقرير المخزون", "تقرير المخازن", "تقييم المخزون", "تقييم البضاعة",
                "كم باقي", "كم المتبقي", "كم متوفر", "كم موجود", "النواقص", "المنتجات الناقصة",
                "تقرير المبيعات والمخزون", "المخازن المتاحة", "عرض المخازن", "استعلام مخزون",
                "inventory status", "warehouse stock", "inventory report", "low stock"
            ))
        ) {
            val isLowStock = matchesAny(lowerText, listOf("نواقص", "ناقصة", "منخفض", "نافد", "low stock"))
            return ParsedAccountingIntent(
                action = "INVENTORY_QUERY",
                reportType = "INVENTORY",
                warehouseName = matchedKnownWh,
                productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                filterLowStockOnly = isLowStock,
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                replyMessage = "تقرير حالة المخازن وتقييم المخزون"
            )
        }

        // 0.5 Comprehensive Analytical & Financial Report Routing
        if (isVoucherReportRequest || isSpecificSalesOrPurchaseInvoiceQuery || isSmartAnalytics || looksLikeReportOrQuery || matchesAny(lowerText, listOf(
                "فواتير المبيعات", "فواتير المشتريات", "إجمالي المبيعات", "اجمالي المبيعات",
                "إجمالي المشتريات", "اجمالي المشتريات", "كم مبيعاتي", "كم مشترياتي",
                "تحليل المصاريف", "تحليل المصروفات", "تجاوز الميزانية", "ديون العملاء",
                "أرصدة العملاء", "ارصدة العملاء", "التزامات الموردين", "الذمم"
            ))
        ) {
            val extractedBox = matchedKnownBox ?: extractEntityNameAfterKeywords(
                reportTextClean,
                listOf("صندوق", "الصندوق", "خزينة", "الخزينة", "بنك", "حساب بنكي", "cash box", "bank"),
                stopWords = listOf("من", "إلى", "الى", "اليوم", "أمس", "فوق", "تحت", "هذا", "الشهر", "الأسبوع")
            ).takeIf { it.isNotBlank() && it !in listOf("والسيولة", "النقدية", "المتاحة") }

            when {
                isComprehensiveMultiDomain -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "PERIOD_SUMMARY",
                        cashBoxName = extractedBox,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "التقرير المالي والتشغيلي الشامل"
                    )
                }

                isSmartAnalytics -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "SMART_ANALYTICS",
                        partyName = matchedKnownParty,
                        warehouseName = matchedKnownWh,
                        productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "التحليل المالي والتجاري الذكي ومؤشرات الأداء"
                    )
                }

                isVoucherReportRequest -> {
                    val requestedTypes = detectRequestedVoucherTypes(lowerText)
                    val matchedCat = AccountingTaxonomy.findMatchingNameInText(text, availableCategories)
                        ?: extractSpecificExpenseKeyword(lowerText, availableCategories)
                    val keyword = if (extractedVoucherNum == null &&
                        normalizedPaperRef.isBlank() &&
                        requestedTypes.isEmpty() &&
                        matchedKnownParty.isNullOrBlank() &&
                        extractedBox.isNullOrBlank() &&
                        matchedCat.isBlank()
                    ) {
                        extractSearchKeywordFromQuery(reportTextClean)
                    } else null
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "VOUCHERS",
                        partyName = matchedKnownParty,
                        cashBoxName = extractedBox,
                        category = matchedCat,
                        targetTxTypes = requestedTypes,
                        voucherNumberFilter = extractedVoucherNum,
                        searchKeyword = keyword,
                        minAmount = minAmountFilter,
                        maxAmount = maxAmountFilter,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        sortBy = refSortOrder ?: if (minAmountFilter != null) "HIGHEST" else "NEWEST",
                        referenceFilter = normalizedPaperRef.ifBlank { null },
                        hasReferenceOnly = refOnlyFlag || normalizedPaperRef.isNotBlank(),
                        replyMessage = "تقرير السندات التفصيلي"
                    )
                }

                matchesAny(lowerText, listOf("أرباح", "ارباح", "خسائر", "قائمة الدخل", "صافي الربح", "هامش الربح", "profit", "p&l")) -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "PROFIT_LOSS",
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "تقرير الأرباح والخسائر وقائمة الدخل"
                    )
                }

                (isSpecificSalesOrPurchaseInvoiceQuery || extractedInvoiceNums != null ||
                    matchesAny(lowerText, listOf("مبيعات", "مشتريات", "فواتير", "فاتورة", "sales", "purchases", "invoices", "invoice"))) &&
                    !matchesAny(lowerText, listOf("كشف حساب")) -> {
                    val isCreditFlag = when {
                        matchesAny(lowerText, listOf("آجل", "اجل", "غير مدفوعة", "متبقي", "credit")) -> false
                        matchesAny(lowerText, listOf("نقد", "نقدي", "نقدية", "نقداً", "نقدا", "كاش", "cash")) -> true
                        else -> null
                    }
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "SALES_PURCHASES_DETAILED",
                        partyName = matchedKnownParty,
                        warehouseName = matchedKnownWh,
                        productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                        isCash = isCreditFlag,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        sortBy = refSortOrder ?: "NEWEST",
                        referenceFilter = normalizedPaperRef.ifBlank { null },
                        hasReferenceOnly = refOnlyFlag || normalizedPaperRef.isNotBlank(),
                        invoiceNumberFilter = extractedInvoiceNums,
                        tradeDirectionFilter = tradeDirFilter,
                        replyMessage = "تقرير المبيعات والمشتريات التفصيلي"
                    )
                }

                matchesAny(lowerText, listOf("مصروفات", "مصاريف", "المصروفات", "المصاريف", "ميزانية", "الميزانية التقديرية", "expenses", "expense")) -> {
                    val matchedCat = AccountingTaxonomy.findMatchingNameInText(text, availableCategories)
                        ?: extractSpecificExpenseKeyword(lowerText, availableCategories)
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "EXPENSE_ANALYSIS",
                        category = matchedCat,
                        cashBoxName = extractedBox,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        minAmount = minAmountFilter,
                        maxAmount = maxAmountFilter,
                        replyMessage = "تقرير وتحليل المصروفات التفصيلي"
                    )
                }

                matchesAny(lowerText, listOf("كشف حساب", "كشف العميل", "كشف المورد", "تقرير العميل", "تقرير المورد", "حركات العميل", "حركات المورد", "statement for", "statement of")) -> {
                    val pName = matchedKnownParty ?: extractPartyNameFromReportQuery(reportTextClean)
                    val partyTypeFilter = when {
                        matchesAny(lowerText, listOf("عملاء", "العملاء", "customer")) -> PartyType.CUSTOMER
                        matchesAny(lowerText, listOf("موردين", "الموردين", "supplier")) -> PartyType.SUPPLIER
                        else -> null
                    }
                    return if (!pName.isNullOrBlank()) {
                        ParsedAccountingIntent(
                            action = "REPORT",
                            reportType = "PARTY",
                            partyName = pName,
                            reportStartDateMillis = reportDateRange.startMillis,
                            reportEndDateMillis = reportDateRange.endMillis,
                            reportDateRangeLabel = reportDateRange.label,
                            replyMessage = "كشف حساب $pName"
                        )
                    } else {
                        ParsedAccountingIntent(
                            action = "REPORT",
                            reportType = "PARTIES_TRIAL_BALANCE",
                            filterPartyTypeOnly = partyTypeFilter,
                            reportStartDateMillis = reportDateRange.startMillis,
                            reportEndDateMillis = reportDateRange.endMillis,
                            reportDateRangeLabel = reportDateRange.label,
                            replyMessage = "تقرير أرصدة الحسابات والأطراف"
                        )
                    }
                }

                matchesAny(lowerText, listOf("ديون", "ذمم", "الذمم", "أرصدة العملاء", "ارصدة العملاء", "أرصدة الموردين", "ارصدة الموردين", "مستحقات", "التزامات", "المدينين", "الدائنين", "debtors", "creditors")) -> {
                    val pType = when {
                        matchesAny(lowerText, listOf("عملاء", "العملاء", "عميل", "المدينين", "ما لي")) -> PartyType.CUSTOMER
                        matchesAny(lowerText, listOf("موردين", "الموردين", "مورد", "الدائنين", "ما علي", "التزامات")) -> PartyType.SUPPLIER
                        else -> null
                    }
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "PARTIES_TRIAL_BALANCE",
                        filterPartyTypeOnly = pType,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "تقرير الديون وأرصدة الأطراف"
                    )
                }

                matchesAny(lowerText, listOf("صندوق", "صناديق", "خزينة", "النقدية", "السيولة", "بنك", "cash")) || !matchedKnownBox.isNullOrBlank() -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "CASH",
                        cashBoxName = extractedBox,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "تقرير الصناديق والسيولة النقدية"
                    )
                }

                !matchedKnownParty.isNullOrBlank() -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "PARTY",
                        partyName = matchedKnownParty,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "كشف حساب $matchedKnownParty"
                    )
                }

                !matchedKnownWh.isNullOrBlank() || !matchedKnownProduct.isNullOrBlank() -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = if (lowerText.contains("حركة") || lowerText.contains("تحويل")) "INVENTORY_MOVEMENTS" else "INVENTORY",
                        warehouseName = matchedKnownWh,
                        productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        replyMessage = "تقرير المخزون والمستودعات"
                    )
                }

                minAmountFilter != null || maxAmountFilter != null || normalizedPaperRef.isNotBlank() || refOnlyFlag || refSortOrder != null -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = if (normalizedPaperRef.isNotBlank() || refOnlyFlag) "VOUCHERS" else "CUSTOM_LEDGER",
                        cashBoxName = extractedBox,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        minAmount = minAmountFilter,
                        maxAmount = maxAmountFilter,
                        sortBy = refSortOrder ?: if (minAmountFilter != null) "HIGHEST" else "NEWEST",
                        referenceFilter = normalizedPaperRef.ifBlank { null },
                        hasReferenceOnly = refOnlyFlag || normalizedPaperRef.isNotBlank(),
                        replyMessage = "تقرير العمليات المخصص حسب الفلاتر"
                    )
                }

                matchesAny(lowerText, listOf("اليوم", "اليومية", "حركة اليوم", "ملخص اليوم", "daily")) -> {
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = "DAILY",
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        sortBy = refSortOrder,
                        replyMessage = "تقرير حركة وملخص اليوم التنفيذي"
                    )
                }

                else -> {
                    val pName = matchedKnownParty ?: extractPartyNameFromReportQuery(reportTextClean)
                        .takeIf { it.isNotBlank() && it !in listOf("الشامل", "العام", "المالي", "اليومي", "الأسبوعي", "الشهري", "مفصل", "تفصيلي", "كامل", "احترافي") }
                    val extractedKeyword = if (pName == null && extractedBox == null && normalizedPaperRef.isBlank()) {
                        extractSearchKeywordFromQuery(reportTextClean)
                    } else null
                    val reportKind = when {
                        pName != null -> "PARTY"
                        normalizedPaperRef.isNotBlank() || refOnlyFlag -> "VOUCHERS"
                        !extractedKeyword.isNullOrBlank() -> "CUSTOM_LEDGER"
                        else -> "PERIOD_SUMMARY"
                    }
                    return ParsedAccountingIntent(
                        action = "REPORT",
                        reportType = reportKind,
                        partyName = pName,
                        cashBoxName = extractedBox,
                        searchKeyword = extractedKeyword,
                        minAmount = minAmountFilter,
                        maxAmount = maxAmountFilter,
                        reportStartDateMillis = reportDateRange.startMillis,
                        reportEndDateMillis = reportDateRange.endMillis,
                        reportDateRangeLabel = reportDateRange.label,
                        sortBy = refSortOrder,
                        referenceFilter = normalizedPaperRef.ifBlank { null },
                        hasReferenceOnly = refOnlyFlag || normalizedPaperRef.isNotBlank(),
                        replyMessage = when {
                            pName != null -> "كشف حساب $pName"
                            !extractedKeyword.isNullOrBlank() -> "تقرير مفصل عن [$extractedKeyword]"
                            else -> "التقرير المالي الشامل"
                        }
                    )
                }
            }
        }

        // Balance queries (preserve matched party / cash box / product when present!)
        if (isBalanceQuery(lowerText)) {
            return when {
                !matchedKnownParty.isNullOrBlank() -> ParsedAccountingIntent(
                    action = "REPORT",
                    reportType = "PARTY",
                    partyName = matchedKnownParty,
                    reportStartDateMillis = reportDateRange.startMillis,
                    reportEndDateMillis = reportDateRange.endMillis,
                    reportDateRangeLabel = reportDateRange.label,
                    replyMessage = "كشف حساب $matchedKnownParty"
                )
                !matchedKnownBox.isNullOrBlank() -> ParsedAccountingIntent(
                    action = "REPORT",
                    reportType = "CASH",
                    cashBoxName = matchedKnownBox,
                    reportStartDateMillis = reportDateRange.startMillis,
                    reportEndDateMillis = reportDateRange.endMillis,
                    reportDateRangeLabel = reportDateRange.label,
                    replyMessage = "تقرير رصيد وحركة $matchedKnownBox"
                )
                !matchedKnownProduct.isNullOrBlank() -> ParsedAccountingIntent(
                    action = "INVENTORY_QUERY",
                    reportType = "INVENTORY",
                    warehouseName = matchedKnownWh,
                    productItems = listOf(ParsedInvoiceItem(matchedKnownProduct)),
                    replyMessage = "استعلام عن رصيد الصنف $matchedKnownProduct"
                )
                else -> ParsedAccountingIntent(
                    action = "QUERY",
                    reportStartDateMillis = reportDateRange.startMillis,
                    reportEndDateMillis = reportDateRange.endMillis,
                    reportDateRangeLabel = reportDateRange.label,
                    replyMessage = "استعلام عن الأرصدة والموقف المالي الحالي"
                )
            }
        }

        // ==========================================
        // Delete / Revert Last Transaction
        // ==========================================
        if (matchesAny(lowerText, listOf(
                "احذف آخر عملية", "احذف اخر عملية", "احذف آخر عمليه", "احذف اخر عمليه",
                "امسح آخر عملية", "امسح اخر عملية", "الغاء آخر عملية", "إلغاء آخر عملية",
                "احذف آخر قيد", "احذف اخر قيد", "امسح آخر حركة", "امسح اخر حركة",
                "تراجع عن آخر", "تراجع عن اخر", "delete last transaction", "revert last transaction",
                "احذف العملية الأخيرة", "احذف العملية الاخيرة", "احذف آخر فاتورة", "احذف اخر فاتورة"
            ))
        ) {
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_TRANSACTION",
                replyMessage = "حذف آخر عملية مالية مسجلة وإعادة ضبط الأرصدة والمخزون"
            )
        }

        // ==========================================
        // Warehouse Management (Add / Update / Delete / Set Default)
        // ==========================================
        if (matchesAny(lowerText, listOf(
                "أضف مخزن", "اضف مخزن", "ضيف مخزن", "إضافة مخزن", "اضافة مخزن", "مخزن جديد", "أنشئ مخزن", "انشئ مخزن",
                "أضف المخزن", "اضف المخزن", "ضيف المخزن", "إضافة المخزن", "اضافة المخزن",
                "أضف مستودع", "اضف مستودع", "ضيف مستودع", "إضافة مستودع", "اضافة مستودع", "مستودع جديد", "أنشئ مستودع", "انشئ مستودع",
                "أضف المستودع", "اضف المستودع", "ضيف المستودع",
                "add warehouse", "new warehouse", "create warehouse"
            ))
        ) {
            val whStops = listOf(
                "في", "بموقع", "موقع", "الموقع", "مدير", "المدير", "مديره", "بمدير", "المسؤول", "مسؤول",
                "هاتف", "هاتفه", "جوال", "location", "manager", "phone", "note", "notes", "ملاحظة", "ملاحظات"
            )
            val explicitNamedWh = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf("باسم", "بإسم", "اسم"),
                stopWords = whStops,
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val directWh = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf("أضف", "اضف", "ضيف", "إضافة", "اضافة", "أنشئ", "انشئ", "new", "create", "add"),
                stopWords = whStops,
                allowEmbeddedDigitsBeforeStopWords = true
            )
                .replace(Regex("""^(?:المخزن|مخزن|المستودع|مستودع)\s+(?:الجديد|الجديدة|جديد|جديدة)\s*"""), "مخزن ")
                .replace(Regex("""^(?:الجديد|الجديدة|جديد|جديدة)\s*"""), "")
                .trim()
            val whName = explicitNamedWh.ifBlank { directWh }.ifBlank {
                extractEntityNameAfterKeywords(
                    text = textForExtraction,
                    keywords = listOf("مخزن جديد", "مستودع جديد", "المخزن", "مخزن", "المستودع", "مستودع", "warehouse"),
                    stopWords = whStops,
                    allowEmbeddedDigitsBeforeStopWords = true
                )
            }
            val cleanWh = BatchSchemaMapper.cleanNonPlaceholder(whName)
            val loc = extractEntityNameAfterKeywords(
                textForExtraction,
                listOf("الموقع", "موقع", "في منطقة", "في حي", "بموقع", "في", "location"),
                stopWords = whStops
            )
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_WAREHOUSE",
                warehouseName = cleanWh,
                warehouseLocation = loc.ifBlank { null },
                description = text,
                replyMessage = cleanWh?.let { "إضافة مخزن جديد باسم $it" } ?: "إضافة مخزن جديد (يرجى تحديد اسم المخزن)",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        if (matchesAny(lowerText, listOf("اجعل مخزن", "اجعل مستودع", "المخزن الافتراضي", "تعيين مخزن افتراضي", "default warehouse")) &&
            matchesAny(lowerText, listOf("افتراضي", "رئيسي", "default"))
        ) {
            val whName = extractWarehouseName(text, availableWarehouses)
                ?: extractEntityNameAfterKeywords(text, listOf("مخزن", "المخزن", "مستودع", "المستودع", "warehouse"), stopWords = listOf("هو", "افتراضي", "الافتراضي", "default"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "SET_DEFAULT_WAREHOUSE",
                warehouseName = whName,
                isWarehouseExplicit = true,
                replyMessage = "تعيين $whName كمخزن افتراضي"
            )
        }

        if (matchesAny(lowerText, listOf("عدل المخزن", "عدل اسم المخزن", "تعديل المخزن", "تغيير اسم المخزن", "rename warehouse", "update warehouse"))) {
            val whName = extractWarehouseName(textForExtraction, availableWarehouses)
                ?: extractEntityNameAfterKeywords(textForExtraction, listOf("المخزن", "مخزن", "المستودع", "مستودع", "warehouse"), stopWords = listOf("إلى", "الى", "to"))
            val newWhName = extractAfter(textForExtraction, listOf("إلى", "الى", "to")).takeIf { it.isNotBlank() }
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UPDATE_WAREHOUSE",
                warehouseName = whName,
                newName = newWhName,
                isWarehouseExplicit = true,
                replyMessage = "تعديل المخزن $whName"
            )
        }

        if (matchesAny(lowerText, listOf("احذف مخزن", "امسح مخزن", "حذف مخزن", "احذف المخزن", "احذف مستودع", "حذف مستودع", "delete warehouse"))) {
            val whName = extractWarehouseName(text, availableWarehouses)
                ?: extractEntityNameAfterKeywords(text, listOf("المخزن", "مخزن", "المستودع", "مستودع", "warehouse"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_WAREHOUSE",
                warehouseName = whName,
                isWarehouseExplicit = true,
                replyMessage = "حذف المخزن $whName"
            )
        }

        // ==========================================
        // Add / Update Product (إضافة / تعديل صنف أو منتج)
        // ==========================================
        if (matchesAny(lowerText, listOf(
                "عدل سعر", "غير سعر", "تعديل سعر", "عدل الصنف", "عدل المنتج", "تعديل الصنف", "تعديل المنتج",
                "عدل اسم الصنف", "عدل اسم المنتج", "update product", "edit product", "change price"
            ))
        ) {
            val matchedProd = findMatchingProductName(textForExtraction, availableProducts)
                ?: extractEntityNameAfterKeywords(
                    text = textForExtraction,
                    keywords = listOf("الصنف", "صنف", "المنتج", "منتج", "product", "item"),
                    stopWords = listOf("إلى", "الى", "بسعر", "سعر", "بتكلفة", "تكلفة", "to", "price")
                )
            val sellPrice = extractNumberAfterKeywords(textForExtraction, listOf("سعر البيع", "بسعر بيع", "سعره", "بسعر", "سعر", "إلى", "الى", "selling price", "price", "to"))
            val costP = extractNumberAfterKeywords(textForExtraction, listOf("سعر التكلفة", "بتكلفة", "التكلفة", "تكلفة", "cost"))
            val renamed = if (normLower.contains("اسم") && (normLower.contains("الي") || normLower.contains("to"))) {
                extractAfter(textForExtraction, listOf("إلى", "الى", "to")).takeIf { it.isNotBlank() }
            } else null
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UPDATE_PRODUCT",
                newName = renamed ?: matchedProd,
                productItems = if (matchedProd.isNotBlank()) listOf(ParsedInvoiceItem(productName = matchedProd, quantity = 1.0, unitPrice = sellPrice)) else emptyList(),
                sellingPrice = sellPrice,
                costPrice = costP,
                replyMessage = "تعديل بيانات الصنف $matchedProd"
            )
        }

        if (matchesAny(lowerText, listOf(
                "أضف منتج", "اضف منتج", "ضيف منتج", "إضافة منتج", "اضافة منتج", "منتج جديد",
                "أضف المنتج", "اضف المنتج", "ضيف المنتج",
                "أضف صنف", "اضف صنف", "ضيف صنف", "إضافة صنف", "اضافة صنف", "صنف جديد",
                "أضف الصنف", "اضف الصنف", "ضيف الصنف",
                "add product", "new product", "create product", "add item"
            ))
        ) {
            val pName = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf("باسم", "بإسم", "المنتج", "منتج", "الصنف", "صنف", "product", "item"),
                stopWords = listOf(
                    "بسعر", "سعر", "بتكلفة", "تكلفة", "بكمية", "كمية", "برصيد", "رصيد", "وحدة", "الوحدة", "في",
                    "كود", "الباركود", "باركود", "حد", "الحد", "تصنيف", "التصنيف", "فئة", "الفئة",
                    "sku", "barcode", "category", "min", "price", "cost", "qty", "quantity"
                ),
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val cleanProdName = BatchSchemaMapper.cleanNonPlaceholder(pName)
            val explicitCostP = extractNumberAfterKeywords(
                textForExtraction,
                listOf("سعر الشراء", "بسعر شراء", "سعر شراء", "سعر التكلفة", "بتكلفة", "التكلفة", "تكلفة", "cost price", "purchase price", "cost")
            )
            val explicitSellP = extractNumberAfterKeywords(
                textForExtraction,
                listOf("سعر البيع", "بسعر بيع", "سعر بيع", "للبيع", "سعره", "selling price", "sale price")
            )
            val genericPrice = if (explicitSellP == null && explicitCostP == null) {
                extractNumberAfterKeywords(textForExtraction, listOf("بسعر", "سعر", "price"))
            } else null
            val sellPrice = explicitSellP ?: genericPrice
            val costP = explicitCostP
            val qty = extractNumberAfterKeywords(textForExtraction, listOf("بكمية", "كمية", "الكمية", "رصيد", "quantity", "qty")) ?: 0.0
            val unit = KNOWN_UNITS.firstOrNull { lowerText.contains(it) } ?: "حبة"
            val explicitWh = extractWarehouseName(textForExtraction, availableWarehouses)
            val whName = explicitWh ?: defaultWarehouseName

            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_PRODUCT",
                newName = cleanProdName,
                productUnit = unit,
                sellingPrice = sellPrice ?: costP ?: 0.0,
                costPrice = costP ?: sellPrice ?: 0.0,
                initialQuantity = qty,
                warehouseName = whName,
                isWarehouseExplicit = explicitWh != null,
                description = text,
                replyMessage = cleanProdName?.let { "إضافة الصنف الجديد $it" } ?: "إضافة صنف جديد (اسم الصنف مطلوب)",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // ==========================================
        // Warehouse Stock Transfer vs Cash Box Transfer
        // ==========================================
        val hasTransferVerb = normLower.contains("حول") || normLower.contains("تحويل") || normLower.contains("حولت") ||
            normLower.contains("حولنا") || normLower.contains("نقل") || normLower.contains("انقل") || lowerText.contains("transfer")
        val hasFromMarker = normLower.contains("من") || lowerText.contains("from")
        val hasDestMarker = normLower.contains("الي") || lowerText.contains("to") ||
            normLower.contains(" له ") || normLower.contains("حول له") || normLower.contains("انقل له") || normLower.contains("اليه")

        if (hasTransferVerb && (hasFromMarker || hasDestMarker)) {
            val hasMatchedProd = findMatchingProductName(text, availableProducts) != null
            val hasMatchedWh = availableWarehouses.any { AccountingTaxonomy.findMatchingNameInText(text, listOf(it)) != null }
            val isCashTransferExplicit = matchesAny(lowerText, listOf("صندوق", "خزينة", "بنك", "ريال", "دولار", "دينار", "درهم", "جنيه", "sar", "usd", "yer", "cash box", "bank")) &&
                    !matchesAny(lowerText, listOf("مخزن", "مستودع", "بضاعة", "منتج", "صنف", "warehouse")) &&
                    !hasMatchedProd

            val isWarehouseTransfer = !isCashTransferExplicit && (
                    matchesAny(lowerText, listOf("مخزن", "مستودع", "فرع", "بضاعة", "منتج", "صنف", "warehouse")) ||
                            hasMatchedProd ||
                            hasMatchedWh ||
                            KNOWN_UNITS.any { lowerText.contains(it) }
                    )

            if (isWarehouseTransfer) {
                val hasToMarker = normLower.contains("الي") || lowerText.contains("to")
                val fromWhRaw = if (hasToMarker) {
                    extractBetween(textForExtraction, listOf("من", "from"), listOf("إلى", "الى", "to"))
                } else {
                    extractAfter(textForExtraction, listOf("من", "from"))
                }
                val fromWh = resolveWarehouseToken(fromWhRaw, availableWarehouses)
                val toWh = if (hasToMarker) {
                    resolveWarehouseToken(extractAfter(textForExtraction, listOf("إلى", "الى", "to")), availableWarehouses)
                } else ""
                val transferNums = extractAllNumbers(textForExtraction)
                val hasExplicitQty = transferNums.isNotEmpty()
                val qty = if (hasExplicitQty) extractAmount(textForExtraction) else 0.0
                val matchedProd = findMatchingProductName(textForExtraction, availableProducts)
                    ?: extractBetween(textForExtraction, KNOWN_UNITS + listOf("تحويل", "حولنا", "حول", "انقل", "نقل", "transfer"), listOf("من", "from"))
                        .replace(Regex("(?:^|\\s)(?:له|إليه|اليه)(?=\\s|$)"), " ")
                        .replace(Regex("[0-9٠-٩]+(\\.[0-9٠-٩]+)?"), "")
                        .trim()

                if (matchedProd.isNotBlank() || fromWh.isNotBlank() || toWh.isNotBlank()) {
                    return ParsedAccountingIntent(
                        action = "WAREHOUSE_TRANSFER",
                        warehouseName = fromWh.ifBlank { defaultWarehouseName },
                        isWarehouseExplicit = fromWh.isNotBlank(),
                        targetWarehouseName = toWh.ifBlank { null },
                        amount = qty,
                        hasExplicitQuantityOrAmount = hasExplicitQty,
                        productItems = if (matchedProd.isNotBlank()) listOf(ParsedInvoiceItem(productName = matchedProd, quantity = qty)) else emptyList(),
                        description = if (toWh.isNotBlank()) "تحويل $qty من [$matchedProd] من $fromWh إلى $toWh" else "تحويل $qty من [$matchedProd] من $fromWh",
                        replyMessage = if (toWh.isNotBlank()) "تحويل $qty من [$matchedProd] من $fromWh إلى $toWh" else "تحويل $qty من [$matchedProd] من $fromWh",
                        transactionDateMillis = dateInfo.timestampMillis,
                        transactionDateLabel = dateInfo.formattedLabel
                    )
                }
            }

            // Cash Transfer between Cash Boxes
            val hasToMarker = normLower.contains("الي") || lowerText.contains("to")
            val fromBox = if (hasToMarker) {
                extractBetween(textForExtraction, listOf("من", "from"), listOf("إلى", "الى", "to"))
            } else {
                extractAfter(textForExtraction, listOf("من", "from"))
            }.ifBlank { effectiveCashBox }
            val toBox = if (hasToMarker) {
                extractAfter(textForExtraction, listOf("إلى", "الى", "to"))
            } else ""
            if (isCashTransferExplicit || (fromBox.isNotBlank() && toBox.isNotBlank())) {
                return ParsedAccountingIntent(
                    action = "MANAGE_ENTITY",
                    transactionType = TransactionType.TRANSFER,
                    entityOperation = "TRANSFER_CASH",
                    amount = amount,
                    hasExplicitQuantityOrAmount = extractAllNumbers(textForExtraction).isNotEmpty(),
                    cashBoxName = BatchSchemaMapper.cleanNonPlaceholder(fromBox),
                    isCashBoxExplicit = hasFromMarker,
                    targetCashBoxName = BatchSchemaMapper.cleanNonPlaceholder(toBox),
                    description = text,
                    replyMessage = "تحويل $amount $extractedCurrency من $fromBox إلى $toBox",
                    transactionDateMillis = dateInfo.timestampMillis,
                    transactionDateLabel = dateInfo.formattedLabel
                )
            }
        }

        // ==========================================
        // Sales & Purchases Invoices (BEFORE Cash/Expense fallbacks!)
        // ==========================================
        val saleKeywords = listOf("فاتورة مبيعات", "فاتورة بيع", "بعت", "بعنا", "بيع ", "ابيع", "sold ", "sell ", "sale of ", "sale invoice")
        val purchaseKeywords = listOf("فاتورة مشتريات", "فاتورة شراء", "اشتريت", "اشترينا", "شريت", "توريد", "شراء ", "purchase invoice", "bought ", "purchased ", "purchase of ")

        val matchesSale = matchesAny(lowerText, saleKeywords) || lowerText.startsWith("بيع ")
        val matchesPurchase = matchesAny(lowerText, purchaseKeywords) || lowerText.startsWith("شراء ")

        if (matchesSale || matchesPurchase) {
            val isSale = matchesSale && !matchesPurchase
            val explicitWh = extractWarehouseName(textForExtraction, availableWarehouses)
            val whName = explicitWh ?: defaultWarehouseName
            val parsedItems = extractInvoiceItems(textForExtraction, availableProducts, availableWarehouses)
            val hasExplicitInvoiceVerb = matchesAny(lowerText, listOf("فاتورة مبيعات", "فاتورة بيع", "فاتورة مشتريات", "فاتورة شراء", "توريد", "sale invoice", "purchase invoice"))
            val hasWarehouseOrUnit = explicitWh != null ||
                    normLower.contains("مخزن") ||
                    normLower.contains("مستودع") ||
                    lowerText.contains("warehouse") ||
                    KNOWN_UNITS.any { lowerText.contains(it) } ||
                    findMatchingProductName(text, availableProducts) != null

            // Guard against pure non-inventory expenses like "اشتريت غداء 40 ريال" or pure credit debt "بعت آجل 500 على خالد"
            val consumableExpenseWords = listOf("غداء", "عشاء", "فطور", "بنزين", "ديزل", "شاي", "قهوة للضيافة", "قرطاسية", "وجبة", "تذكرة", "شحن رصيد")
            val looksLikePureExpense = !isSale && !hasExplicitInvoiceVerb && !hasWarehouseOrUnit &&
                    matchesAny(lowerText, consumableExpenseWords) && !normLower.contains("مورد") && !lowerText.contains("supplier")

            val looksLikePureDebt = isSale && !hasExplicitInvoiceVerb && parsedItems.isEmpty() &&
                    (normLower.contains("اجل") || normLower.contains("دين"))

            if (!looksLikePureExpense && !looksLikePureDebt && (parsedItems.isNotEmpty() || hasExplicitInvoiceVerb || hasWarehouseOrUnit)) {
                val isCredit = matchesAny(lowerText, listOf("آجل", "اجل", "على الحساب", "بالأجل", "بالاجل", "دين", "credit", "on account"))
                val isCashExplicit = matchesAny(lowerText, listOf("نقد", "نقدا", "نقداً", "كاش", "cash"))
                val isCash = if (isCredit && !isCashExplicit) false else true
                val paidAmt = extractNumberAfterKeywords(textForExtraction, listOf("دفع منها", "المدفوع", "سدد منها", "paid"))
                val discountAmt = extractNumberAfterKeywords(textForExtraction, listOf("خصم", "بخصم", "discount")) ?: 0.0

                val partyName = if (isSale) {
                    extractPartyName(textForExtraction, listOf("للعميل", "إلى العميل", "الى العميل", "على العميل", "لـ", "على", "للزبون"))
                        .ifBlank { extractEnglishPartyName(textForExtraction, listOf("to customer", "for customer", "to client", "for client", "to")) }
                } else {
                    extractPartyName(textForExtraction, listOf("من المورد", "للمورد", "من شركة", "من"))
                        .ifBlank { extractEnglishPartyName(textForExtraction, listOf("from supplier", "from vendor", "for supplier", "from")) }
                }.takeIf { it.isNotBlank() && !AccountingTaxonomy.normalizedEquals(it, whName) }

                val hasNumericToken = extractAllNumbers(textForExtraction).isNotEmpty()
                val baseItems = if (parsedItems.isNotEmpty()) {
                    parsedItems
                } else if (hasNumericToken || findMatchingProductName(textForExtraction, availableProducts) != null) {
                    val fallbackProductName = findMatchingProductName(textForExtraction, availableProducts)
                        ?: extractFallbackItemName(textForExtraction, partyName)
                    val qty = extractAllNumbers(textForExtraction).firstOrNull() ?: 1.0
                    if (fallbackProductName.isNotBlank()) {
                        listOf(ParsedInvoiceItem(productName = fallbackProductName, quantity = qty))
                    } else emptyList()
                } else {
                    emptyList()
                }

                // If a single item has no inline price (e.g. "بعت 3 قهوة للعميل خالد بسعر 85 نقداً"), recover the explicit unit price from the full text
                val finalItems = if (baseItems.size == 1 && baseItems[0].unitPrice == null) {
                    val trailingUnitPrice = extractNumberAfterKeywords(
                        textForExtraction,
                        listOf("بسعر الوحدة", "سعر الوحدة", "بسعر الحبة", "سعر الحبة", "بسعر", "سعر", "at price", "unit price", "price", "at", "@")
                    )
                    if (trailingUnitPrice != null) {
                        listOf(baseItems[0].copy(unitPrice = trailingUnitPrice))
                    } else {
                        baseItems
                    }
                } else {
                    baseItems
                }

                if (finalItems.isNotEmpty() || hasExplicitInvoiceVerb) {
                    return ParsedAccountingIntent(
                        action = if (isSale) "SALE_INVOICE" else "PURCHASE_INVOICE",
                        transactionType = if (isSale) TransactionType.PRODUCT_SALE else TransactionType.PRODUCT_PURCHASE,
                        partyName = partyName,
                        partyType = if (isSale) PartyType.CUSTOMER else PartyType.SUPPLIER,
                        cashBoxName = effectiveCashBox,
                        isCashBoxExplicit = hasExplicitCashBox,
                        warehouseName = whName,
                        isWarehouseExplicit = explicitWh != null,
                        productItems = finalItems,
                        isCash = if (paidAmt != null && paidAmt > 0) false else isCash,
                        paidAmount = paidAmt,
                        discount = discountAmt,
                        currency = extractedCurrency,
                        amount = amount,
                        hasExplicitQuantityOrAmount = finalItems.isNotEmpty() || hasNumericToken,
                        description = text,
                        replyMessage = if (isSale) "تسجيل فاتورة مبيعات" else "تسجيل فاتورة مشتريات",
                        transactionDateMillis = dateInfo.timestampMillis,
                        transactionDateLabel = dateInfo.formattedLabel,
                        referenceNumber = normalizedPaperRef
                    )
                }
            }
        }

        // ==========================================
        // Existing Entity Management (Customers, Suppliers, Cash Boxes, Expense Categories, Currencies)
        // ==========================================
        val isAddCustomer = matchesAny(lowerText, listOf(
            "أضف عميل", "اضف عميل", "ضيف عميل", "أضف العميل", "اضف العميل", "ضيف العميل",
            "عميل جديد", "تسجيل عميل", "سجل عميل", "سجل العميل",
            "سجل لي عميل", "انشئ عميل", "إنشاء عميل", "افتح حساب عميل", "إضافة عميل",
            "اضافة عميل", "إضافة العميل", "اضافة العميل", "اريد اضافة عميل", "ابغى اضيف عميل",
            "add customer", "new customer", "create customer"
        ))
        val isAddSupplier = matchesAny(lowerText, listOf(
            "أضف مورد", "اضف مورد", "ضيف مورد", "أضف المورد", "اضف المورد", "ضيف المورد",
            "مورد جديد", "تسجيل مورد", "سجل مورد", "سجل المورد",
            "سجل لي مورد", "انشئ مورد", "إنشاء مورد", "افتح حساب مورد", "إضافة مورد",
            "اضافة مورد", "إضافة المورد", "اضافة المورد", "اريد اضافة مورد", "ابغى اضيف مورد",
            "add supplier", "new supplier", "create supplier"
        ))
        val isAddGenericParty = !isAddCustomer && !isAddSupplier && matchesAny(lowerText, listOf(
            "أضف طرف", "اضف طرف", "ضيف طرف", "أضف الطرف", "اضف الطرف", "ضيف الطرف",
            "طرف جديد", "تسجيل طرف", "إضافة طرف", "اضافة طرف", "add party", "new party"
        ))

        if (isAddCustomer || isAddSupplier || isAddGenericParty) {
            val resolvedPartyType: PartyType? = when {
                isAddSupplier -> PartyType.SUPPLIER
                isAddCustomer -> PartyType.CUSTOMER
                else -> null
            }
            val phone = extractPhoneNumber(textForExtraction)
            val pName = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf(
                    "اسمه", "اسم", "باسم", "بإسم", "العميل", "عميل", "المورد", "مورد",
                    "الطرف", "طرف", "عميل جديد", "مورد جديد", "طرف جديد",
                    "customer named", "customer", "supplier", "party"
                ),
                stopWords = listOf(
                    "برقم", "ورقمه", "برقمه", "رقم", "هاتف", "هاتفه", "برصيد", "رصيد", "بمبلغ", "مبلغ",
                    "العنوان", "عنوان", "ايميل", "بريد", "الرقم", "ضريبي", "سجل", "ايبان", "الشركة",
                    "phone", "with balance", "balance", "address", "email"
                ),
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(pName)
            val openingBal = extractNumberAfterKeywords(
                textForExtraction,
                listOf("برصيد افتتاحي", "رصيد افتتاحي", "برصيد", "رصيد", "بمبلغ", "مبلغ", "with balance", "balance")
            ) ?: amount

            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_PARTY",
                partyType = resolvedPartyType,
                partyName = cleanParty,
                partyPhone = phone.ifBlank { null },
                initialBalance = openingBal,
                amount = openingBal,
                description = text,
                replyMessage = "إضافة ${when (resolvedPartyType) { PartyType.CUSTOMER -> "العميل"; PartyType.SUPPLIER -> "المورد"; null -> "الطرف" }} ${cleanParty ?: ""}".trim(),
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // Update Party
        val isUpdateParty = matchesAny(lowerText, listOf(
            "عدل العميل", "تعديل العميل", "عدل بيانات العميل", "عدل اسم العميل", "تغيير اسم العميل",
            "عدل رقم العميل", "تعديل رقم العميل", "عدل هاتف العميل", "عدل رصيد العميل", "تعديل رصيد العميل",
            "عدل المورد", "تعديل المورد", "عدل بيانات المورد", "عدل اسم المورد", "تغيير اسم المورد",
            "عدل رقم المورد", "تعديل رقم المورد", "عدل رصيد المورد", "تعديل رصيد المورد",
            "update customer", "edit customer", "update supplier", "edit supplier"
        ))

        if (isUpdateParty) {
            val isCustomer = !matchesAny(lowerText, listOf("مورد", "supplier"))
            val phone = extractPhoneNumber(textForExtraction)
            val pName = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf("اسم العميل", "اسم المورد", "العميل", "عميل", "المورد", "مورد", "customer", "supplier"),
                stopWords = listOf("إلى", "الى", "ورقمه", "رقم", "رصيد", "to", "phone"),
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val newName = if (lowerText.contains("اسم") && (lowerText.contains("إلى") || lowerText.contains("الى") || lowerText.contains("to"))) {
                extractAfter(textForExtraction, listOf("إلى", "الى", "to"))
            } else null

            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UPDATE_PARTY",
                partyType = if (isCustomer) PartyType.CUSTOMER else PartyType.SUPPLIER,
                partyName = pName,
                newName = newName,
                partyPhone = phone.ifBlank { null },
                amount = amount,
                replyMessage = "تعديل بيانات ${if (isCustomer) "العميل" else "المورد"} $pName",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // Delete Party
        if (matchesAny(lowerText, listOf(
                "احذف العميل", "امسح العميل", "حذف العميل", "إلغاء العميل", "ازالة العميل",
                "احذف المورد", "امسح المورد", "حذف المورد", "إلغاء المورد", "ازالة المورد",
                "احذف عميل", "امسح عميل", "احذف مورد", "امسح مورد",
                "delete customer", "delete supplier"
            ))
        ) {
            val isCustomer = !matchesAny(lowerText, listOf("مورد", "supplier"))
            val pName = extractEntityNameAfterKeywords(textForExtraction, listOf("العميل", "عميل", "المورد", "مورد", "customer", "supplier"), allowEmbeddedDigitsBeforeStopWords = true)
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_PARTY",
                partyType = if (isCustomer) PartyType.CUSTOMER else PartyType.SUPPLIER,
                partyName = pName,
                replyMessage = "حذف ${if (isCustomer) "العميل" else "المورد"} $pName"
            )
        }

        // Add Cash Box / Bank
        if (matchesAny(lowerText, listOf(
                "أضف صندوق", "اضف صندوق", "ضيف صندوق", "إضافة صندوق", "اضافة صندوق",
                "أنشئ صندوق", "انشئ صندوق", "صندوق جديد", "خزينة جديدة", "حساب بنكي جديد",
                "أضف بنك", "اضف بنك", "ضيف بنك", "إضافة بنك", "اضافة بنك", "افتح حساب بنكي",
                "add cash box", "add bank", "new cash box", "new bank"
            ))
        ) {
            val boxName = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf(
                    "باسم", "بإسم", "اسم", "صندوق جديد", "خزينة جديدة", "حساب بنكي",
                    "أضف بنك", "اضف بنك", "ضيف بنك", "بنك", "الصندوق", "صندوق", "cash box", "bank"
                ),
                stopWords = listOf("برصيد", "رصيد", "بمبلغ", "مبلغ", "ايبان", "حساب", "with balance", "balance", "iban"),
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val cleanBox = BatchSchemaMapper.cleanNonPlaceholder(boxName)
            val openingBal = extractNumberAfterKeywords(
                textForExtraction,
                listOf("برصيد افتتاحي", "رصيد افتتاحي", "برصيد", "رصيد", "بمبلغ", "مبلغ", "with balance", "balance")
            ) ?: amount
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_CASH_BOX",
                cashBoxName = cleanBox,
                amount = openingBal,
                initialBalance = openingBal,
                description = text,
                replyMessage = cleanBox?.let { "إضافة صندوق/حساب بنكي باسم $it" } ?: "إضافة صندوق/حساب بنكي (يرجى تحديد الاسم)",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // Update Cash Box
        if (matchesAny(lowerText, listOf(
                "عدل الصندوق", "تعديل الصندوق", "عدل رصيد الصندوق", "تعديل رصيد الصندوق",
                "عدل اسم الصندوق", "تغيير اسم الصندوق", "عدل الخزينة", "عدل البنك", "update cash box"
            ))
        ) {
            val boxName = extractEntityNameAfterKeywords(textForExtraction, listOf("الصندوق", "صندوق", "الخزينة", "البنك", "cash box"), stopWords = listOf("إلى", "الى", "رصيد", "to"), allowEmbeddedDigitsBeforeStopWords = true)
            val newName = if (lowerText.contains("اسم") && (lowerText.contains("إلى") || lowerText.contains("الى") || lowerText.contains("to"))) {
                extractAfter(textForExtraction, listOf("إلى", "الى", "to"))
            } else null
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UPDATE_CASH_BOX",
                cashBoxName = BatchSchemaMapper.cleanNonPlaceholder(boxName),
                newName = newName,
                amount = amount,
                replyMessage = "تعديل بيانات الصندوق $boxName",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel
            )
        }

        // Delete Cash Box
        if (matchesAny(lowerText, listOf("احذف الصندوق", "امسح الصندوق", "حذف الصندوق", "احذف الخزينة", "احذف البنك", "حذف البنك", "delete cash box"))) {
            val boxName = extractEntityNameAfterKeywords(text, listOf("الصندوق", "صندوق", "الخزينة", "البنك", "cash box"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_CASH_BOX",
                cashBoxName = BatchSchemaMapper.cleanNonPlaceholder(boxName),
                replyMessage = "حذف الصندوق $boxName"
            )
        }

        // Add Expense Category
        if (matchesAny(lowerText, listOf(
                "أضف بند مصروف", "اضف بند مصروف", "ضيف بند مصروف",
                "أضف تصنيف مصروف", "اضف تصنيف مصروف", "ضيف تصنيف مصروف",
                "إضافة بند مصروف", "اضافة بند مصروف", "بند مصروف جديد", "تصنيف مصروف جديد",
                "أضف مصروف جديد", "اضف مصروف جديد",
                "add expense category", "new expense category"
            ))
        ) {
            val catName = extractEntityNameAfterKeywords(
                text = textForExtraction,
                keywords = listOf("باسم", "بإسم", "اسم", "مصروف", "تصنيف", "category"),
                stopWords = listOf("بميزانية", "ميزانية", "الميزانية", "سقف", "budget", "monthly"),
                allowEmbeddedDigitsBeforeStopWords = true
            )
            val cleanCat = BatchSchemaMapper.cleanNonPlaceholder(catName).orEmpty()
            val budgetAmt = extractNumberAfterKeywords(
                textForExtraction,
                listOf("الميزانية الشهرية", "ميزانية شهرية", "بميزانية", "ميزانية", "سقف شهري", "سقف", "monthly budget", "budget")
            )
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_EXPENSE_CATEGORY",
                category = cleanCat,
                monthlyBudget = budgetAmt,
                description = text,
                replyMessage = if (cleanCat.isNotBlank()) "إضافة بند مصروف جديد باسم $cleanCat" else "إضافة بند مصروف (اسم البند مطلوب)"
            )
        }

        // Update Expense Category
        if (matchesAny(lowerText, listOf("عدل بند المصروف", "تعديل بند المصروف", "تغيير اسم بند المصروف", "عدل تصنيف المصروف", "تعديل تصنيف المصروف"))) {
            val catName = extractEntityNameAfterKeywords(text, listOf("المصروف", "بند", "تصنيف", "category"), stopWords = listOf("إلى", "الى", "to"))
            val newName = if (lowerText.contains("إلى") || lowerText.contains("الى") || lowerText.contains("to")) {
                extractAfter(text, listOf("إلى", "الى", "to"))
            } else null
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "UPDATE_EXPENSE_CATEGORY",
                category = catName,
                newName = newName,
                replyMessage = "تعديل بند المصروف $catName"
            )
        }

        // Delete Expense Category
        if (matchesAny(lowerText, listOf("احذف بند المصروف", "احذف تصنيف المصروف", "امسح بند المصروف", "حذف بند المصروف", "delete expense category"))) {
            val catName = extractEntityNameAfterKeywords(text, listOf("المصروف", "بند", "تصنيف", "category"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "DELETE_EXPENSE_CATEGORY",
                category = catName,
                replyMessage = "حذف بند المصروف $catName"
            )
        }

        // Add Currency
        if (matchesAny(lowerText, listOf("أضف عملة", "اضف عملة", "ضيف عملة", "عملة جديدة", "add currency"))) {
            val currName = extractEntityNameAfterKeywords(text, listOf("باسم", "بإسم", "اسم", "عملة", "currency"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "ADD_CURRENCY",
                currency = currName,
                replyMessage = "إضافة عملة جديدة $currName"
            )
        }

        // Change Default Currency
        if (matchesAny(lowerText, listOf("غير العملة", "تغيير العملة", "اجعل العملة", "العملة الافتراضية", "change currency", "default currency"))) {
            val currName = extractEntityNameAfterKeywords(text, listOf("إلى", "الى", "الافتراضية", "currency", "to"))
            return ParsedAccountingIntent(
                action = "MANAGE_ENTITY",
                entityOperation = "SET_DEFAULT_CURRENCY",
                currency = currName,
                replyMessage = "تغيير العملة الافتراضية إلى $currName"
            )
        }

        // ==========================================
        // Standard English Financial Patterns
        // ==========================================
        val hasExplicitTxNum = extractAllNumbers(textForExtraction).isNotEmpty()
        val isQuestionText = lowerText.contains("؟") || lowerText.contains("?")

        if ((matchesAny(lowerText, listOf("paid", "spent", "bought", "cost", "expense voucher", "cash expense")) &&
                matchesAny(lowerText, listOf("for", "on", "rent", "gas", "food", "dinner", "lunch", "coffee", "groceries", "electricity", "water", "bill", "fuel", "taxi", "hotel", "supplies", "expense", "interest", "loan")) &&
                !matchesAny(lowerText, listOf("supplier", "vendor", "receipt"))) ||
            (lowerText.contains("interest") && AccountingTaxonomy.isInterestExpenseContext(text))
        ) {
            val desc = extractEnglishExpenseDesc(normalizeArabicDigits(textForExtraction).lowercase())
            val predictedCat = predictCategory(desc, availableCategories)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                category = predictedCat,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = if (desc.isNotBlank()) desc else "Expense / مصروف",
                replyMessage = "تم تسجيل مصروف بقيمة $amount $extractedCurrency ($desc) في بند [$predictedCat] من $effectiveCashBox",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if ((lowerText.contains("paid") && (lowerText.contains("to") || lowerText.contains("supplier") || lowerText.contains("vendor"))) ||
            matchesAny(lowerText, listOf("payment voucher", "supplier payment", "vendor payment"))
        ) {
            val party = matchedKnownParty ?: extractEnglishPartyName(textForExtraction, listOf("to supplier", "to vendor", "for supplier", "to", "supplier", "vendor"))
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.SUPPLIER_PAYMENT,
                partyName = cleanParty,
                partyType = PartyType.SUPPLIER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Payment to supplier ${cleanParty ?: ""}".trim(),
                replyMessage = "Recorded payment of $amount $extractedCurrency to supplier ${cleanParty ?: ""} / تم تسجيل سند صرف لمورد ${cleanParty ?: ""}",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("received", "collected", "got from", "payment from", "receipt from", "receipt voucher", "customer receipt", "client receipt", "receive from")) ||
            (lowerText.contains("got") && lowerText.contains("from"))
        ) {
            val party = matchedKnownParty ?: extractEnglishPartyName(textForExtraction, listOf("from customer", "from client", "from", "customer", "client"))
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.CUSTOMER_RECEIPT,
                partyName = cleanParty,
                partyType = PartyType.CUSTOMER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Receipt from customer ${cleanParty ?: ""}".trim(),
                replyMessage = "Recorded receipt of $amount $extractedCurrency from ${cleanParty ?: ""} / تم تسجيل سند قبض من العميل ${cleanParty ?: ""}",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("opening balance", "beginning receivable", "customer opening balance", "loaned", "lent", "debt on", "credit to")) &&
            !matchesAny(lowerText, listOf("supplier", "vendor", "payable"))
        ) {
            val party = matchedKnownParty ?: extractEnglishPartyName(textForExtraction, listOf("for customer", "for client", "to customer", "to", "on", "for"))
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.CUSTOMER_NEW_DEBIT,
                partyName = cleanParty,
                partyType = PartyType.CUSTOMER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Opening balance for ${cleanParty ?: ""}".trim(),
                replyMessage = "Recorded opening balance of $amount $extractedCurrency for ${cleanParty ?: ""} / تم تسجيل رصيد افتتاحي للعميل ${cleanParty ?: ""}",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("supplier opening balance", "vendor opening balance", "beginning payable", "borrowed", "debt from", "payable to"))) {
            val party = matchedKnownParty ?: extractEnglishPartyName(textForExtraction, listOf("for supplier", "for vendor", "from supplier", "from", "to", "for"))
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.SUPPLIER_NEW_CREDIT,
                partyName = cleanParty,
                partyType = PartyType.SUPPLIER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Supplier opening balance for ${cleanParty ?: ""}".trim(),
                replyMessage = "Recorded supplier opening balance of $amount $extractedCurrency for ${cleanParty ?: ""} / تم تسجيل التزام مالي / رصيد افتتاحي للمورد ${cleanParty ?: ""}",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("salary", "income", "earned", "revenue", "profit", "bonus", "interest", "yield")) &&
            !AccountingTaxonomy.isInterestExpenseContext(text)
        ) {
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.INCOME,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Income / Salary / إيراد",
                replyMessage = "Recorded income of $amount $extractedCurrency in $effectiveCashBox / تم تسجيل إيراد $amount في $effectiveCashBox",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("transfer", "transferred"))) {
            val toBoxRaw = extractAfter(textForExtraction, listOf("to cash box", "to box", "to bank", "to"))
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.TRANSFER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                targetCashBoxName = BatchSchemaMapper.cleanNonPlaceholder(toBoxRaw),
                isCashBoxExplicit = hasExplicitCashBox,
                description = "Transfer between cash boxes",
                replyMessage = "Transferred $amount $extractedCurrency between cash boxes / تم تحويل المبلغ بين الصناديق",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        // ==========================================
        // Standard Arabic Financial Patterns
        // ==========================================
        val hasCustomerReceiptVerb = matchesAny(
            lowerText,
            listOf(
                "سند قبض", "سند استلام", "وصل استلام", "قبض عميل", "قبض زبون", "قبض من",
                "استلام من", "استلمت", "استلمنا", "قبضت", "قبضنا", "قبض", "سدد لي", "سدد لنا",
                "وصلني", "وصلنا", "أخذت من", "اخذت من", "أخذنا من", "اخذنا من", "تحصيل", "دفعة من"
            )
        )
        if (hasCustomerReceiptVerb && !normLower.contains("مورد") && !normLower.contains("للمورد") && (amount > 0 || !isQuestionText)) {
            val party = matchedKnownParty ?: extractPartyName(
                textForExtraction,
                listOf("من العميل", "من الزبون", "من عميل", "من زبون", "العميل", "الزبون", "عميل", "زبون", "من", "عن", "سدد لي", "سدد لنا")
            )
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            val note = extractNote(textForExtraction, listOf("من", "في", "على", "بخصوص", "عن"))
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.CUSTOMER_RECEIPT,
                partyName = cleanParty,
                partyType = PartyType.CUSTOMER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = note.ifBlank { "سند قبض نقدي من ${cleanParty ?: ""}".trim() },
                replyMessage = "تم تسجيل سند قبض بقيمة $amount $extractedCurrency من ${cleanParty ?: "العميل"} في $effectiveCashBox بنجاح",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        val hasSupplierVerb = matchesAny(
            lowerText,
            listOf(
                "سند صرف لمورد", "سند دفع لمورد", "دفعت ل", "دفعنا ل", "سددت ل", "سددنا ل",
                "أعطيت ل", "اعطيت ل", "اعطينا ل", "صرفت ل", "صرفنا ل",
                "دفع للمورد", "دفع لمورد", "سداد للمورد", "سداد لمورد", "دفعت للمورد",
                "سددت للمورد", "سددنا للمورد", "تسديد مورد"
            )
        ) || (matchesAny(lowerText, listOf("سددت", "سددنا", "سداد", "دفعت", "دفعنا", "أعطيت", "اعطيت", "سند صرف")) &&
            matchesAny(lowerText, listOf("للمورد", "لمورد", "المورد", "لشركة", "لمؤسسة")))
        if (hasSupplierVerb && (amount > 0 || !isQuestionText)) {
            val party = matchedKnownParty ?: extractPartyName(
                textForExtraction,
                listOf("للمورد", "لمورد", "المورد", "لمؤسسة", "لشركة", "لـ", "ل", "إلى", "الى")
            )
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            val note = extractNote(textForExtraction, listOf("ل", "في", "من", "عن"))
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.SUPPLIER_PAYMENT,
                partyName = cleanParty,
                partyType = PartyType.SUPPLIER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = note.ifBlank { "سند صرف / سداد نقدي للمورد ${cleanParty ?: ""}".trim() },
                replyMessage = "تم تسجيل سند صرف بقيمة $amount $extractedCurrency للمورد ${cleanParty ?: ""} من $effectiveCashBox بنجاح",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if ((matchesAny(lowerText, listOf("رصيد افتتاحي", "رصيد سابق", "دين على", "سلفت", "سلفنا", "أقرضت", "اقرضت", "سلف ل", "بعت آجل", "دين لعميل", "سجل على")) &&
                !matchesAny(lowerText, listOf("مورد", "للمورد", "المورد"))) &&
            (amount > 0 || !isQuestionText)
        ) {
            val party = matchedKnownParty ?: extractPartyName(
                textForExtraction,
                listOf("على العميل", "على الزبون", "للعميل", "للزبون", "لعميل", "لزبون", "العميل", "الزبون", "عميل", "زبون", "على", "لـ", "ل")
            )
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            val note = extractNote(textForExtraction, listOf("على", "ل", "مقابل", "عن"))
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.CUSTOMER_NEW_DEBIT,
                partyName = cleanParty,
                partyType = PartyType.CUSTOMER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = note.ifBlank { "رصيد افتتاحي على العميل ${cleanParty ?: ""}".trim() },
                replyMessage = "تم تسجيل رصيد افتتاحي للعميل ${cleanParty ?: ""} بمبلغ $amount $extractedCurrency (ما لك عنده)",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if ((matchesAny(lowerText, listOf("دين من", "اشتريت آجل", "اشترينا آجل", "تداينت من", "استلفت من", "شريت آجل", "دين علي ل")) ||
                (matchesAny(lowerText, listOf("رصيد افتتاحي", "رصيد سابق")) && matchesAny(lowerText, listOf("مورد", "للمورد", "المورد")))) &&
            (amount > 0 || !isQuestionText)
        ) {
            val party = matchedKnownParty ?: extractPartyName(
                textForExtraction,
                listOf("للمورد", "لمورد", "من المورد", "المورد", "من", "لـ", "ل")
            )
            val cleanParty = BatchSchemaMapper.cleanNonPlaceholder(party)
            val note = extractNote(textForExtraction, listOf("من", "ل", "بضاعة", "عن"))
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.SUPPLIER_NEW_CREDIT,
                partyName = cleanParty,
                partyType = PartyType.SUPPLIER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = note.ifBlank { "رصيد افتتاحي / التزام للمورد ${cleanParty ?: ""}".trim() },
                replyMessage = "تم تسجيل التزام مالي / رصيد افتتاحي للمورد ${cleanParty ?: ""} بمبلغ $amount $extractedCurrency (ما عليك له)",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("تحويل", "حولت", "حولنا", "نقلت من صندوق"))) {
            val destRaw = extractAfter(textForExtraction, listOf("إلى صندوق", "الى صندوق", "إلى", "الى", "to"))
            val resolvedDest = extractCashBoxName("صندوق $destRaw", availableCashBoxes) ?: BatchSchemaMapper.cleanNonPlaceholder(destRaw)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.TRANSFER,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                targetCashBoxName = resolvedDest,
                isCashBoxExplicit = hasExplicitCashBox,
                description = "تحويل نقدي بين الصناديق",
                replyMessage = "تم تحويل مبلغ $amount $extractedCurrency بين الصناديق بنجاح",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (AccountingTaxonomy.isInterestExpenseContext(text) && amount > 0) {
            val desc = textForExtraction
                .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|YER|SAR)\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val predictedCat = availableCategories.firstOrNull {
                val n = AccountingTaxonomy.normalizeForMatching(it)
                n.contains("فوائد") || n.contains("رسوم") || n.contains("بنك")
            } ?: "فوائد ورسوم تمويل"
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                category = predictedCat,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = if (desc.isNotBlank()) desc else "مصروف فائدة / تمويل",
                replyMessage = "تم تسجيل مصروف فائدة بقيمة $amount $extractedCurrency في بند [$predictedCat] من $effectiveCashBox",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("صرفت", "صرفنا", "مصروف", "مصاريف", "فاتورة", "بنزين", "ديزل", "وقود", "غداء", "عشاء", "فطور", "إيجار", "ايجار", "شراء", "اشتريت", "اشترينا", "دفعت", "دفعنا", "صيانة", "كهرباء", "مياه", "ماء", "نت", "إنترنت", "انترنت", "اتصالات", "شحن", "توصيل", "تغليف", "رسوم", "ضريبة", "ضرائب", "عمولة", "أجرة", "اجرة", "نقل", "نظافة", "تنظيف", "قرطاسية", "رواتب", "راتب", "بوفيه", "ضيافة", "قهوة", "شاي", "إعلان", "اعلان", "تسويق"))) {
            val desc = textForExtraction
                .replace(Regex("^(صرفت|صرفنا|دفعت|دفعنا|سجل مصروف|مصروف)\\s*"), "")
                .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|YER|SAR)\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val predictedCat = predictCategory(textForExtraction, availableCategories)
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.EXPENSE,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                category = predictedCat,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = if (desc.isNotBlank()) desc else "مصروف ($predictedCat)",
                replyMessage = "تم تسجيل مصروف بقيمة $amount $extractedCurrency في بند [$predictedCat] من $effectiveCashBox",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        if (matchesAny(lowerText, listOf("إيراد", "ايراد", "دخل", "أرباح", "ارباح", "مكافأة", "حافز", "فائدة", "فايدة", "فوائد", "عائد", "عوائد"))) {
            val desc = textForExtraction
                .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|YER|SAR)\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val isInterest = matchesAny(lowerText, listOf("فائدة", "فايدة", "فوائد", "عائد", "عوائد"))
            val defaultDesc = if (isInterest) "فائدة / عائد إيراد" else "إيراد إضافي"
            return ParsedAccountingIntent(
                action = "TRANSACTION",
                transactionType = TransactionType.INCOME,
                amount = amount,
                hasExplicitQuantityOrAmount = hasExplicitTxNum,
                currency = extractedCurrency,
                cashBoxName = effectiveCashBox,
                isCashBoxExplicit = hasExplicitCashBox,
                description = if (desc.isNotBlank()) desc else defaultDesc,
                replyMessage = "تم تسجيل ${if (isInterest) "فائدة / إيراد" else "إيراد نقدي"} بقيمة $amount $extractedCurrency في $effectiveCashBox",
                transactionDateMillis = dateInfo.timestampMillis,
                transactionDateLabel = dateInfo.formattedLabel,
                referenceNumber = normalizedPaperRef
            )
        }

        // Ambiguous Name + Number
        if (amount > 0 && text.split(Regex("\\s+")).size <= 3) {
            val nameCandidate = text.replace(Regex("[0-9٠-٩]+(\\.[0-9٠-٩]+)?"), "").trim()
            if (nameCandidate.isNotBlank()) {
                return ParsedAccountingIntent(
                    action = "QUESTION",
                    amount = amount,
                    partyName = nameCandidate,
                    currency = extractedCurrency,
                    replyMessage = "هل تقصد قبض $amount $extractedCurrency من $nameCandidate، أم دفع له، أم تسجيل دين عليه؟ يرجى التحديد لأقوم بالقيد فوراً."
                )
            }
        }

        // Universal Inquiry Fallback Detector (routes natural-language questions about any accounting/inventory domain to deterministic reports)
        val isGreetingOnly = matchesAny(
            lowerText,
            listOf("السلام عليكم", "مرحبا", "أهلا", "اهلا", "صباح الخير", "مساء الخير", "شكرا", "شكراً", "يعطيك العافية", "كيف حالك", "hello", "hi", "thanks")
        ) && text.split(Regex("\\s+")).size <= 4

        val hasInquiryTrigger = !isGreetingOnly && (
            lowerText.contains("؟") || lowerText.contains("?") ||
                matchesWordTrigger(
                    lowerText,
                    listOf(
                        "كم ", "كم؟", "كم عدد", "ما هي", "ما هو", "ماهي", "ماهو", "وش ", "ايش ", "شو ",
                        "من هو", "من هي", "من أكثر", "من اكثر", "أكثر ", "اكثر ", "أعلى ", "اعلى ",
                        "هل يوجد", "هل هناك", "هل لدينا", "عندنا", "لدي ", "أعطني", "اعطني", "عطني",
                        "اعرض", "عرض ", "أظهر", "اظهر", "بين لي", "وضح", "اشرح", "ابحث", "دور على",
                        "استعلام", "استخرج", "استعرض", "احسب", "هات", "وريني", "شوف", "طلع لي",
                        "ابغى ", "أبغى ", "اريد ", "أريد ", "ممكن ", "جهز", "اعملي", "سوي لي",
                        "كل ", "جميع ", "آخر ", "اخر ", "أول ", "اول ",
                        "تفاصيل", "إجمالي", "اجمالي", "كشف", "تقرير", "تحليل", "رصيد", "أرصدة", "ارصدة",
                        "حركة", "حركات", "ملخص", "جرد", "مقارنة", "قائمة", "سجل", "كمية", "نسبة",
                        "show ", "list ", "find ", "search ", "how many", "how much", "total ", "what is", "which "
                    )
                )
            )

        val hasAccountingDomainNoun = matchesAny(
            lowerText,
            listOf(
                "مال", "أموال", "اموال", "فلوس", "نقد", "سيولة", "صندوق", "صناديق", "خزينة", "بنك",
                "سند", "سندات", "إيصال", "ايصال", "إيصالات", "ايصالات", "قبض", "مقبوضات", "صرف", "مدفوعات",
                "تسوية", "تسويات", "يومية", "دفتر", "مرتجع", "مرتجعات", "عملة", "عملات", "بند", "بنود",
                "عميل", "عملاء", "مورد", "موردين", "حساب", "حسابات", "ذمم", "دين", "ديون",
                "مستحقات", "التزامات", "صنف", "أصناف", "اصناف", "منتج", "منتجات", "بضاعة", "أسعار", "سعر",
                "مخزون", "مخزن", "مخازن", "مستودع", "مستودعات", "نواقص", "نقص",
                "مبيعات", "مبيع", "مشتريات", "شراء", "فاتورة", "فواتير",
                "مصروف", "مصروفات", "مصاريف", "إيراد", "إيرادات", "ربح", "أرباح", "ارباح",
                "خسارة", "خسائر", "ميزانية", "قيد", "قيود", "عملية", "عمليات", "معاملة", "معاملات",
                "حركة", "حركات", "تحويل", "تحويلات", "تقرير", "تقارير", "سجل", "سجلات", "شامل",
                "cash", "inventory", "stock", "product", "warehouse", "voucher", "vouchers", "receipt",
                "customer", "supplier", "sales", "purchase", "invoice", "profit", "expense", "debt", "balance"
            )
        ) || !matchedKnownParty.isNullOrBlank() || !matchedKnownBox.isNullOrBlank() ||
            !matchedKnownWh.isNullOrBlank() || !matchedKnownProduct.isNullOrBlank() ||
            AccountingTaxonomy.findMatchingNameInText(text, availableCategories) != null

        val fallbackSearchKeyword = if (hasInquiryTrigger && normalizedPaperRef.isBlank()) extractSearchKeywordFromQuery(reportTextClean) else null

        if (hasInquiryTrigger && (hasAccountingDomainNoun || !fallbackSearchKeyword.isNullOrBlank() || normalizedPaperRef.isNotBlank() || refOnlyFlag)) {
            val voucherTypesInFallback = detectRequestedVoucherTypes(lowerText)
            val isExplicitInvoiceInFallback = AccountingTaxonomy.isExplicitInvoiceQuery(lowerText)
            val isVoucherInFallback = !isExplicitInvoiceInFallback && (
                extractedVoucherNum != null ||
                    voucherTypesInFallback.isNotEmpty() ||
                    normalizedPaperRef.isNotBlank() ||
                    refOnlyFlag ||
                    matchesAny(lowerText, listOf("سند", "سندات", "إيصال", "ايصال", "إيصالات", "ايصالات", "مقبوضات", "مدفوعات", "يومية", "دفتر", "voucher", "vouchers"))
                )
            val inferredReportType = when {
                isComprehensiveMultiDomain -> "PERIOD_SUMMARY"
                isSmartAnalytics -> "SMART_ANALYTICS"
                isVoucherInFallback -> "VOUCHERS"
                isExplicitInvoiceInFallback -> "SALES_PURCHASES_DETAILED"
                mentionsProductOrCategory && mentionsPartyRoleOrEntity -> "PRODUCT_PARTY_MOVEMENTS"
                matchesAny(lowerText, listOf("حركة المخزون", "حركة المخازن", "حركة المستودع", "حركات المخزون", "حركة الصنف", "حركة صنف", "حركة منتج", "تحويلات المخازن")) ||
                    (!matchedKnownProduct.isNullOrBlank() && normLower.contains("حركه")) -> "INVENTORY_MOVEMENTS"
                matchesAny(lowerText, listOf("مخزون", "مخازن", "مستودع", "نواقص", "جرد", "inventory", "stock")) -> "INVENTORY"
                matchesAny(lowerText, listOf("أرباح", "ارباح", "خسائر", "صافي الربح", "قائمة الدخل", "profit", "income statement")) -> "PROFIT_LOSS"
                matchesAny(lowerText, listOf("مبيعات", "مشتريات", "فواتير", "فاتورة", "sales", "purchase", "invoice")) -> "SALES_PURCHASES_DETAILED"
                matchesAny(lowerText, listOf("مصروف", "مصروفات", "مصاريف", "ميزانية", "expense")) -> "EXPENSE_ANALYSIS"
                !matchedKnownParty.isNullOrBlank() -> "PARTY"
                matchesAny(lowerText, listOf("عميل", "عملاء", "مورد", "موردين", "ديون", "ذمم", "مستحقات", "التزامات", "customer", "supplier", "debt")) -> "PARTIES_TRIAL_BALANCE"
                !matchedKnownBox.isNullOrBlank() || matchesAny(lowerText, listOf("صندوق", "صناديق", "خزينة", "بنك", "سيولة", "أموال", "اموال", "نقد", "cash", "bank")) -> "CASH"
                minAmountFilter != null || maxAmountFilter != null || !fallbackSearchKeyword.isNullOrBlank() -> "CUSTOM_LEDGER"
                else -> "PERIOD_SUMMARY"
            }
            val inferredPartyType = when {
                matchesAny(lowerText, listOf("عملاء", "العملاء", "عميل", "زبون", "الزبون", "customer")) && !matchesAny(lowerText, listOf("مورد", "موردين", "الموردين", "supplier")) -> PartyType.CUSTOMER
                matchesAny(lowerText, listOf("مورد", "موردين", "الموردين", "supplier")) && !matchesAny(lowerText, listOf("عميل", "عملاء", "العملاء", "customer")) -> PartyType.SUPPLIER
                else -> null
            }
            val inferredCat = AccountingTaxonomy.findMatchingNameInText(text, availableCategories)
                ?: extractSpecificExpenseKeyword(lowerText, availableCategories)
            return ParsedAccountingIntent(
                action = "REPORT",
                reportType = inferredReportType,
                partyName = matchedKnownParty,
                cashBoxName = matchedKnownBox,
                warehouseName = matchedKnownWh,
                category = inferredCat,
                productItems = if (!matchedKnownProduct.isNullOrBlank()) listOf(ParsedInvoiceItem(matchedKnownProduct)) else emptyList(),
                filterPartyTypeOnly = inferredPartyType,
                filterLowStockOnly = matchesAny(lowerText, listOf("نواقص", "ناقصة", "ناقص", "منخفض", "نافد", "low stock")),
                targetTxTypes = if (inferredReportType == "VOUCHERS") voucherTypesInFallback else emptyList(),
                voucherNumberFilter = extractedVoucherNum,
                searchKeyword = if (inferredReportType == "CUSTOM_LEDGER" && matchedKnownParty == null && matchedKnownBox == null && inferredCat.isBlank()) fallbackSearchKeyword else null,
                minAmount = minAmountFilter,
                maxAmount = maxAmountFilter,
                reportStartDateMillis = reportDateRange.startMillis,
                reportEndDateMillis = reportDateRange.endMillis,
                reportDateRangeLabel = reportDateRange.label,
                sortBy = refSortOrder,
                referenceFilter = normalizedPaperRef.ifBlank { null },
                hasReferenceOnly = refOnlyFlag || normalizedPaperRef.isNotBlank(),
                invoiceNumberFilter = extractedInvoiceNums,
                tradeDirectionFilter = tradeDirFilter,
                replyMessage = "تقرير تحليلي وفق استفسارك"
            )
        }

        return ParsedAccountingIntent(
            action = "CHAT",
            replyMessage = "أهلاً بك! أنا محاسبك الشخصي الذكي. يمكنك كتابة أو نطق أي عملية، مثل:\n• 'بعت 5 قهوة عربية للعميل أحمد بسعر 85 ريال'\n• 'اشتريت 10 كيلو هيل من المورد خالد بسعر 80 ريال للمخزن الرئيسي'\n• 'حول 3 قهوة من المخزن الرئيسي إلى مخزن جدة'\n• 'استلمت 500 من العميل محمد'\n• 'تقرير حركة المخزون والأصناف مع الموردين والعملاء'"
        )
    }

    // ==========================================
    // Invoice & Warehouse Extraction Helpers
    // ==========================================

    private fun extractInvoiceItems(
        text: String,
        availableProducts: List<String>,
        availableWarehouses: List<String> = emptyList()
    ): List<ParsedInvoiceItem> {
        val norm = normalizeArabicDigits(text)
        // Strip leading verb and trailing party / warehouse / payment clauses for cleaner item segmentation
        var core = norm
            .replace(Regex("^(فاتورة مبيعات|فاتورة بيع|فاتورة مشتريات|فاتورة شراء|مبيعات|مشتريات|توريد|بعت|بعنا|بيع|اشتريت|اشترينا|شراء|شريت|sale invoice|purchase invoice|sold|sell|bought|purchased|purchase of|sale of|purchase|sale)\\s*:?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:للعميل|إلى العميل|الى العميل|على العميل|من المورد|للمورد|في مخزن|من مخزن|إلى مخزن|الى مخزن|في مستودع|من مستودع)\\s+(?:[^\\d\\n]+?(?=\\s+\\d|\\s+بسعر|\\s+سعر|$))\\s*"), "")
            .trim()

        // Trim tail clauses (party, warehouse, payment terms) only from the right side
        val dynamicWhMarkers = availableWarehouses.flatMap { wh ->
            listOf(" in $wh", " from $wh", " to $wh", " في $wh", " من $wh", " إلى $wh", " الى $wh")
        }
        val tailMarkers = listOf(
            " للعميل ", " إلى العميل ", " الى العميل ", " من المورد ", " للمورد ",
            " من مخزن ", " إلى مخزن ", " الى مخزن ", " في مخزن ", " لمخزن ", " للمخزن ",
            " من مستودع ", " إلى مستودع ", " الى مستودع ", " في مستودع ", " لمستودع ", " للمستودع ",
            " من صندوق ", " في صندوق ", " دفع منها ", " المدفوع ", " سدد منها ", " بخصم ",
            " ملاحظة:", " ملاحظة ", " ملاحظات:", " ملاحظات ", " تفاصيل ", " السائق ", " المركبة ", " شروط الدفع ", " ضمان ", " العنوان ", " //", " --",
            " to customer ", " for customer ", " to client ", " for client ", " from supplier ", " from vendor ",
            " in warehouse ", " from warehouse ", " warehouse ", " on credit", " in cash", " paid ", " discount ", " ref ",
            " note:", " notes:", " driver ", " warranty "
        ) + dynamicWhMarkers
        var cutIdx = core.length
        for (marker in tailMarkers) {
            val idx = core.indexOf(marker, ignoreCase = true)
            if (idx in 1 until cutIdx) {
                cutIdx = idx
            }
        }
        core = core.substring(0, cutIdx).trim()

        // Split multi-item lists like "2 قهوة بسعر 85 و 3 هيل بسعر 130" or comma-separated
        val segments = core.split(Regex("\\s*(?:،|,|\\s+و\\s+(?=\\d))\\s*")).filter { it.isNotBlank() }
        val items = mutableListOf<ParsedInvoiceItem>()

        for (seg in segments) {
            val parsed = parseSingleItemSegment(seg, availableProducts)
            if (parsed != null) {
                items.add(parsed)
            }
        }
        return items
    }

    private fun parseSingleItemSegment(segment: String, availableProducts: List<String>): ParsedInvoiceItem? {
        val cleanSeg = segment
            .replace(Regex("\\b(نقداً|نقدا|نقد|كاش|آجل|اجل|بالأجل|بالاجل|دين|ريال يمني|ريال سعودي|ريال|ر\\.ي|ر\\.س|دولار|YER|SAR|USD)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleanSeg.isBlank()) return null

        // Check for explicit unit price marker: "بسعر X" or "سعر X" or "بـ X" or "ب X" or "@ X" or "price X"
        var explicitPrice: Double? = null
        var isTotalAmountMarker = false
        val priceRegex = Regex("(?:بسعر|سعر الحبة|سعر الوحدة|سعر|بـ|ب|بقيمة|بإجمالي|بمبلغ|unit price|at price|price|at|@)\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        val priceMatch = priceRegex.find(cleanSeg)
        var nameAndQtyPart = cleanSeg
        if (priceMatch != null) {
            explicitPrice = priceMatch.groupValues[1].toDoubleOrNull()
            val matchedWord = priceMatch.value
            if (matchedWord.contains("بقيمة") || matchedWord.contains("بإجمالي") || matchedWord.contains("بمبلغ")) {
                isTotalAmountMarker = true
            }
            nameAndQtyPart = cleanSeg.removeRange(priceMatch.range).trim()
        }

        // Extract leading quantity (or number in segment)
        val qtyRegex = Regex("^(\\d+(?:\\.\\d+)?)\\s*(.*)$")
        val qtyMatch = qtyRegex.find(nameAndQtyPart)
        var quantity = 1.0
        var remainingName = nameAndQtyPart
        if (qtyMatch != null) {
            quantity = qtyMatch.groupValues[1].toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
            remainingName = qtyMatch.groupValues[2].trim()
        } else {
            val anyNum = Regex("(\\d+(?:\\.\\d+)?)").find(nameAndQtyPart)
            if (anyNum != null) {
                quantity = anyNum.groupValues[1].toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
                remainingName = nameAndQtyPart.replaceFirst(anyNum.value, "").trim()
            }
        }

        // Extract optional unit right after quantity
        var unit = ""
        val firstWord = remainingName.split(Regex("\\s+")).firstOrNull() ?: ""
        if (firstWord in KNOWN_UNITS) {
            unit = firstWord
            remainingName = remainingName.removePrefix(firstWord).trim()
        }
        remainingName = remainingName.removePrefix("من ").trim()

        // Try matching against known products first
        val matchedKnown = findMatchingProductName(remainingName.ifBlank { segment }, availableProducts)
        val finalName = matchedKnown ?: remainingName
            .replace(Regex("\\s+(من|في|إلى|الى|لـ)\\s+.*$"), "")
            .trim()

        if (finalName.isBlank()) return null

        val unitPrice = if (explicitPrice != null && isTotalAmountMarker && quantity > 0) {
            explicitPrice / quantity
        } else {
            explicitPrice
        }

        return ParsedInvoiceItem(
            productName = finalName,
            quantity = quantity,
            unitPrice = unitPrice,
            unit = unit
        )
    }

    private fun extractFallbackItemName(text: String, partyName: String? = null): String {
        var working = normalizeArabicDigits(text)
        if (!partyName.isNullOrBlank()) {
            working = working.replace(partyName, " ", ignoreCase = true)
        }
        val cleaned = working
            .replace(Regex("""(?:ملاحظة|ملاحظات|تفاصيل|العنوان|السائق|الضمان|شروط الدفع|note|notes|//|--).*$""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("^(فاتورة مبيعات|فاتورة بيع|فاتورة مشتريات|فاتورة شراء|مبيعات|مشتريات|توريد|بعت|بيع|اشتريت|شراء|شريت)\\s*"), "")
            .replace(Regex("\\d+(?:\\.\\d+)?"), "")
            .replace(Regex("\\b(نقداً|نقدا|نقد|كاش|آجل|اجل|ريال|ر\\.س|دولار|من|إلى|الى|في|بسعر|سعر|للعميل|للمورد|العميل|المورد|مخزن|مستودع)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.split(" ").take(8).joinToString(" ").trim()
    }

    private fun findMatchingEntityName(text: String, candidates: List<String>): String? {
        if (candidates.isEmpty()) return null
        return AccountingTaxonomy.findMatchingNameInText(text, candidates.filter { it.isNotBlank() })
    }

    private fun findMatchingProductName(text: String, availableProducts: List<String>): String? {
        if (availableProducts.isEmpty()) return null
        AccountingTaxonomy.findMatchingNameInText(text, availableProducts)?.let { return it }

        // Word-overlap fallback with Arabic/English normalization (e.g. "القهوه" -> "قهوة عربية مختصة")
        val normText = AccountingTaxonomy.stripArabicAlPrefix(AccountingTaxonomy.normalizeEntityKey(text))
        val inputTokens = normText.split(Regex("\\s+")).filter { it.length >= 2 && it !in KNOWN_UNITS }
        for (prod in availableProducts.sortedByDescending { it.length }) {
            val prodTokens = AccountingTaxonomy.stripArabicAlPrefix(AccountingTaxonomy.normalizeEntityKey(prod))
                .split(Regex("\\s+")).filter { it.isNotBlank() }
            if (inputTokens.any { tok -> prodTokens.any { it == tok || (tok.length >= 3 && it.contains(tok)) } }) {
                return prod
            }
        }
        return null
    }

    private fun extractWarehouseName(text: String, availableWarehouses: List<String>): String? {
        val normalized = text
            .replace("للمخزن", "المخزن")
            .replace("بمخزن", "مخزن")
            .replace("لمخزن", "مخزن")
            .replace("للمستودع", "المستودع")
            .replace("بمستودع", "مستودع")
            .replace("لمستودع", "مستودع")
        AccountingTaxonomy.findMatchingNameInText(normalized, availableWarehouses)?.let { return it }

        val whPattern = Regex("""(?:مخزن|المخزن|مستودع|المستودع|warehouse)\s+([^\n،,;:.]+)""", RegexOption.IGNORE_CASE)
        val match = whPattern.find(normalized)
        if (match != null) {
            val stopSet = setOf(
                "نقدا", "نقداً", "نقد", "كاش", "اجل", "آجل", "بالاجل", "بالآجل",
                "بسعر", "للعميل", "للمورد", "الي", "إلى", "الى", "من", "بتاريخ", "تاريخ",
                "on", "credit", "cash", "for", "to", "from", "at", "ref", "and", "all"
            )
            val words = match.groupValues[1].trim().split(Regex("\\s+"))
                .takeWhile { w ->
                    val nw = AccountingTaxonomy.normalizeForMatching(w)
                    nw !in stopSet && !w.matches(Regex(".*[0-9٠-٩].*"))
                }
                .take(6)
            val extracted = words.joinToString(" ").trim()
            if (extracted.isNotBlank()) {
                AccountingTaxonomy.findBestEntityMatch(extracted, availableWarehouses, allowContainerPrefixStrip = true) { it }
                    ?.let { return it }
                return if (AccountingTaxonomy.normalizedEquals(extracted, "الرئيسي")) "المخزن الرئيسي" else extracted
            }
        }

        // English postfix style: "Main Warehouse"
        val engPostfixMatch = Regex("""(?:in|from|to|at)\s+(?:the\s+)?([A-Za-z][A-Za-z\s]{1,30}\s+warehouse)\b""", RegexOption.IGNORE_CASE).find(normalized)
        if (engPostfixMatch != null) {
            val cand = engPostfixMatch.groupValues[1].trim()
            return AccountingTaxonomy.findBestEntityMatch(cand, availableWarehouses, allowContainerPrefixStrip = true) { it } ?: cand
        }
        return null
    }

    private fun extractCashBoxName(text: String, availableCashBoxes: List<String>): String? {
        AccountingTaxonomy.findMatchingNameInText(text, availableCashBoxes)?.let { return it }
        val normalized = text
            .replace("للصندوق", "الصندوق")
            .replace("بالصندوق", "صندوق")
            .replace("لصندوق", "صندوق")
            .replace("للخزينة", "الخزينة")
            .replace("بالخزينة", "خزينة")
            .replace("للبنك", "البنك")
            .replace("بالبنك", "بنك")
        val boxPattern = Regex("""(?:الصندوق|صندوق|الخزينة|خزينة|الخزينه|خزينه|البنك|بنك|cash\s*box|bank)\s+([^\n،,;:.]+)""", RegexOption.IGNORE_CASE)
        val match = boxPattern.find(normalized)
        if (match != null) {
            val stopSet = setOf(
                "نقدا", "نقداً", "نقد", "كاش", "اجل", "آجل", "بسعر", "مبلغ", "بمبلغ", "بقيمة",
                "للعميل", "للمورد", "من", "في", "الي", "إلى", "الى", "بتاريخ", "تاريخ", "بسبب",
                "بنزين", "ايجار", "إيجار", "مصروف", "رواتب", "على", "عن", "for", "from", "to",
                "on", "credit", "cash", "all", "every", "from", "now"
            )
            val words = match.groupValues[1].trim().split(Regex("\\s+"))
                .takeWhile { w ->
                    val nw = AccountingTaxonomy.normalizeForMatching(w)
                    nw !in stopSet && !w.matches(Regex(".*[0-9٠-٩].*"))
                }
                .take(4)
            val extracted = words.joinToString(" ").trim()
            if (extracted.isNotBlank()) {
                AccountingTaxonomy.findBestEntityMatch(extracted, availableCashBoxes, allowContainerPrefixStrip = true) { it }
                    ?.let { return it }
                if (AccountingTaxonomy.normalizedEquals(extracted, "الرئيسي")) return "الصندوق الرئيسي"
                val hasBoxPrefix = match.value.trim().startsWith("صندوق") || match.value.trim().startsWith("الصندوق")
                return if (hasBoxPrefix && !extracted.contains("صندوق")) "صندوق $extracted" else extracted
            }
        }
        return null
    }

    private fun resolveWarehouseToken(raw: String, availableWarehouses: List<String>): String {
        val clean = raw.trim()
        if (clean.isBlank()) return ""
        return AccountingTaxonomy.findBestEntityMatch(clean, availableWarehouses, allowContainerPrefixStrip = true) { it }
            ?: clean
    }

    private fun extractNumberAfterKeywords(text: String, keywords: List<String>): Double? {
        val norm = normalizeArabicDigits(text)
        for (kw in keywords) {
            val regex = Regex("${Regex.escape(kw)}\\s*(\\d+(?:\\.\\d+)?)")
            val match = regex.find(norm)
            if (match != null) {
                return match.groupValues[1].toDoubleOrNull()
            }
        }
        return null
    }

    private fun extractAllNumbers(text: String): List<Double> {
        val norm = normalizeArabicDigits(text).replace(",", "")
        return Regex("\\d+(?:\\.\\d+)?").findAll(norm).mapNotNull { it.value.toDoubleOrNull() }.toList()
    }

    fun normalizeArabicDigits(text: String): String {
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

    fun predictCategory(text: String, customCategories: List<String>): String {
        val lower = text.lowercase()

        for (cat in customCategories) {
            val catLower = cat.lowercase()
            if (lower.contains(catLower) || catLower.contains(lower)) {
                return cat
            }
        }

        return when {
            matchesAny(lower, listOf("إيجار", "ايجار", "سكن", "محل", "مستودع", "شقة", "rent")) ->
                customCategories.firstOrNull { it.contains("إيجار") || it.contains("ايجار") } ?: "إيجار"

            matchesAny(lower, listOf("كهرباء", "ماء", "مياه", "فاتورة", "فواتير", "نت", "انترنت", "هاتف", "اتصالات", "شحن رصيد", "electricity", "water", "bill", "wifi", "internet")) ->
                customCategories.firstOrNull { it.contains("فواتير") || it.contains("مرافق") } ?: "فواتير ومرافق"

            matchesAny(lower, listOf("بنزين", "وقود", "سيارة", "ديزل", "تاكسي", "مواصلات", "شحن", "توصيل", "نقل", "gas", "fuel", "taxi", "transport")) ->
                customCategories.firstOrNull { it.contains("نقل") || it.contains("بنزين") || it.contains("مواصلات") } ?: "نقل ومواصلات وبنزين"

            matchesAny(lower, listOf("راتب", "رواتب", "أجور", "اجور", "عامل", "موظف", "حافز", "مكافأة", "salary", "wage", "employee")) ->
                customCategories.firstOrNull { it.contains("رواتب") || it.contains("أجور") } ?: "رواتب وأجور"

            matchesAny(lower, listOf("صيانة", "تصليح", "قطع غيار", "سباكة", "ورشة", "ترميم", "repair", "maintenance")) ->
                customCategories.firstOrNull { it.contains("صيانة") } ?: "صيانة وتشغيل"

            matchesAny(lower, listOf("قهوة", "شاي", "غداء", "عشاء", "فطور", "مطعم", "بوفيه", "ضيافة", "وجبة", "ماء شرب", "coffee", "tea", "lunch", "dinner", "food")) ->
                customCategories.firstOrNull { it.contains("ضيافة") || it.contains("مأكولات") } ?: "ضيافة وبوفيه ومأكولات"

            matchesAny(lower, listOf("بضاعة", "مشتريات", "شراء", "توريد", "قرطاسية", "مطبوعات", "أغراض", "goods", "supplies", "stock")) ->
                customCategories.firstOrNull { it.contains("بضاعة") || it.contains("مشتريات") } ?: "بضاعة ومشتريات"

            matchesAny(lower, listOf("إعلان", "اعلان", "تسويق", "دعاية", "حملة", "marketing", "ads")) ->
                customCategories.firstOrNull { it.contains("تسويق") || it.contains("إعلان") } ?: "تسويق وإعلانات"

            else ->
                customCategories.firstOrNull { it.contains("نثرية") || it.contains("عامة") }
                    ?: customCategories.firstOrNull()
                    ?: "نثرية ومصروفات عامة"
        }
    }

    private fun extractCurrency(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("دولار") || lower.contains("usd") || lower.contains("$") -> "$"
            lower.contains("يمني") || lower.contains("ريال يمني") || lower.contains("yer") || lower.contains("ر.ي") -> "ر.ي"
            lower.contains("جنيه") || lower.contains("مصر") || lower.contains("egp") -> "ج.م"
            lower.contains("درهم") || lower.contains("aed") -> "د.إ"
            lower.contains("دينار كويتي") || lower.contains("kwd") -> "د.ك"
            lower.contains("قطري") || lower.contains("qar") -> "ر.ق"
            lower.contains("عماني") || lower.contains("omr") -> "ر.ع"
            lower.contains("يورو") || lower.contains("eur") || lower.contains("€") -> "€"
            lower.contains("سعودي") || lower.contains("sar") || lower.contains("ر.س") -> "ر.س"
            else -> ""
        }
    }

    private fun isBalanceQuery(text: String): Boolean {
        if (matchesAny(text, listOf("opening balance", "رصيد افتتاحي", "رصيد سابق", "with balance"))) {
            return false
        }
        return matchesAny(text, listOf(
            "كم رصيد", "رصيد العميل", "رصيد المورد", "رصيد الصندوق", "كم معي", "كم لي", "كم علي",
            "كم باقي", "كم متبقي", "كم بقي", "الأرصدة", "ارصدة", "كشف حساب", "التقرير", "تقرير اليوم",
            "balance", "how much", "net worth", "summary", "check balance"
        ))
    }

    private fun matchesAny(text: String, keywords: List<String>): Boolean {
        val normText = AccountingTaxonomy.normalizeForMatching(text)
        return keywords.any { normText.contains(AccountingTaxonomy.normalizeForMatching(it)) }
    }

    fun extractAmount(text: String): Double {
        val normalized = normalizeArabicDigits(text)
            .replace("$", " ")
            .replace(",", "")

        val pattern = Pattern.compile("(\\d+(\\.\\d+)?)")
        val matcher = pattern.matcher(normalized)
        if (matcher.find()) {
            return matcher.group(1)?.toDoubleOrNull() ?: 0.0
        }
        return 0.0
    }

    private fun extractEnglishExpenseDesc(lowerText: String): String {
        for (prep in listOf("for", "on", "in")) {
            val idx = lowerText.indexOf(" $prep ")
            if (idx != -1) {
                val after = lowerText.substring(idx + prep.length + 2).trim()
                val words = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (words.isNotEmpty()) {
                    return words.take(6).joinToString(" ")
                }
            }
        }
        for (category in listOf("rent", "gas", "groceries", "dinner", "lunch", "coffee", "food", "electricity", "water", "bill", "fuel", "taxi", "hotel", "supplies")) {
            if (lowerText.contains(category)) return category
        }
        return "General Expense"
    }

    private fun extractEnglishPartyName(text: String, prefixes: List<String>): String {
        val lower = text.lowercase()
        for (prefix in prefixes) {
            val idx = lower.indexOf(prefix)
            if (idx != -1) {
                val after = text.substring(idx + prefix.length).trim()
                val words = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                val cleanWords = mutableListOf<String>()
                for (w in words) {
                    if (w.matches(Regex(".*\\d.*")) || w.lowercase().trimEnd(':', ',', '.') in listOf(
                            "dollars", "usd", "sar", "yer", "cash", "credit", "box", "bank",
                            "yesterday", "today", "date", "ref", "reference", "at", "price", "from", "warehouse",
                            "on", "in", "with", "paid", "discount"
                        )
                    ) {
                        break
                    }
                    cleanWords.add(w.trimEnd(':', ',', '.'))
                    if (cleanWords.size >= 5) break
                }
                if (cleanWords.isNotEmpty()) {
                    return cleanWords.joinToString(" ")
                }
            }
        }
        return ""
    }

    private fun extractPartyName(text: String, prepositions: List<String>): String {
        val stopSet = setOf(
            "في", "على", "ريال", "بقيمة", "مبلغ", "بمبلغ", "دين", "الصندوق", "صندوق",
            "مخزن", "المخزن", "للمخزن", "بمخزن", "لمخزن",
            "مستودع", "المستودع", "للمستودع", "بمستودع", "لمستودع",
            "نقداً", "نقدا", "نقد", "كاش", "آجل", "اجل", "بالآجل", "بالاجل", "بالأجل",
            "بسعر", "سعر", "بخصم", "خصم", "دفع", "المدفوع", "من", "إلى", "الى",
            "للعميل", "للزبون", "للمورد", "دفعة", "سداد", "مقابل", "عن", "بتاريخ", "تاريخ", "يوم",
            "مرجع", "المرجع",
            "العنوان", "عنوان", "الايميل", "ايميل", "إيميل", "البريد", "ضريبي", "سجل", "ايبان",
            "الشركة", "السائق", "المركبة", "الضمان", "شروط", "ملاحظة", "ملاحظات", "تفاصيل",
            "note", "notes", "remarks", "address", "email", "driver", "warranty", "//", "--"
        )
        for (prep in prepositions) {
            val idx = text.indexOf(prep)
            if (idx != -1) {
                val after = text.substring(idx + prep.length).trim()
                val words = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                val cleanWords = mutableListOf<String>()
                for (w in words) {
                    if (w in stopSet || w.matches(Regex("^[0-9٠-٩]+(?:\\.[0-9٠-٩]+)?$")) && cleanWords.isEmpty()) {
                        break
                    }
                    // Allow short identifier number AFTER at least one word (e.g. "العميل 1") if followed by stopword or end, else stop before amount
                    if (w.matches(Regex(".*[0-9٠-٩].*"))) {
                        val rest = words.drop(cleanWords.size + 1)
                        val isPartOfName = cleanWords.isNotEmpty() && w.length <= 4 && rest.firstOrNull() in stopSet
                        if (!isPartOfName) break
                    }
                    cleanWords.add(w)
                    if (cleanWords.size >= 8) break
                }
                if (cleanWords.isNotEmpty()) {
                    return cleanWords.joinToString(" ")
                }
            }
        }
        return ""
    }

    private fun extractNote(text: String, stopWords: List<String>): String {
        return text
            .replace(Regex("""\b(?:ريال يمني|ريال سعودي|ريال|ر\.ي|ر\.س|YER|SAR)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractSpecificExpenseKeyword(lowerText: String, customCategories: List<String>): String {
        val specificKeywords = listOf(
            "إيجار" to "إيجار", "ايجار" to "إيجار",
            "كهرباء" to "فواتير", "مياه" to "فواتير", "نت" to "فواتير", "انترنت" to "فواتير",
            "بنزين" to "وقود", "وقود" to "وقود", "ديزل" to "وقود", "نقل" to "نقل", "مواصلات" to "نقل",
            "راتب" to "رواتب", "رواتب" to "رواتب", "أجور" to "رواتب",
            "صيانة" to "صيانة",
            "ضيافة" to "ضيافة", "بوفيه" to "ضيافة",
            "تسويق" to "تسويق", "إعلان" to "تسويق"
        )
        for ((kw, catHint) in specificKeywords) {
            if (lowerText.contains(kw)) {
                return customCategories.firstOrNull { it.contains(catHint, ignoreCase = true) || it.contains(kw, ignoreCase = true) } ?: kw
            }
        }
        return ""
    }

    private fun extractPartyNameFromReportQuery(text: String): String {
        val prefixes = listOf(
            "كشف حساب العميل", "كشف حساب المورد", "كشف حساب لـ", "كشف حساب ل", "كشف حساب",
            "كشف العميل", "كشف المورد", "كشف لـ", "كشف ل",
            "تقرير العميل", "تقرير المورد", "حركات العميل", "حركات المورد",
            "statement for", "statement of", "report for"
        )
        val stopTokens = setOf(
            "مع", "تصدير", "pdf", "excel", "إكسل", "بي", "دي", "اف", "طباعة",
            "اليوم", "هذا", "الشهر", "الماضي", "كامل", "مفصل", "تفصيلي", "شامل",
            "بتاريخ", "تاريخ", "من", "إلى", "الى", "خلال", "آخر", "اخر"
        )
        for (prefix in prefixes) {
            val idx = text.indexOf(prefix, ignoreCase = true)
            if (idx != -1) {
                val after = text.substring(idx + prefix.length).trim()
                val words = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                val cleanWords = mutableListOf<String>()
                for (w in words) {
                    if (stopTokens.any { w.equals(it, ignoreCase = true) }) {
                        break
                    }
                    cleanWords.add(w)
                    if (cleanWords.size >= 8) break
                }
                if (cleanWords.isNotEmpty()) {
                    return cleanWords.joinToString(" ")
                }
            }
        }
        return ""
    }

    private fun extractPhoneNumber(text: String): String {
        val match = Regex("(?:\\+?\\d{1,4}[-\\s]?)?\\d{7,14}").find(text)
        return match?.value?.replace(Regex("[\\s-]"), "") ?: ""
    }

    private fun extractEntityNameAfterKeywords(
        text: String,
        keywords: List<String>,
        stopWords: List<String> = emptyList(),
        allowEmbeddedDigitsBeforeStopWords: Boolean = false
    ): String {
        val baseStops = listOf(
            "برصيد", "برقم", "ورقم", "ورقمه", "برقمه", "هاتف", "هاتفه", "جوال", "بمبلغ", "مبلغ", "رصيد",
            "في", "إلى", "الى", "بتاريخ", "تاريخ", "to", "phone",
            "العنوان", "عنوان", "الموقع", "موقع", "المدير", "مدير", "مديره", "المسؤول", "مسؤول",
            "الايميل", "ايميل", "إيميل", "البريد", "الرقم", "ضريبي",
            "سجل", "ايبان", "آيبان", "الشركة", "السائق", "المركبة", "شروط", "الضمان", "ضمان",
            "كود", "باركود", "حد", "وحدة", "الوحدة", "شراء", "بيع", "بسعر", "سعر", "بتكلفة", "تكلفة", "بكمية", "كمية",
            "بميزانية", "ميزانية", "سقف", "تصنيف", "التصنيف", "فئة", "ملاحظة", "ملاحظة:", "ملاحظات", "ملاحظات:",
            "تفاصيل", "note", "note:", "notes", "notes:", "remarks", "address", "location", "email",
            "tax", "vat", "iban", "sku", "barcode", "budget", "manager", "category", "unit", "//", "--"
        )
        val allStops = (stopWords + baseStops).distinct()
        for (kw in keywords) {
            val idx = text.indexOf(kw, ignoreCase = true)
            if (idx != -1) {
                val after = text.substring(idx + kw.length).trim().trimStart(':', '：', '=', '-', '—').trim()
                val words = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                val cleanWords = mutableListOf<String>()
                for ((wIdx, w) in words.withIndex()) {
                    val normW = w.trimEnd(':', '：', '،', ',', ';', '؛')
                    val isExplicitStop = allStops.any { w.equals(it, ignoreCase = true) || normW.equals(it, ignoreCase = true) }
                    if (isExplicitStop) break

                    val hasDigits = w.matches(Regex(".*[0-9٠-٩].*"))
                    if (hasDigits) {
                        val hasLaterStopWord = allowEmbeddedDigitsBeforeStopWords &&
                            words.drop(wIdx + 1).any { nextW ->
                                val nextClean = nextW.trimEnd(':', '،', ',', ';', '؛')
                                allStops.any { nextW.equals(it, ignoreCase = true) || nextClean.equals(it, ignoreCase = true) }
                            }
                        val looksLikePhoneOrDecimal = w.length >= 7 || w.contains(".")
                        if (!hasLaterStopWord || looksLikePhoneOrDecimal) {
                            break
                        }
                    }
                    cleanWords.add(normW.ifBlank { w })
                    if (cleanWords.size >= 8) break
                }
                if (cleanWords.isNotEmpty()) {
                    return cleanWords.joinToString(" ")
                }
            }
        }
        return ""
    }

    private fun extractBetween(text: String, startKeywords: List<String>, endKeywords: List<String>): String {
        for (start in startKeywords) {
            val startIdx = text.indexOf(start, ignoreCase = true)
            if (startIdx != -1) {
                val sub = text.substring(startIdx + start.length).trim()
                for (end in endKeywords) {
                    val endIdx = sub.indexOf(end, ignoreCase = true)
                    if (endIdx != -1) {
                        val result = sub.substring(0, endIdx).trim()
                        val words = result.split(Regex("\\s+")).filter { !it.matches(Regex(".*[0-9٠-٩].*")) }
                        if (words.isNotEmpty()) return words.joinToString(" ")
                    }
                }
            }
        }
        return ""
    }

    private fun extractAfter(text: String, keywords: List<String>): String {
        for (kw in keywords) {
            val idx = text.indexOf(kw, ignoreCase = true)
            if (idx != -1) {
                val after = text.substring(idx + kw.length).trim()
                val words = after.split(Regex("\\s+")).filter { !it.matches(Regex(".*[0-9٠-٩].*")) && it !in listOf("مبلغ", "ريال", "دينار", "دولار", "بمبلغ", "بتاريخ", "تاريخ") }
                if (words.isNotEmpty()) return words.take(6).joinToString(" ")
            }
        }
        return ""
    }

    internal fun extractVoucherNumber(text: String): Long? {
        val norm = normalizeArabicDigits(text)
        val explicitRegex = Regex("""(?:سند\s*رقم|رقم\s*السند|إيصال\s*رقم|ايصال\s*رقم|قيد\s*رقم|(?:voucher|receipt)\s*(?:#|no\.?|num(?:ber)?)|سند\s*#|إيصال\s*#|ايصال\s*#)\s*#?(\d+)""", RegexOption.IGNORE_CASE)
        explicitRegex.find(norm)?.let { return it.groupValues[1].toLongOrNull() }
        val hashRegex = Regex("""(?:سند|إيصال|ايصال|عملية|قيد|voucher)\s+#(\d+)""", RegexOption.IGNORE_CASE)
        hashRegex.find(norm)?.let { return it.groupValues[1].toLongOrNull() }
        if (norm.trim().startsWith("#")) {
            Regex("""^#(\d+)$""").find(norm.trim())?.let { return it.groupValues[1].toLongOrNull() }
        }
        return null
    }

    internal fun detectRequestedVoucherTypes(lowerText: String): List<TransactionType> {
        val types = linkedSetOf<TransactionType>()
        val isAllExplicit = matchesAny(
            lowerText,
            listOf(
                "كل السندات", "جميع السندات", "كافة السندات", "تقرير السندات الشامل",
                "سجل السندات الكامل", "تقرير السندات (قبض وصرف)", "(قبض وصرف)",
                "all vouchers", "vouchers register"
            )
        )
        if (isAllExplicit) return emptyList()

        if (matchesAny(lowerText, listOf("قبض", "مقبوضات", "تحصيل", "إيراد", "ايراد", "إيرادات", "ايرادات", "receipt", "receipts"))) {
            types.add(TransactionType.CUSTOMER_RECEIPT)
            types.add(TransactionType.INCOME)
        }
        if (matchesAny(lowerText, listOf("صرف", "مدفوعات", "سداد", "مصروفات", "مصاريف", "payment", "payments", "expense", "expenses"))) {
            types.add(TransactionType.SUPPLIER_PAYMENT)
            types.add(TransactionType.EXPENSE)
        }
        if (matchesAny(lowerText, listOf("سندات القيد", "سند قيد", "القيود الآجلة", "الآجل", "آجل", "قيد آجل", "ديون آجلة", "رصيد افتتاحي", "الرصيد الافتتاحي", "افتتاحي", "opening balance", "credit debit", "receivable", "payable"))) {
            types.add(TransactionType.CUSTOMER_NEW_DEBIT)
            types.add(TransactionType.SUPPLIER_NEW_CREDIT)
        }
        if (matchesAny(lowerText, listOf("تحويل", "تحويلات", "transfer", "transfers"))) {
            types.add(TransactionType.TRANSFER)
        }
        if (matchesAny(lowerText, listOf("تسوية", "تسويات", "settlement", "settlements"))) {
            types.add(TransactionType.SETTLEMENT)
        }
        return types.toList()
    }

    private fun stripReferencePhrases(rawText: String): String {
        val norm = normalizeArabicDigits(rawText)
        return norm
            .replace(
                Regex("""(?:رقم\s*المرجع|مرجع\s*رقمي|مرجع\s*ورقي|المرجع\s*الورقي|مرجع|مستند\s*رقم|دفتر\s*رقم|برقم\s*مرجع)\s*[:#\-]?\s*[A-Za-z0-9/_-]{1,32}""", RegexOption.IGNORE_CASE),
                " "
            )
            .replace(
                Regex("""(?:paper\s*ref(?:erence)?|ref(?:erence)?\s*(?:no|num|number|#)?)\s*[:#\-]?\s*[A-Za-z0-9/_-]{1,32}""", RegexOption.IGNORE_CASE),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractSearchKeywordFromQuery(text: String): String? {
        val norm = normalizeArabicDigits(text).trim()
        val afterPrepRegex = Regex("""(?:ابحث عن|ابحث في|استعلام عن|استفسار عن|تفاصيل عن|تقرير عن|كشف عن|عمليات|معاملات|حركات|بخصوص|متعلقة بـ?)\s+(.+)$""", RegexOption.IGNORE_CASE)
        val candidate = afterPrepRegex.find(norm)?.groupValues?.getOrNull(1)?.trim() ?: return null
        val stopSet = setOf(
            "اليوم", "أمس", "امس", "هذا", "الشهر", "الأسبوع", "الاسبوع", "الماضي", "الأخير", "الاخير",
            "السندات", "سندات", "العمليات", "عمليات", "الحركات", "حركات", "التقارير", "تقرير",
            "الكل", "كاملة", "كامل", "مفصل", "تفصيلي", "شامل", "من", "إلى", "الى", "في", "على", "عن"
        )
        val tokens = candidate
            .replace(Regex("[؟?!.]"), " ")
            .split(Regex("\\s+"))
            .filter { w ->
                w.length >= 2 &&
                    !w.matches(Regex("^\\d+(?:\\.\\d+)?$")) &&
                    stopSet.none { it.equals(w, ignoreCase = true) }
            }
            .take(3)
        return tokens.joinToString(" ").trim().takeIf { it.length >= 2 }
    }

    private fun matchesWordTrigger(lowerText: String, triggers: List<String>): Boolean {
        return triggers.any { trigger ->
            val trimmed = trigger.trim()
            if (trimmed.isEmpty()) return@any false
            val requireWordEnd = trigger.endsWith(" ")
            val pattern = if (requireWordEnd) {
                "(?:^|[\\s،,.؟?!:/-])${Regex.escape(trimmed)}(?=\\s|$|[؟?!،,.])"
            } else {
                "(?:^|[\\s،,.؟?!:/-])${Regex.escape(trimmed)}"
            }
            Regex(pattern).containsMatchIn(lowerText)
        }
    }
}
