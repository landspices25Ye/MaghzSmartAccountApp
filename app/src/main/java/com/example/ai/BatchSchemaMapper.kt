package com.example.ai

import com.example.data.model.PartyType
import com.example.data.model.TransactionType
import com.example.domain.BatchCommandWarning
import com.example.domain.ConflictSeverity

data class DeepExtractedAttributes(
    val sku: String? = null,
    val minAlertQuantity: Double? = null,
    val warehouseLocation: String? = null,
    val warehouseManager: String? = null,
    val warehouseContact: String? = null,
    val monthlyBudget: Double? = null,
    val productCategory: String? = null,
    val explicitNotes: String? = null,
    val unmappedAttributes: List<String> = emptyList()
) {
    fun buildCombinedExtraNotes(existingExtra: String? = null): String? {
        return BatchSchemaMapper.mergeNotes(
            existingExtra,
            unmappedAttributes.takeIf { it.isNotEmpty() }?.joinToString(" | "),
            explicitNotes
        )
    }
}

data class SchemaRequirementFinding(
    val code: String,
    val fieldKey: String,
    val labelAr: String,
    val messageAr: String,
    val suggestionAr: String,
    val severity: ConflictSeverity = ConflictSeverity.CRITICAL
)

data class SchemaAnalysisResult(
    val enrichedIntent: ParsedAccountingIntent,
    val missingFindings: List<SchemaRequirementFinding>,
    val defaultedFields: List<String>
)

/**
 * Deep Room DB schema mapper & strict requirement validator for batch and smart assistant commands.
 * 1. Extracts all DB-supported fields (SKU, minAlertQuantity, location, manager, monthlyBudget, etc.).
 * 2. Preserves explicit notes AND any unmapped attributes/clauses cleanly inside `extraNotes` so nothing is silently lost.
 * 3. Rejects fake synthetic placeholder names and ensures required DB fields are present unless a genuine schema default applies.
 */
object BatchSchemaMapper {

    private val PLACEHOLDER_NORMALIZED_NAMES = setOf(
        "عميل جديد", "مورد جديد", "طرف جديد",
        "صنف جديد", "منتج جديد", "مخزن جديد", "مستودع جديد",
        "صندوق جديد", "بند مصروف جديد", "تصنيف جديد", "عملة جديدة",
        "عميل عام", "مورد عام", "عميل", "مورد", "طرف", "صنف", "منتج", "مخزن", "مستودع", "صندوق",
        "جديد", "جديدة", "عام", "غير محدد", "بدون اسم",
        "customer", "supplier", "party", "product", "item", "warehouse", "cash box", "box", "new",
        "new customer", "new supplier", "new product", "new warehouse", "new cash box", "null", "n/a"
    ).map { AccountingTaxonomy.normalizeForMatching(it) }.toSet()

    private val STOP_CLAUSE_LOOKAHEAD =
        """(?=(?:\s*(?:\||؛|;|،|,|\n|$)|\s+(?:ملاحظة|ملاحظات|ملاحظته|البيان|تفاصيل|العنوان|عنوان|عنوانه|الموقع|موقع|الايميل|ايميل|إيميل|البريد|الرقم\s+الضريبي|رقم\s+ضريبي|السجل\s+التجاري|سجل\s+تجاري|ايبان|آيبان|حساب\s+بنكي|رقم\s+الحساب|السائق|سائق|المركبة|اللوحة|بوليصة|شروط\s+الدفع|مهلة\s+السداد|الضمان|ضمان|الصلاحية|الشركة|النشاط|التصنيف|تصنيف|فئة|وحدة|الوحدة|كود\s+الصنف|كود|باركود|حد\s+التنبيه|الحد\s+الأدنى|المدير|مدير\s+المخزن|مدير\s+المستودع|مدير|مديره|المسؤول|مسؤول|بميزانية|ميزانية|سقف|هاتف|هاتفه|جوال|رقمه|رقم\s+الهاتف|برقم|ورقم|ورقمه|برصيد|بمبلغ|بسعر|سعر|بتكلفة|تكلفة|بكمية|كمية|بخصم|بتاريخ|تاريخ|في\s+تاريخ|note|notes|remarks|memo|address|location|email|tax\s*id|vat|iban|driver|vehicle|plate|payment\s*terms|warranty|sku|barcode|code|budget|manager|supervisor|unit|price|cost|qty|quantity|phone|balance|date)(?=[\s:：=]|$)))"""

    fun isPlaceholderOrBlank(value: String?): Boolean {
        val clean = value?.trim()?.takeIf { it.isNotBlank() } ?: return true
        val norm = AccountingTaxonomy.normalizeForMatching(clean)
        return norm.isBlank() || norm in PLACEHOLDER_NORMALIZED_NAMES
    }

    fun cleanNonPlaceholder(value: String?): String? {
        val clean = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (isPlaceholderOrBlank(clean)) null else clean
    }

    fun mergeNotes(vararg parts: String?): String? {
        val unique = mutableListOf<String>()
        val seenNorm = mutableSetOf<String>()
        for (raw in parts) {
            val clean = raw?.trim()?.trim('|', '-', '،', ';', '؛')?.trim() ?: continue
            if (clean.isBlank()) continue
            val subParts = clean.split(Regex("""\s*\|\s*""")).map { it.trim() }.filter { it.isNotBlank() }
            for (sub in subParts) {
                val normSub = AccountingTaxonomy.normalizeForMatching(sub)
                if (normSub.isBlank()) continue
                val alreadyContained = seenNorm.any { existing ->
                    existing == normSub || (existing.length >= 6 && normSub.length >= 6 && (existing.contains(normSub) || normSub.contains(existing)))
                }
                if (!alreadyContained) {
                    unique.add(sub)
                    seenNorm.add(normSub)
                }
            }
        }
        return unique.joinToString(" | ").takeIf { it.isNotBlank() }
    }

    fun extractDeepAttributes(
        rawText: String,
        action: String,
        entityOperation: String? = null,
        existingExtraNotes: String? = null
    ): DeepExtractedAttributes {
        val norm = LocalAccountingNLP.normalizeArabicDigits(rawText).trim()
        val op = entityOperation?.uppercase().orEmpty()
        val isWarehouseOp = op in setOf("ADD_WAREHOUSE", "UPDATE_WAREHOUSE")
        val isProductOp = op in setOf("ADD_PRODUCT", "UPDATE_PRODUCT")
        val isExpenseCatOp = op in setOf("ADD_EXPENSE_CATEGORY", "UPDATE_EXPENSE_CATEGORY")
        val isCashBoxOp = op in setOf("ADD_CASH_BOX", "UPDATE_CASH_BOX", "ADD_BANK")

        // 1. Direct DB-mapped attribute extraction
        val sku = if (isProductOp || action in setOf("SALE_INVOICE", "PURCHASE_INVOICE")) {
            extractRegexGroup(
                norm,
                listOf(
                    """(?:كود\s+الصنف|كود\s+المنتج|الباركود|باركود|رمز\s+الصنف|كود|sku|barcode|item\s*code)\s*[:：=]?\s*([A-Za-z0-9][A-Za-z0-9\-_/.]{1,31})""",
                )
            )
        } else null

        val minAlertQty = if (isProductOp) {
            extractNumericAttribute(
                norm,
                listOf("حد التنبيه", "حد تنبيه", "الحد الأدنى", "الحد الادنى", "حد الطلب", "min alert", "min stock", "reorder level")
            )
        } else null

        val warehouseLocation = if (isWarehouseOp) {
            extractRegexGroup(
                norm,
                listOf(
                    """(?:الموقع|موقع|العنوان|عنوان|في\s+منطقة|في\s+حي|location|address)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD"""
                )
            )
        } else null

        val warehouseManager = if (isWarehouseOp) {
            extractRegexGroup(
                norm,
                listOf(
                    """(?:المدير|مدير\s+المخزن|مدير\s+المستودع|مديره|المسؤول|مسؤول|الأمين|أمين\s+المخزن|manager|supervisor|keeper)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD"""
                )
            )
        } else null

        val monthlyBudget = if (isExpenseCatOp) {
            extractNumericAttribute(
                norm,
                listOf("الميزانية الشهرية", "ميزانية شهرية", "بميزانية", "ميزانية", "سقف شهري", "سقف", "monthly budget", "budget")
            )
        } else null

        val productCategory = if (isProductOp) {
            extractRegexGroup(
                norm,
                listOf(
                    """(?:تصنيف|التصنيف|فئة|الفئة|category)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD"""
                )
            )
        } else null

        // 2. Explicit user notes (Arabic/English labels + trailing "-- ..." + parenthetical remarks)
        val explicitNoteCandidates = mutableListOf<String>()
        Regex(
            """(?:ملاحظات|ملاحظة|ملاحظته|تفاصيل\s+إضافية|تفاصيل|note|notes|remarks|memo|comment)\s*[:：=\-]?\s*([^\n|؛;]+?)$STOP_CLAUSE_LOOKAHEAD""",
            RegexOption.IGNORE_CASE
        ).findAll(norm).forEach { m ->
            val v = m.groupValues[1].trim().trim(':', '-', '،', '.', ' ')
            if (v.isNotBlank()) explicitNoteCandidates.add(v)
        }

        // Support trailing explicit note delimiter: " // note" or " -- note"
        Regex("""(?:^|\s)(?://|--)\s*(.+)$""").find(norm)?.let { m ->
            val v = m.groupValues[1].trim()
            if (v.isNotBlank()) explicitNoteCandidates.add(v)
        }

        // Parenthetical descriptive notes: ignore pure currency symbols / pure dates / pure numbers
        Regex("""\(([^()]{3,120})\)""").findAll(norm).forEach { m ->
            val inner = m.groupValues[1].trim()
            val isPureNumOrCurrency = inner.matches(Regex("""^[\d\s.,+\-*/YERUSDSARAEDريالدولارر.يس]+$""", RegexOption.IGNORE_CASE))
            val isPureDate = ArabicDateParser.extractDateInfo(inner).let { it.timestampMillis != null && it.strippedText.isBlank() }
            if (!isPureNumOrCurrency && !isPureDate && !inner.equals("نقداً", true) && !inner.equals("آجل", true)) {
                explicitNoteCandidates.add(inner)
            }
        }

        // 3. Unmapped labeled attributes (do NOT correspond to native DB entity columns -> preserve in notes!)
        val unmapped = mutableListOf<String>()

        fun captureUnmapped(labelAr: String, patterns: List<String>) {
            val found = extractRegexGroup(norm, patterns)
            if (!found.isNullOrBlank()) {
                unmapped.add("$labelAr: $found")
            }
        }

        // Address / City -> Unmapped unless it's Warehouse (where it maps to Warehouse.location)
        if (!isWarehouseOp) {
            captureUnmapped(
                "العنوان",
                listOf("""(?:العنوان|عنوانه|عنوان|المنطقة|الحي|المدينة|شارع|address|city|street)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
            )
        }

        // Email address (Party / CashBox / Invoice / general)
        val emailMatch = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""").find(norm)
        if (emailMatch != null) {
            unmapped.add("البريد: ${emailMatch.value}")
        } else {
            captureUnmapped(
                "البريد",
                listOf("""(?:الايميل|ايميل|إيميل|البريد\s+الإلكتروني|البريد\s+الالكتروني|البريد|email|e-mail)\s*[:：=]?\s*([^\s،,;؛|]+?)$STOP_CLAUSE_LOOKAHEAD""")
            )
        }

        // Tax ID / Commercial Registration
        captureUnmapped(
            "الرقم الضريبي",
            listOf("""(?:الرقم\s+الضريبي|رقم\s+ضريبي|بطاقة\s+ضريبية|tax\s*id|vat(?:\s*no)?)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )
        captureUnmapped(
            "السجل التجاري",
            listOf("""(?:السجل\s+التجاري|سجل\s+تجاري|cr\s*(?:no)?)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )

        // Bank / IBAN (when not CashBox itself, or even extra IBAN details on CashBox/Party/Invoice)
        captureUnmapped(
            "IBAN/حساب",
            listOf("""(?:ايبان|آيبان|رقم\s+الحساب|حساب\s+بنكي|iban|account\s*(?:no|number)?)\s*[:：=]?\s*([A-Za-z0-9\-\s]{4,36}?)$STOP_CLAUSE_LOOKAHEAD""")
        )

        // Company / Sector
        captureUnmapped(
            "الشركة/النشاط",
            listOf("""(?:اسم\s+الشركة|النشاط|القطاع|company|sector)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )

        // Delivery / Driver / Vehicle / Plate / Tracking
        captureUnmapped(
            "السائق",
            listOf("""(?:السائق|سائق|مندوب\s+التوصيل|driver)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )
        captureUnmapped(
            "المركبة/اللوحة",
            listOf("""(?:المركبة|مركبة|السيارة|رقم\s+اللوحة|اللوحة|بوليصة|رقم\s+الشحنة|vehicle|plate|tracking)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )

        // Payment Terms / Warranty / Expiry
        captureUnmapped(
            "شروط الدفع",
            listOf("""(?:شروط\s+الدفع|مهلة\s+السداد|يستحق\s+خلال|payment\s*terms|due\s*in)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )
        captureUnmapped(
            "الضمان/الصلاحية",
            listOf("""(?:الضمان|ضمان|الصلاحية|تاريخ\s+الانتهاء|warranty|expiry)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
        )

        // Manager when NOT Warehouse
        if (!isWarehouseOp) {
            captureUnmapped(
                "المسؤول",
                listOf("""(?:المدير|مديره|المسؤول|الموظف\s+المسؤول|manager|contact\s*person)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
            )
        }

        // Warehouse Contact Phone (Warehouse has no phone column -> preserve in note)
        if (isWarehouseOp) {
            val whPhone = Regex("""(?:هاتف|هاتفه|رقم\s+الهاتف|جوال|تواصل|phone)\s*[:：=]?\s*(\+?\d[\d\s\-]{6,14})""", RegexOption.IGNORE_CASE).find(norm)
            if (whPhone != null) {
                unmapped.add("هاتف: ${whPhone.groupValues[1].trim()}")
            }
        }

        // Category when NOT Product and NOT Expense transaction
        if (!isProductOp && !isExpenseCatOp && action !in setOf("TRANSACTION", "REPORT")) {
            captureUnmapped(
                "التصنيف",
                listOf("""(?:تصنيف|التصنيف|فئة|الفئة|category)\s*[:：=]?\s*(.+?)$STOP_CLAUSE_LOOKAHEAD""")
            )
        }

        // Tabular extra fields already passed in
        if (!existingExtraNotes.isNullOrBlank()) {
            explicitNoteCandidates.add(existingExtraNotes.trim())
        }

        val combinedNotes = mergeNotes(*explicitNoteCandidates.toTypedArray())

        return DeepExtractedAttributes(
            sku = sku,
            minAlertQuantity = minAlertQty,
            warehouseLocation = warehouseLocation,
            warehouseManager = warehouseManager,
            warehouseContact = if (isWarehouseOp) unmapped.firstOrNull { it.startsWith("هاتف:") } else null,
            monthlyBudget = monthlyBudget,
            productCategory = productCategory,
            explicitNotes = combinedNotes,
            unmappedAttributes = unmapped.distinctBy { AccountingTaxonomy.normalizeForMatching(it) }
        )
    }

    /**
     * Enriches `intent` with deep attributes, unmapped notes preservation, schema defaults tracking,
     * and validates all required Room database fields before execution.
     */
    fun enrichAndInspect(
        intent: ParsedAccountingIntent,
        rawText: String,
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultWarehouseName: String = "المخزن الرئيسي",
        defaultCurrencySymbol: String = "ر.ي",
        nowMillis: Long = System.currentTimeMillis(),
        isPreAi: Boolean = false,
        explicitExtraNotes: String? = null
    ): SchemaAnalysisResult {
        val attrs = extractDeepAttributes(
            rawText = rawText,
            action = intent.action,
            entityOperation = intent.entityOperation,
            existingExtraNotes = mergeNotes(intent.extraNotes, explicitExtraNotes)
        )

        val cleanedParty = cleanNonPlaceholder(intent.partyName)
        val cleanedNewName = cleanNonPlaceholder(intent.newName)
        val cleanedWarehouse = cleanNonPlaceholder(intent.warehouseName)
        val cleanedTargetWh = cleanNonPlaceholder(intent.targetWarehouseName)
        val cleanedCashBox = cleanNonPlaceholder(intent.cashBoxName)
        val cleanedTargetBox = cleanNonPlaceholder(intent.targetCashBoxName)
        val cleanedCategory = cleanNonPlaceholder(intent.category) ?: ""
        val cleanedItems = intent.productItems.filter { !isPlaceholderOrBlank(it.productName) }

        val mergedExtraNotes = mergeNotes(
            attrs.buildCombinedExtraNotes(),
            intent.extraNotes,
            explicitExtraNotes
        )

        val resolvedCategory = attrs.productCategory ?: cleanedCategory
        val resolvedWarehouseLocation = attrs.warehouseLocation
            ?: intent.warehouseLocation?.trim()?.trimStart(':', '：', '=', '-', ' ')?.takeIf { it.isNotBlank() }
        val resolvedWarehouseManager = attrs.warehouseManager
            ?: intent.warehouseManager?.trim()?.trimStart(':', '：', '=', '-', ' ')?.takeIf { it.isNotBlank() }
        val resolvedSku = attrs.sku ?: intent.productSku?.takeIf { it.isNotBlank() }
        val resolvedMinAlert = attrs.minAlertQuantity ?: intent.minAlertQuantity
        val resolvedBudget = attrs.monthlyBudget ?: intent.monthlyBudget

        val enriched = intent.copy(
            partyName = cleanedParty,
            newName = cleanedNewName,
            warehouseName = cleanedWarehouse,
            targetWarehouseName = cleanedTargetWh,
            cashBoxName = cleanedCashBox,
            targetCashBoxName = cleanedTargetBox,
            category = resolvedCategory,
            productItems = cleanedItems,
            productSku = resolvedSku,
            minAlertQuantity = resolvedMinAlert,
            warehouseLocation = resolvedWarehouseLocation,
            warehouseManager = resolvedWarehouseManager,
            monthlyBudget = resolvedBudget,
            extraNotes = mergedExtraNotes,
            currency = intent.currency.ifBlank { defaultCurrencySymbol }
        )

        val missing = mutableListOf<SchemaRequirementFinding>()
        val defaults = mutableListOf<String>()
        val op = enriched.entityOperation?.uppercase().orEmpty()

        when (enriched.action) {
            "MANAGE_ENTITY" -> {
                when (op) {
                    "ADD_PARTY", "ADD_CUSTOMER", "ADD_SUPPLIER", "NEW_PARTY", "CREATE_PARTY" -> {
                        if (enriched.partyName.isNullOrBlank()) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "partyName",
                                    labelAr = "اسم العميل/المورد",
                                    messageAr = "اسم العميل أو المورد مطلوب (لا يُسمح بإنشاء طرف بدون اسم حقيقي)",
                                    suggestionAr = "أضف الاسم بوضوح، مثل: أضف العميل أحمد علي"
                                )
                            )
                        }
                        if (enriched.partyType == null && op == "ADD_PARTY") {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_REQUIRED_FIELD",
                                    fieldKey = "partyType",
                                    labelAr = "نوع الطرف (عميل/مورد)",
                                    messageAr = "نوع الطرف مطلوب (عميل أم مورد؟)",
                                    suggestionAr = "حدّد بوضوح 'عميل' أو 'مورد' قبل الاسم."
                                )
                            )
                        }
                        if (enriched.initialBalance == 0.0) {
                            defaults.add("الرصيد الافتتاحي ← 0 (افتراضي)")
                        }
                        if (enriched.transactionDateLabel == null) {
                            defaults.add("تاريخ التسجيل ← وقت الجهاز")
                        }
                    }

                    "UPDATE_PARTY", "DELETE_PARTY" -> {
                        if (enriched.partyName.isNullOrBlank()) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "partyName",
                                    labelAr = "اسم العميل/المورد",
                                    messageAr = "اسم الطرف المراد تعديله أو حذفه مفقود",
                                    suggestionAr = "اذكر اسم العميل أو المورد كما هو مسجل في النظام."
                                )
                            )
                        }
                    }

                    "ADD_PRODUCT", "NEW_PRODUCT", "CREATE_PRODUCT" -> {
                        val pName = enriched.newName ?: enriched.productItems.firstOrNull()?.productName
                        if (isPlaceholderOrBlank(pName)) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "productName",
                                    labelAr = "اسم الصنف",
                                    messageAr = "اسم الصنف/المنتج مطلوب ولا توجد قيمة افتراضية بديلة له",
                                    suggestionAr = "أضف اسم الصنف، مثل: أضف صنف قهوة بسعر 80"
                                )
                            )
                        }
                        if (enriched.productUnit.isNullOrBlank()) defaults.add("الوحدة ← حبة (افتراضي)")
                        if (enriched.category.isBlank()) defaults.add("التصنيف ← عام (افتراضي)")
                        if (enriched.warehouseName.isNullOrBlank()) defaults.add("المخزن ← $defaultWarehouseName (افتراضي)")
                        if (enriched.minAlertQuantity == null) defaults.add("حد التنبيه ← 5 (افتراضي)")
                        if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
                    }

                    "UPDATE_PRODUCT", "DELETE_PRODUCT" -> {
                        val pName = enriched.productItems.firstOrNull()?.productName ?: enriched.newName ?: enriched.partyName
                        if (isPlaceholderOrBlank(pName)) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "productName",
                                    labelAr = "اسم الصنف",
                                    messageAr = "اسم الصنف المراد تعديله أو حذفه مفقود",
                                    suggestionAr = "حدّد اسم الصنف بوضوح."
                                )
                            )
                        }
                    }

                    "ADD_WAREHOUSE", "NEW_WAREHOUSE", "CREATE_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE" -> {
                        val wName = enriched.warehouseName ?: enriched.newName
                        if (isPlaceholderOrBlank(wName)) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "warehouseName",
                                    labelAr = "اسم المخزن",
                                    messageAr = "اسم المخزن مطلوب ولا يمكن تجاوزه بقيمة افتراضية",
                                    suggestionAr = "أضف اسم المخزن، مثل: أضف مخزن جدة"
                                )
                            )
                        }
                    }

                    "ADD_CASH_BOX", "ADD_BANK", "NEW_CASH_BOX", "UPDATE_CASH_BOX", "DELETE_CASH_BOX" -> {
                        if (enriched.cashBoxName.isNullOrBlank()) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "cashBoxName",
                                    labelAr = "اسم الصندوق/البنك",
                                    messageAr = "اسم الصندوق أو الحساب البنكي مطلوب ولا توجد قيمة بديلة له",
                                    suggestionAr = "أضف اسم الصندوق، مثل: أضف صندوق العهدة برصيد 1000"
                                )
                            )
                        }
                        if (op in setOf("ADD_CASH_BOX", "ADD_BANK", "NEW_CASH_BOX") && enriched.transactionDateLabel == null) {
                            defaults.add("تاريخ الإنشاء ← وقت الجهاز")
                        }
                    }

                    "ADD_EXPENSE_CATEGORY", "UPDATE_EXPENSE_CATEGORY", "DELETE_EXPENSE_CATEGORY" -> {
                        if (enriched.category.isBlank()) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_ENTITY_NAME",
                                    fieldKey = "category",
                                    labelAr = "اسم بند المصروف",
                                    messageAr = "اسم بند/تصنيف المصروف مطلوب",
                                    suggestionAr = "حدّد اسم البند بوضوح، مثل: أضف بند مصروف دعاية"
                                )
                            )
                        }
                    }

                    "TRANSFER_CASH", "TRANSFER" -> {
                        if (enriched.amount <= 0.0 || enriched.hasExplicitQuantityOrAmount == false) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "INVALID_AMOUNT",
                                    fieldKey = "amount",
                                    labelAr = "مبلغ التحويل",
                                    messageAr = "مبلغ التحويل النقدي مطلوب ويجب أن يكون أكبر من صفر",
                                    suggestionAr = "حدّد مبلغاً موجباً للتحويل، مثل: حول 500 من الصندوق الرئيسي إلى العهدة"
                                )
                            )
                        }
                        if (enriched.targetCashBoxName.isNullOrBlank()) {
                            missing.add(
                                SchemaRequirementFinding(
                                    code = "MISSING_REQUIRED_FIELD",
                                    fieldKey = "targetCashBoxName",
                                    labelAr = "الصندوق المستلم",
                                    messageAr = "الصندوق أو الحساب المحوّل إليه مطلوب لإتمام التحويل النقدي",
                                    suggestionAr = "حدّد وجهة التحويل، مثل: ... إلى صندوق العهدة"
                                )
                            )
                        }
                        if (enriched.cashBoxName.isNullOrBlank()) defaults.add("الصندوق المصدر ← $defaultCashBoxName")
                        if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
                    }
                }
            }

            "TRANSACTION" -> {
                if (enriched.transactionType == null) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_REQUIRED_FIELD",
                            fieldKey = "transactionType",
                            labelAr = "نوع القيد",
                            messageAr = "تعذر تحديد نوع العملية المالية (قبض/صرف/مصروف/إيراد/تحويل)",
                            suggestionAr = "وضّح نوع العملية في بداية السطر."
                        )
                    )
                }
                if (enriched.amount <= 0.0 || enriched.hasExplicitQuantityOrAmount == false) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "INVALID_AMOUNT",
                            fieldKey = "amount",
                            labelAr = "المبلغ",
                            messageAr = "المبلغ مفقود أو يساوي صفر (لا يوجد مبلغ افتراضي)",
                            suggestionAr = "أضف مبلغاً موجباً أكبر من صفر."
                        )
                    )
                }
                val needsParty = enriched.transactionType in setOf(
                    TransactionType.CUSTOMER_RECEIPT,
                    TransactionType.SUPPLIER_PAYMENT,
                    TransactionType.CUSTOMER_NEW_DEBIT,
                    TransactionType.SUPPLIER_NEW_CREDIT
                )
                if (needsParty && enriched.partyName.isNullOrBlank()) {
                    val roleAr = if (enriched.transactionType in setOf(TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT)) "المورد" else "العميل"
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_REQUIRED_FIELD",
                            fieldKey = "partyName",
                            labelAr = "اسم $roleAr",
                            messageAr = "اسم $roleAr مطلوب لقيد الحركة على حسابه (لا يُقبل اسم وهمي افتراضي)",
                            suggestionAr = "اذكر اسم $roleAr الحقيقي، مثل: ... ${if (roleAr == "العميل") "من العميل أحمد" else "للمورد شركة النور"}"
                        )
                    )
                }
                if (enriched.transactionType == TransactionType.TRANSFER && enriched.targetCashBoxName.isNullOrBlank()) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_REQUIRED_FIELD",
                            fieldKey = "targetCashBoxName",
                            labelAr = "الصندوق المستلم",
                            messageAr = "الصندوق المحوّل إليه مطلوب لإتمام التحويل النقدي",
                            suggestionAr = "حدّد وجهة التحويل، مثل: ... إلى صندوق العهدة"
                        )
                    )
                }
                if (enriched.cashBoxName.isNullOrBlank() || !enriched.isCashBoxExplicit) {
                    defaults.add("الصندوق ← ${enriched.cashBoxName ?: defaultCashBoxName}")
                }
                if (enriched.transactionType == TransactionType.EXPENSE && enriched.category.isBlank()) {
                    defaults.add("البند ← نثرية ومصروفات عامة (افتراضي)")
                }
                if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
            }

            "SALE_INVOICE", "PURCHASE_INVOICE" -> {
                if (!isPreAi && enriched.productItems.isEmpty()) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_ITEMS",
                            fieldKey = "productItems",
                            labelAr = "الأصناف",
                            messageAr = "الفاتورة لا تحتوي على أصناف وكميات صالحة",
                            suggestionAr = "أضف صنفاً وكمية، مثل: بعت 5 قهوة بسعر 80"
                        )
                    )
                }
                if (enriched.isCash == false && enriched.partyName.isNullOrBlank()) {
                    val roleAr = if (enriched.action == "SALE_INVOICE") "العميل" else "المورد"
                    missing.add(
                        SchemaRequirementFinding(
                            code = "CREDIT_MISSING_PARTY",
                            fieldKey = "partyName",
                            labelAr = "اسم $roleAr (آجل)",
                            messageAr = "فاتورة آجلة بدون تحديد اسم $roleAr لتقييد الذمة على حسابه",
                            suggestionAr = "أضف اسم $roleAr الحقيقي أو غيّر طريقة الدفع إلى نقداً."
                        )
                    )
                }
                if (!enriched.isWarehouseExplicit) {
                    defaults.add("المخزن ← ${enriched.warehouseName ?: defaultWarehouseName}")
                }
                val normRawText = AccountingTaxonomy.normalizeForMatching(rawText)
                val hasExplicitPaymentMode = normRawText.contains("نقد") ||
                    normRawText.contains("كاش") ||
                    normRawText.contains("اجل") ||
                    normRawText.contains("علي الحساب") ||
                    Regex("""\b(?:cash|credit)\b""", RegexOption.IGNORE_CASE).containsMatchIn(normRawText) ||
                    (enriched.paidAmount != null && enriched.paidAmount > 0.0)
                if (enriched.isCash == null || (enriched.isCash == true && !hasExplicitPaymentMode)) {
                    defaults.add("الدفع ← نقدي (افتراضي)")
                }
                if (!enriched.isCashBoxExplicit && enriched.isCash != false) {
                    defaults.add("الصندوق ← ${enriched.cashBoxName ?: defaultCashBoxName}")
                }
                if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
            }

            "WAREHOUSE_TRANSFER" -> {
                val item = enriched.productItems.firstOrNull()
                if ((item == null || item.productName.isBlank()) && !isPreAi) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_ITEMS",
                            fieldKey = "productName",
                            labelAr = "اسم الصنف",
                            messageAr = "اسم الصنف المطلوب للتحويل المخزني غير محدد",
                            suggestionAr = "حدّد الصنف والكمية، مثل: حول 5 قهوة من المخزن الرئيسي إلى مخزن جدة"
                        )
                    )
                }
                if (enriched.hasExplicitQuantityOrAmount == false || (item != null && item.quantity <= 0.0)) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "INVALID_QTY",
                            fieldKey = "quantity",
                            labelAr = "الكمية المحولة",
                            messageAr = "الكمية المحولة مطلوبة ويجب أن تكون أكبر من صفر",
                            suggestionAr = "أضف عدداً موجباً للكمية المحولة."
                        )
                    )
                }
                if (enriched.targetWarehouseName.isNullOrBlank()) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_REQUIRED_FIELD",
                            fieldKey = "targetWarehouseName",
                            labelAr = "المخزن المستلم",
                            messageAr = "المخزن المستلم مطلوب للتحويل المخزني (لا توجد قيمة بديلة للوجهة)",
                            suggestionAr = "حدّد المخزن المستلم، مثل: ... إلى مخزن جدة"
                        )
                    )
                }
                if (!enriched.isWarehouseExplicit) {
                    defaults.add("المخزن المصدر ← ${enriched.warehouseName ?: defaultWarehouseName}")
                }
                if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
            }

            "ADJUST_STOCK" -> {
                val prodName = enriched.productItems.firstOrNull()?.productName ?: enriched.newName
                if (isPlaceholderOrBlank(prodName)) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "MISSING_PRODUCT",
                            fieldKey = "productName",
                            labelAr = "اسم الصنف",
                            messageAr = "اسم الصنف المراد جرده غير محدد",
                            suggestionAr = "اذكر اسم الصنف بوضوح، مثل: جرد صنف قهوة إلى 20"
                        )
                    )
                }
                if (enriched.hasExplicitQuantityOrAmount == false) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "INVALID_QTY",
                            fieldKey = "quantity",
                            labelAr = "الكمية الفعلية الجديدة",
                            messageAr = "الكمية الفعلية للجرد مفقودة (لن يتم تصفير الرصيد تلقائياً بدون رقم صريح)",
                            suggestionAr = "اكتب العدد الفعلي للجرد، مثل: جرد صنف قهوة إلى 15"
                        )
                    )
                }
                if (!enriched.isWarehouseExplicit) {
                    defaults.add("المخزن ← ${enriched.warehouseName ?: defaultWarehouseName}")
                }
                if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
            }

            "RECONCILE" -> {
                if (enriched.hasExplicitQuantityOrAmount == false) {
                    missing.add(
                        SchemaRequirementFinding(
                            code = "INVALID_AMOUNT",
                            fieldKey = "amount",
                            labelAr = "الرصيد الفعلي للصندوق",
                            messageAr = "الرصيد النقدي الفعلي مفقود لإتمام التسوية (لا يتم التصفير بدون رقم صريح)",
                            suggestionAr = "اكتب الرصيد الفعلي، مثل: تسوية صندوق الصندوق الرئيسي بمبلغ 5000"
                        )
                    )
                }
                if (!enriched.isCashBoxExplicit) {
                    defaults.add("الصندوق ← ${enriched.cashBoxName ?: defaultCashBoxName}")
                }
                if (enriched.transactionDateLabel == null) defaults.add("التاريخ ← وقت الجهاز")
            }
        }

        val finalIntent = enriched.copy(
            missingRequiredFields = missing.map { it.labelAr }.distinct(),
            defaultedFields = defaults.distinct()
        )

        return SchemaAnalysisResult(
            enrichedIntent = finalIntent,
            missingFindings = missing,
            defaultedFields = defaults.distinct()
        )
    }

    fun toBatchWarnings(
        findings: List<SchemaRequirementFinding>,
        ordinal: Int
    ): List<BatchCommandWarning> {
        return findings.map { f ->
            BatchCommandWarning(
                message = "${f.messageAr} (في الأمر #$ordinal)",
                severity = f.severity,
                code = f.code,
                suggestion = f.suggestionAr
            )
        }
    }

    private fun extractRegexGroup(text: String, patterns: List<String>): String? {
        for (p in patterns) {
            val m = Regex(p, RegexOption.IGNORE_CASE).find(text)
            if (m != null) {
                val raw = m.groupValues.getOrNull(1)?.trim()
                    ?.trim(':', '=', '-', '،', ',', '.', '"', '\'', ' ')
                if (!raw.isNullOrBlank()) return raw
            }
        }
        return null
    }

    private fun extractNumericAttribute(text: String, keywords: List<String>): Double? {
        for (kw in keywords) {
            val regex = Regex("""${Regex.escape(kw)}\s*[:：=]?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
            val m = regex.find(text)
            if (m != null) {
                return m.groupValues[1].toDoubleOrNull()
            }
        }
        return null
    }
}
