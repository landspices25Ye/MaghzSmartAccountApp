package com.example.domain

import com.example.ai.AccountingAssistant
import com.example.ai.LocalAccountingNLP
import com.example.ai.ParsedAccountingIntent
import com.example.ai.PreprocessedCommandsResult
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import androidx.room.withTransaction
import com.example.data.repository.AccountingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

object BatchCommandsEngine {

    private val decimalFormat = DecimalFormat("#,##0.##")

    val PRESET_TEMPLATES = listOf(
        BatchPresetTemplate(
            id = "daily_sales",
            title = "تحصيلات مبيعات اليوم",
            description = "تسجيل مقبوضات نقدية من عدة عملاء دفعة واحدة",
            commands = listOf(
                "قبضت 450 ريال من العميل محمد علي نقد مبيعات",
                "استلمت 700 ريال من العميل شركة النور",
                "قبض 250 ريال من أحمد سالم سداد حساب"
            )
        ),
        BatchPresetTemplate(
            id = "daily_expenses",
            title = "مصروفات تشغيلية يومية",
            description = "تسجيل بنزين، ضيافة، وفواتير متنوعة دفعة واحدة",
            commands = listOf(
                "صرفت 65 ريال بنزين للسيارة من الصندوق الرئيسي",
                "صرف 30 ريال ضيافة وبوفيه شاي وقهوة",
                "سجل مصروف 120 ريال صيانة كهرباء ومعدات"
            )
        ),
        BatchPresetTemplate(
            id = "supplier_and_transfer",
            title = "سداد مورد وتحويل عهدة",
            description = "دفع مستحقات للموردين مع تحويل نقدية لصندوق العهدة",
            commands = listOf(
                "سددت للمورد مؤسسة الأمل 1200 ريال دفعة حساب",
                "حول 500 ريال من الصندوق الرئيسي إلى صندوق العهدة",
                "سداد 400 ريال للمورد شركة التوزيع"
            )
        ),
        BatchPresetTemplate(
            id = "tabular_customers",
            title = "جدول إضافة عملاء 📊",
            description = "إضافة قائمة عملاء مع أرصدتهم وتواريخهم من جدول أو نص متعدد الأسطر",
            commands = listOf(
                "ضيف العملاء التاليين مع أرصدتهم وتاريخ الرصيد كما في الجدول التالي:",
                "",
                "اسم العميل   الرصيد   تاريخ الرصيد",
                "العميل 1    56644    27-8-2026",
                "العميل 2    2300     27-8-2026",
                "العميل 3    5543     27-8-2026"
            )
        ),
        BatchPresetTemplate(
            id = "sales_purchases_warehouses",
            title = "مبيعات ومشتريات ومخازن 🏪",
            description = "إضافة مخزن، فاتورة مشتريات، فاتورة مبيعات، وتحويل بضاعة بين المخازن",
            commands = listOf(
                "أضف مخزن جديد باسم مخزن جدة في جدة",
                "اشتريت 10 كرتون قهوة عربية مختصة بسعر 50 من المورد شركة البن للمخزن الرئيسي",
                "حول 4 قهوة عربية مختصة من المخزن الرئيسي إلى مخزن جدة",
                "بعت 3 قهوة عربية مختصة للعميل خالد بسعر 85 من المخزن الرئيسي نقداً"
            )
        ),
        BatchPresetTemplate(
            id = "audit_and_reconcile",
            title = "تدقيق وجرد مالي",
            description = "إجراء جرد للصندوق مع تدقيق مالي شامل وميزان المراجعة",
            commands = listOf(
                "تسوية صندوق الصندوق الرئيسي بمبلغ 5000 ريال",
                "دقق الحسابات وافحص التوازن المالي",
                "استعرض ميزان المراجعة والقوائم المالية"
            )
        )
    )

    private val COMMAND_STARTER_PATTERN = listOf(
        "فاتورة مبيعات", "فاتورة بيع", "فاتورة مشتريات", "فاتورة شراء",
        "سجل مصروف", "سجل إيراد", "سجل ايراد", "سجل قيد", "سجل دين", "سجل على",
        "سجل عميل", "سجل مورد", "سجل صندوق", "سجل مخزن", "سجل صنف", "سجل منتج",
        "add customer", "add supplier", "add product", "add warehouse", "add cash box",
        "قبضت", "قبض", "استلمت", "استلم", "تحصيل", "وصلني", "أخذت", "اخذت",
        "صرفت", "صرف", "مصروف",
        "دفعت", "سددت", "سداد", "أعطيت", "اعطيت",
        "سلفت", "أقرضت", "اقرضت", "دين على", "دين من", "تداينت", "استلفت",
        "إيراد", "ايراد", "تحويل", "حولت", "حول", "نقلت", "انقل", "نقل", "قيد", "اخصم",
        "بعت", "بيع", "اشتريت", "شريت", "شراء", "توريد",
        "أضف", "اضف", "ضيف", "إضافة", "اضافة", "أنشئ", "انشئ",
        "عدل", "تعديل", "احذف", "حذف", "امسح",
        "تسوية", "جرد", "دقق", "تدقيق",
        "sold", "bought", "paid", "received", "collected", "spent", "transfer"
    ).sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    private val DIRECTIVE_HEADER_PREFIX_REGEX = Regex(
        """^((?:في|بـ?|من)\s+(?:مخزن|المخزن|مستودع|المستودع|صندوق|الصندوق|خزينة|بنك)\b[^:]*|(?:للعميل|للمورد|العميل|المورد)\b[^:]*|اجعل\b[^:]*|(?:تاريخ العمليات|تاريخ الأرصدة|تاريخ الارصدة|بتاريخ|تاريخ)\b[^:]*|(?:ضيف|أضف|اضف|سجل)\s+(?:العملاء|الموردين)[^:]*|بالآجل|بالاجل|نقداً|نقدا|(?:in|from)\s+(?:warehouse|main warehouse|branch)\b[^:]*|(?:for\s+(?:customer|client|supplier|vendor)|customer|supplier)\b[^:]*|(?:use\s+.+?\s+for\s+all|on\s+credit|cash\s+only|date)\b[^:]*|(?:add|import)\s+(?:customers|suppliers)\b[^:]*)\s*:\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val INLINE_NUMBERING_REGEX = Regex(
        """(?<=\s)(?=(?:\d{1,2}|[١-٩])[\.\)]\s+(?!\d)(?:$COMMAND_STARTER_PATTERN))"""
    )

    private val COMPOUND_BOUNDARY_REGEX = Regex(
        """(?:\s*[،,]\s*(?!(?:\d{3}\b))|\s+(?:ثم|وبعدها|وبعدين|بعدها|بعدين|وكذلك|وإيضاً|وأيضاً|then|and)\s+|\s+و(?=(?:$COMMAND_STARTER_PATTERN)(?:\s|$)))(?:(?:و|ثم|بعدها|بعدين|وكذلك)\s*)?(?=(?:$COMMAND_STARTER_PATTERN)(?:\s|$))""",
        RegexOption.IGNORE_CASE
    )

    fun containsBatchDirective(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return false
        val norm = com.example.ai.AccountingTaxonomy.normalizeForMatching(trimmed)
        val hasSplitDirective = Regex(
            """(اقسم|قسم|مناصفة|مناصفه|بالنصف)\s+(?:المبلغ|المبالغ|بين|\d+(?:\.\d+)?|مناصفة|مناصفه|بالنصف|\s)*?(?:بين\s+)?[^\n؛,]+?\s+و\s*[^\n؛,]+""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(trimmed) || Regex(
            """(?:split|divide)\s+(?:the\s+amounts?|amounts?|it|them|50/50|equally|\d+(?:\.\d+)?|\s)*?(?:between\s+)?[A-Za-z0-9\s._'-]+?\s+and\s+[A-Za-z0-9\s._'-]+""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(trimmed)
        val hasTabularHeader = listOf(
            "ضيف العملاء", "اضف العملاء", "اضافه عملاء", "سجل العملاء",
            "ضيف الموردين", "اضف الموردين", "اضافه موردين", "سجل الموردين",
            "add customers", "add suppliers", "import customers", "import suppliers"
        ).any { norm.contains(com.example.ai.AccountingTaxonomy.normalizeForMatching(it)) }
        val hasForAllDirective = norm.contains("for all") || norm.contains("جميع العمليات") ||
            norm.contains("كل العمليات") || norm.contains("اجعل")
        return hasSplitDirective || hasTabularHeader || hasForAllDirective
    }

    fun splitBatchText(input: String): List<String> {
        if (input.isBlank()) return emptyList()

        val rawLines = input.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }

        val candidateCommands = mutableListOf<String>()

        for (line in rawLines) {
            val cleanLine = line
                .replace(Regex("""^[\s•\*]+"""), "")
                .replace(Regex("""^-\s+"""), "")
                .replace(Regex("""^\d{1,3}(?:[\.\)]\s+|\.(?=[^\d\s.])|\s*-(?!\d)\s*)"""), "")
                .trim()

            if (cleanLine.isBlank()) continue

            // Extract leading directive header before ":" if followed by inline commands (e.g. "في مخزن جدة بالآجل: بعت 5 قهوة...")
            val directiveMatch = DIRECTIVE_HEADER_PREFIX_REGEX.matchEntire(cleanLine)
            val linesToProcess = if (directiveMatch != null) {
                val headerPart = directiveMatch.groupValues[1].trim() + ":"
                val bodyPart = directiveMatch.groupValues[2].trim()
                if (bodyPart.isNotBlank()) listOf(headerPart, bodyPart) else listOf(cleanLine)
            } else {
                listOf(cleanLine)
            }

            for (segment in linesToProcess) {
                if (segment.endsWith(":")) {
                    candidateCommands.add(segment)
                    continue
                }

                // First split explicit semicolons or inline numbered lists
                val majorParts = if (segment.contains(";") || segment.contains("؛")) {
                    segment.split(Regex("""[;؛]""")).map { it.trim() }.filter { it.isNotBlank() }
                } else if (INLINE_NUMBERING_REGEX.containsMatchIn(segment)) {
                    segment.split(INLINE_NUMBERING_REGEX)
                        .map { it.replace(Regex("""^(?:\d{1,2}|[١-٩])[\.\)]\s+"""), "").trim() }
                        .filter { it.isNotBlank() }
                } else {
                    listOf(segment)
                }

                for (part in majorParts) {
                    if (containsMultipleSentenceCommands(part)) {
                        val splitParts = splitCompoundArabicSentence(part)
                        if (splitParts.size > 1) {
                            candidateCommands.addAll(splitParts)
                        } else {
                            candidateCommands.add(part)
                        }
                    } else {
                        candidateCommands.add(part)
                    }
                }
            }
        }

        return candidateCommands
    }

    private fun isProtectedNonSplitSentence(text: String): Boolean {
        val lower = text.trim().lowercase()
        val isMemoryOrSplit = lower.startsWith("تذكر ان") || lower.startsWith("تذكر أن") ||
            lower.startsWith("احفظ عندك") || lower.startsWith("remember") ||
            lower.startsWith("اقسم") || lower.startsWith("قسم ") ||
            lower.startsWith("split ") || lower.startsWith("divide ")
        if (isMemoryOrSplit) return true

        val reportStarters = listOf(
            "تقرير", "سندات", "السندات", "سجل السندات", "دفتر اليومية", "إيصالات", "ايصالات",
            "كشف حساب", "كشف ", "ملخص ", "تحليل ", "ميزان المراجعة",
            "القوائم المالية", "قائمة الدخل", "الميزانية العمومية", "الأرباح والخسائر", "أرباح وخسائر",
            "أرصدة المخازن", "ارصدة المخازن", "جرد المخازن", "جرد المخزون", "تدقيق", "فحص الحسابات",
            "حركة المخزون", "حركات المخزون", "حركة المخازن", "حركات المخازن", "حركة المستودع",
            "حركة الصنف", "حركة صنف", "حركة الأصناف", "حركة الاصناف", "حركة المنتجات",
            "أعطني تقرير", "اعطني تقرير", "أعطني ملخص", "اعطني ملخص", "أعطني كشف", "اعطني كشف",
            "أريد تقرير", "اريد تقرير", "أريد ملخص", "اريد ملخص", "استعرض ", "اعرض ",
            "أظهر ", "اظهر ", "ابحث ", "استعلام ", "استخرج ", "تفاصيل ", "كل السندات", "جميع السندات",
            "كم رصيد", "كم فواتير", "كم إجمالي", "كم اجمالي", "ما هي", "ما هو", "من هو", "هل يوجد",
            "وريني", "هات ", "طلع لي", "report", "statement", "trial balance", "profit and loss", "voucher"
        )
        return reportStarters.any { lower.startsWith(it) }
    }

    private fun containsMultipleSentenceCommands(text: String): Boolean {
        if (isProtectedNonSplitSentence(text)) return false
        val matches = COMPOUND_BOUNDARY_REGEX.findAll(text).toList()
        if (matches.isEmpty()) return false
        val firstMatch = matches.first()
        val leftSide = text.substring(0, firstMatch.range.first).trim()
        val rightSide = text.substring(firstMatch.range.last + 1).trim()
        if (leftSide.isBlank() || rightSide.isBlank()) return false
        // Partial invoice payment phrases ("ودفع منها 100", "ودفعت منهم 50", "وسدد منها 100") belong to the invoice on the left
        if (Regex("""^(?:دفع|دفعت|سدد|سددت)\s+(?:منها|منهم|منه)\b""").containsMatchIn(rightSide)) {
            return false
        }
        return Regex("""(?:^|\s)(?:$COMMAND_STARTER_PATTERN)(?:\s|$)""", RegexOption.IGNORE_CASE)
            .containsMatchIn(leftSide)
    }

    private fun splitCompoundArabicSentence(text: String): List<String> {
        if (isProtectedNonSplitSentence(text)) return listOf(text)
        val result = mutableListOf<String>()
        var currentStart = 0
        for (match in COMPOUND_BOUNDARY_REGEX.findAll(text)) {
            val left = text.substring(currentStart, match.range.first).trim()
            val right = text.substring(match.range.last + 1).trim()
            val isPartialInvoicePayment = Regex("""^(?:دفع|دفعت|سدد|سددت)\s+(?:منها|منهم|منه)\b""").containsMatchIn(right)
            val leftHasCommand = Regex("""(?:^|\s)(?:$COMMAND_STARTER_PATTERN)(?:\s|$)""", RegexOption.IGNORE_CASE).containsMatchIn(left)
            if (left.isNotBlank() && leftHasCommand && !isPartialInvoicePayment) {
                result.add(left)
                currentStart = match.range.last + 1
            }
        }
        val tail = text.substring(currentStart).trim()
        if (tail.isNotBlank()) result.add(tail)
        return if (result.size > 1) result else listOf(text)
    }

    fun preprocessLocalPromptDirectives(
        input: String,
        defaultCashBoxName: String = "الصندوق الرئيسي"
    ): Pair<String, List<String>> {
        val rawCommands = splitBatchText(input)
        if (rawCommands.isEmpty()) return Pair("لم يتم العثور على أوامر", emptyList())

        val directivesApplied = mutableListOf<String>()
        val normInput = com.example.ai.AccountingTaxonomy.normalizeForMatching(input)

        val isBatchAddCustomer = listOf(
            "ضيف العملاء", "اضف العملاء", "اضافه عملاء", "سجل العملاء",
            "add customers", "import customers"
        ).any { normInput.contains(com.example.ai.AccountingTaxonomy.normalizeForMatching(it)) }
        val isBatchAddSupplier = listOf(
            "ضيف الموردين", "اضف الموردين", "اضافه موردين", "سجل الموردين",
            "add suppliers", "import suppliers"
        ).any { normInput.contains(com.example.ai.AccountingTaxonomy.normalizeForMatching(it)) }

        val finalCommands = mutableListOf<String>()

        if (isBatchAddCustomer || isBatchAddSupplier) {
            val entityTypeLabel = if (isBatchAddCustomer) "عميل" else "مورد"
            directivesApplied.add("استخراج وتفكيك جدول إضافة الـ ${entityTypeLabel}ين")

            for (cmd in rawCommands) {
                val trimmed = cmd.trim()
                if (trimmed.matches(Regex("""^[\|\s\-:=+]+$"""))) continue
                val normCmd = com.example.ai.AccountingTaxonomy.normalizeForMatching(trimmed)
                if ((normCmd.contains("العملاء") || normCmd.contains("الموردين") || normCmd.contains("الرصيد") ||
                        normCmd.contains("تاريخ") || normCmd.contains("customer") || normCmd.contains("supplier") ||
                        normCmd.contains("balance")) &&
                    !trimmed.contains(Regex("""[0-9٠-٩]"""))
                ) {
                    continue
                }

                val parsedRow = com.example.ai.ArabicDateParser.parseTabularEntityRow(trimmed, entityTypeLabel)
                if (parsedRow != null) {
                    finalCommands.add(parsedRow.explicitCommandText)
                } else {
                    finalCommands.add(trimmed)
                }
            }
        } else {
            val boxMatchAr = Regex("""(?:من صندوق|من خزينة|من حساب بنك|من بنك|اعتمد صندوق)\s+([^\n؛,.:]+)""", RegexOption.IGNORE_CASE).find(input)
            val boxMatchEn = Regex("""(?:use|from)\s+(?:cash\s*box|box|bank)?\s*([A-Za-z0-9\s._'-]+?\s*(?:cash\s*box|box|bank))\s*(?:for all|:)?""", RegexOption.IGNORE_CASE).find(input)
            val boxOverride = boxMatchAr?.groupValues?.get(1)?.trim() ?: boxMatchEn?.groupValues?.get(1)?.trim()

            val splitMatchAr = Regex("""(اقسم|قسم|مناصفة|مناصفه|بالنصف)\s+(?:المبلغ|المبالغ|بين|\d+(?:\.\d+)?|مناصفة|مناصفه|بالنصف|\s)*?(?:بين\s+)?([^\n؛,]+?)\s+و\s+([^\n؛,]+)""", RegexOption.IGNORE_CASE).find(input)
            val splitMatchEn = Regex("""(?:split|divide)\s+(?:the\s+amounts?|amounts?|it|them|50/50|equally|\d+(?:\.\d+)?|\s)*?(?:between\s+)?([A-Za-z0-9\s._'-]+?)\s+and\s+([A-Za-z0-9\s._'-]+)""", RegexOption.IGNORE_CASE).find(input)

            if (splitMatchAr != null || splitMatchEn != null) {
                val partyA = (splitMatchAr?.groupValues?.get(2) ?: splitMatchEn!!.groupValues[1]).trim()
                val partyB = (splitMatchAr?.groupValues?.get(3) ?: splitMatchEn!!.groupValues[2]).trim()
                directivesApplied.add("تقسيم المبالغ مناصفة بين $partyA و $partyB")

                for (cmd in rawCommands) {
                    val normCmd = com.example.ai.AccountingTaxonomy.normalizeForMatching(cmd)
                    if (normCmd.contains("اقسم") || normCmd.contains("قسم") || normCmd.startsWith("split ") || normCmd.startsWith("divide ")) continue

                    val amountMatch = Regex("""\d+(\.\d+)?""").find(cmd)
                    if (amountMatch != null) {
                        val fullAmount = amountMatch.value.toDoubleOrNull() ?: 0.0
                        val halfAmount = fullAmount / 2.0
                        val formattedHalf = if (halfAmount % 1.0 == 0.0) halfAmount.toLong().toString() else String.format(java.util.Locale.US, "%.2f", halfAmount)
                        val isEnglishCmd = !Regex("""[\u0600-\u06FF]""").containsMatchIn(cmd)

                        if (isEnglishCmd) {
                            finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " for customer $partyA")
                            finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " for customer $partyB")
                        } else {
                            finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " للعميل $partyA")
                            finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " للعميل $partyB")
                        }
                    } else {
                        finalCommands.add(cmd)
                    }
                }
            } else {
                for (cmd in rawCommands) {
                    var processedCmd = cmd
                    if (boxOverride != null && !cmd.contains("صندوق") && !cmd.contains("بنك") && !cmd.contains("مخزن") &&
                        !cmd.lowercase().contains("cash box") && !cmd.lowercase().contains("bank")
                    ) {
                        val isEnglishCmd = !Regex("""[\u0600-\u06FF]""").containsMatchIn(cmd)
                        processedCmd = if (isEnglishCmd) "$cmd from cash box $boxOverride" else "$cmd من صندوق $boxOverride"
                    }
                    finalCommands.add(processedCmd)
                }
                if (boxOverride != null) {
                    directivesApplied.add("تطبيق المورد على صندوق $boxOverride")
                }
            }
        }

        val summary = if (directivesApplied.isNotEmpty()) {
            "🧠 تم تحليل التوجيهات وتطبيق: " + directivesApplied.joinToString(" • ")
        } else {
            "تم تفكيك النص إلى ${finalCommands.size} أمر فردي صريح جاهز للتنفيذ"
        }

        return Pair(summary, if (finalCommands.isNotEmpty()) finalCommands else rawCommands)
    }

    suspend fun buildAndVerifyBatchItemsFromPreprocessed(
        preprocessed: PreprocessedCommandsResult,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        availableCategories: List<String>,
        products: List<Product> = emptyList(),
        warehouses: List<Warehouse> = emptyList(),
        warehouseStocks: List<WarehouseStock> = emptyList(),
        cashBoxes: List<CashBox> = emptyList(),
        parties: List<Party> = emptyList()
    ): Pair<List<BatchCommandItem>, BatchVerificationReport> = withContext(Dispatchers.Default) {
        val prodNames = products.map { it.name }
        val whNames = warehouses.map { it.name }
        val defaultWhName = warehouses.firstOrNull { it.isDefault }?.name ?: "المخزن الرئيسي"

        val rawItems = preprocessed.atomizedCommands.map { atom ->
            val resolvedIntent = atom.parsedIntent ?: LocalAccountingNLP.parse(
                input = atom.commandText,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = defaultCashBoxName,
                availableCategories = availableCategories,
                availableProducts = prodNames,
                availableWarehouses = whNames,
                defaultWarehouseName = defaultWhName
            )
            BatchCommandItem(
                id = atom.id,
                rawText = atom.commandText,
                parsedIntent = resolvedIntent,
                sourceLineIndices = atom.sourceLineIndices,
                warnings = atom.preVerificationWarnings,
                wasCompiledByAi = atom.wasCompiledByAi,
                isSelected = true,
                status = BatchCommandStatus.PENDING
            )
        }

        val analyzed = BatchConflictAnalyzer.analyze(
            items = rawItems,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            cashBoxes = cashBoxes,
            parties = parties,
            defaultCurrencySymbol = defaultCurrencySymbol
        )
        val mergedWithPreWarnings = analyzed.mapIndexed { idx, item ->
            val pre = rawItems[idx].warnings
            if (pre.isEmpty()) item else item.copy(warnings = (pre + item.warnings).distinctBy { "${it.code}:${it.message}" })
        }
        BatchInternalVerifier.verifyCompiledBatch(
            items = mergedWithPreWarnings,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            cashBoxes = cashBoxes,
            parties = parties
        )
    }

    suspend fun buildBatchItemsFromPreprocessed(
        preprocessed: PreprocessedCommandsResult,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        availableCategories: List<String>,
        products: List<Product> = emptyList(),
        warehouses: List<Warehouse> = emptyList(),
        warehouseStocks: List<WarehouseStock> = emptyList(),
        cashBoxes: List<CashBox> = emptyList(),
        parties: List<Party> = emptyList()
    ): List<BatchCommandItem> = buildAndVerifyBatchItemsFromPreprocessed(
        preprocessed = preprocessed,
        defaultCurrencySymbol = defaultCurrencySymbol,
        defaultCashBoxName = defaultCashBoxName,
        availableCategories = availableCategories,
        products = products,
        warehouses = warehouses,
        warehouseStocks = warehouseStocks,
        cashBoxes = cashBoxes,
        parties = parties
    ).first

    suspend fun parseBatchItems(
        commands: List<String>,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        availableCategories: List<String>,
        assistant: AccountingAssistant? = null,
        repository: AccountingRepository? = null,
        parties: List<Party> = emptyList(),
        cashBoxes: List<CashBox> = emptyList(),
        currencies: List<AppCurrency> = emptyList(),
        expenseCategories: List<ExpenseCategory> = emptyList(),
        availableProducts: List<String> = emptyList(),
        availableWarehouses: List<String> = emptyList()
    ): List<BatchCommandItem> = withContext(Dispatchers.Default) {
        val defaultWhName = availableWarehouses.firstOrNull() ?: "المخزن الرئيسي"
        val result = mutableListOf<BatchCommandItem>()

        for ((index, cmd) in commands.withIndex()) {
            val intent = LocalAccountingNLP.parse(
                input = cmd,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = defaultCashBoxName,
                availableCategories = availableCategories,
                availableProducts = availableProducts,
                availableWarehouses = availableWarehouses,
                defaultWarehouseName = defaultWhName,
                availableParties = parties.map { it.name },
                availableCashBoxes = cashBoxes.map { it.name }
            )

            result.add(
                BatchCommandItem(
                    rawText = cmd,
                    parsedIntent = intent,
                    sourceLineIndices = listOf(index + 1),
                    wasCompiledByAi = false,
                    isSelected = true,
                    status = BatchCommandStatus.PENDING
                )
            )
        }

        result
    }

    private class BatchAtomicRollbackException(
        val triggerItemId: String,
        val triggerMessage: String,
        val isCancellation: Boolean = false
    ) : RuntimeException(triggerMessage)

    suspend fun executeBatch(
        items: List<BatchCommandItem>,
        assistant: AccountingAssistant,
        repository: AccountingRepository,
        parties: List<Party>,
        cashBoxes: List<CashBox>,
        expenseCategories: List<ExpenseCategory>,
        currencies: List<AppCurrency>,
        currencySymbol: String = "ر.ي",
        retryFailedOnly: Boolean = false,
        enforceInternalVerification: Boolean = true,
        leaveConflictingUnexecutedForReview: Boolean = false,
        isEnglish: Boolean = false,
        atomicMode: Boolean = false,
        shouldCancel: () -> Boolean = { false },
        onProgress: (currentIndex: Int, totalCount: Int, currentItem: BatchCommandItem) -> Unit
    ): BatchExecutionSummary = withContext(Dispatchers.IO) {
        val startTimeMs = System.currentTimeMillis()
        val resultById = items.associateBy { it.id }.toMutableMap()

        // Idempotency guard: NEVER re-execute items whose status is already SUCCESS
        val targetItems = items.filter { item ->
            item.isSelected &&
                item.status != BatchCommandStatus.SUCCESS && (
                !retryFailedOnly ||
                    item.status == BatchCommandStatus.FAILED ||
                    item.status == BatchCommandStatus.PENDING ||
                    item.isLeftUnexecutedForReview
                )
        }

        val totalToProcess = targetItems.size
        val reportBuilder = StringBuilder()
        var wasCancelled = false
        var rolledBackOnFailure = false

        suspend fun runBatchLoop() {
            var currentParties = repository.getAllPartiesList()
            var currentBoxes = repository.getAllCashBoxesList()
            var currentCategories = repository.getAllExpenseCategoriesList()
            val currentCurrencies = repository.getAllCurrenciesList()
            var activeMemories = repository.getActiveAiMemoriesList()
            var currentProducts = repository.getAllProductsList()
            var currentWarehouses = repository.getAllWarehousesList()
            var currentStocks = repository.getAllWarehouseStocksList()
            var mutableSnapshotDirty = false
            var metadataSnapshotDirty = false

            for ((index, item) in targetItems.withIndex()) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (shouldCancel()) {
                    wasCancelled = true
                    if (atomicMode) {
                        throw BatchAtomicRollbackException(
                            triggerItemId = item.id,
                            triggerMessage = if (isEnglish) "Batch cancelled by user" else "تم إيقاف الحزمة بناءً على طلب المستخدم",
                            isCancellation = true
                        )
                    }
                    break
                }

                val processingCopy = item.copy(
                    status = BatchCommandStatus.PROCESSING,
                    isLeftUnexecutedForReview = false
                )
                onProgress(index + 1, totalToProcess, processingCopy)

                if (enforceInternalVerification && item.hasBlockingWarning) {
                    val reasons = item.warnings
                        .filter { it.severity == ConflictSeverity.CRITICAL && (!it.effectivelyBypassable || !item.isBypassed) }
                        .joinToString(" | ") { it.message }
                        .ifBlank { item.warnings.filter { it.severity == ConflictSeverity.CRITICAL }.joinToString(" | ") { it.message } }

                    if (atomicMode) {
                        val blockedMsg = if (isEnglish) {
                            "Blocked by integrity verifier (atomic rollback): $reasons"
                        } else {
                            "تم الإيقاف والتراجع الذري في طبقة التحقق: $reasons"
                        }
                        val blockedItem = item.copy(
                            status = BatchCommandStatus.FAILED,
                            isLeftUnexecutedForReview = true,
                            executionMessage = blockedMsg
                        )
                        resultById[item.id] = blockedItem
                        reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: $blockedMsg\n\n")
                        onProgress(index + 1, totalToProcess, blockedItem)
                        throw BatchAtomicRollbackException(item.id, blockedMsg)
                    }

                    if (leaveConflictingUnexecutedForReview && !item.hasNonBypassableCriticalWarning) {
                        val deferredMsg = if (isEnglish) {
                            "⏸️ Held for review (edit / bypass / delete): $reasons"
                        } else {
                            "⏸️ بقي بلا تنفيذ للمراجعة (تعديل / تجاوز / حذف): $reasons"
                        }
                        val deferredItem = item.copy(
                            status = BatchCommandStatus.PENDING,
                            isLeftUnexecutedForReview = true,
                            executionMessage = deferredMsg
                        )
                        resultById[item.id] = deferredItem
                        onProgress(index + 1, totalToProcess, deferredItem)
                        reportBuilder.append("⏸ ${index + 1}. [${item.rawText}]: $deferredMsg\n\n")
                    } else {
                        val blockedMsg = if (item.hasNonBypassableCriticalWarning) {
                            if (isEnglish) "🚫 Blocked in internal verification layer (mandatory schema/data fix required): $reasons"
                            else "🚫 تم إيقافه في طبقة التحقق الداخلي (خطأ إلزامي يتطلب التعديل قبل التنفيذ): $reasons"
                        } else {
                            if (isEnglish) "🚫 Blocked in internal verification layer: $reasons"
                            else "🚫 تم إيقافه في طبقة التحقق الداخلي: $reasons"
                        }
                        val blockedItem = item.copy(
                            status = BatchCommandStatus.FAILED,
                            isLeftUnexecutedForReview = true,
                            executionMessage = blockedMsg
                        )
                        resultById[item.id] = blockedItem
                        onProgress(index + 1, totalToProcess, blockedItem)
                        reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: $blockedMsg\n\n")
                    }
                    continue
                }

                try {
                    if (mutableSnapshotDirty) {
                        currentParties = repository.getAllPartiesList()
                        currentBoxes = repository.getAllCashBoxesList()
                        currentProducts = repository.getAllProductsList()
                        currentWarehouses = repository.getAllWarehousesList()
                        currentStocks = repository.getAllWarehouseStocksList()
                        mutableSnapshotDirty = false
                    }
                    if (metadataSnapshotDirty) {
                        currentCategories = repository.getAllExpenseCategoriesList()
                        activeMemories = repository.getActiveAiMemoriesList()
                        metadataSnapshotDirty = false
                    }

                    val preIntent = item.parsedIntent
                    val usePreResolved = preIntent != null && preIntent.action !in listOf("CHAT", "QUESTION")

                    val assistantResult = if (usePreResolved) {
                        val expandedRaw = com.example.ai.SessionContextResolver.expandContextualReferences(
                            item.rawText,
                            assistant.sessionContext
                        )
                        val contextualIntent = com.example.ai.SessionContextResolver.applyContextFallback(
                            intent = preIntent!!,
                            rawInput = expandedRaw,
                            context = assistant.sessionContext
                        )
                        assistant.executePreResolvedIntent(
                            intent = contextualIntent,
                            rawInput = expandedRaw,
                            repository = repository,
                            existingParties = currentParties,
                            existingBoxes = currentBoxes,
                            existingCategories = currentCategories,
                            existingCurrencies = currentCurrencies,
                            activeMemories = activeMemories,
                            existingProducts = currentProducts,
                            existingWarehouses = currentWarehouses,
                            existingWarehouseStocks = currentStocks,
                            isEnglish = isEnglish
                        )
                    } else {
                        assistant.processUserSpeechOrText(
                            input = item.rawText,
                            repository = repository,
                            existingParties = currentParties,
                            existingBoxes = currentBoxes,
                            existingCategories = currentCategories,
                            existingCurrencies = currentCurrencies,
                            activeMemories = activeMemories,
                            isSubCommand = true,
                            existingProducts = currentProducts,
                            existingWarehouses = currentWarehouses,
                            existingWarehouseStocks = currentStocks,
                            isEnglish = isEnglish
                        )
                    }

                    val updatedItem = if (assistantResult.isSuccess) {
                        mutableSnapshotDirty = true
                        if (preIntent?.action in listOf("MANAGE_ENTITY", "MEMORY", "LEARN_MEMORY") ||
                            assistantResult.actionType in listOf("MANAGE_ENTITY", "MEMORY")
                        ) {
                            metadataSnapshotDirty = true
                        }
                        val tx = assistantResult.executedTransaction
                        reportBuilder.append("✔ ${index + 1}. [${item.rawText}]: ${assistantResult.reply}\n\n")
                        item.copy(
                            parsedIntent = if (tx != null && tx.amount > 0) item.parsedIntent?.copy(amount = tx.amount) else item.parsedIntent,
                            status = BatchCommandStatus.SUCCESS,
                            isLeftUnexecutedForReview = false,
                            executionMessage = assistantResult.reply,
                            createdTransactionId = tx?.id
                        )
                    } else {
                        reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: ${assistantResult.reply}\n\n")
                        val failedItem = item.copy(
                            status = BatchCommandStatus.FAILED,
                            isLeftUnexecutedForReview = true,
                            executionMessage = assistantResult.reply
                        )
                        if (atomicMode) {
                            resultById[item.id] = failedItem
                            onProgress(index + 1, totalToProcess, failedItem)
                            throw BatchAtomicRollbackException(item.id, assistantResult.reply)
                        }
                        failedItem
                    }

                    resultById[item.id] = updatedItem
                    onProgress(index + 1, totalToProcess, updatedItem)
                } catch (rollback: BatchAtomicRollbackException) {
                    throw rollback
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val errorMsg = e.localizedMessage ?: if (isEnglish) {
                        "Unexpected error while executing command"
                    } else {
                        "خطأ غير متوقع أثناء تنفيذ العملية"
                    }
                    val failedItem = item.copy(
                        status = BatchCommandStatus.FAILED,
                        isLeftUnexecutedForReview = true,
                        executionMessage = errorMsg
                    )
                    resultById[item.id] = failedItem
                    onProgress(index + 1, totalToProcess, failedItem)
                    reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: $errorMsg\n\n")
                    if (atomicMode) {
                        throw BatchAtomicRollbackException(item.id, errorMsg)
                    }
                }
            }
        }

        if (atomicMode && totalToProcess > 0) {
            try {
                repository.database.withTransaction {
                    runBatchLoop()
                }
            } catch (rollback: BatchAtomicRollbackException) {
                rolledBackOnFailure = true
                if (rollback.isCancellation) {
                    wasCancelled = true
                }
                // Transaction rolled back completely in SQLite: revert previously-succeeded items from this batch
                val rolledBackNote = if (isEnglish) {
                    "↩️ Rolled back automatically because another item failed (${rollback.triggerMessage})"
                } else {
                    "↩️ تم التراجع الكامل عن هذه العملية لحماية التوازن المحاسبي بسبب تعثر أمر آخر"
                }
                for (target in targetItems) {
                    val current = resultById[target.id] ?: target
                    if (current.id != rollback.triggerItemId && current.status == BatchCommandStatus.SUCCESS) {
                        val reverted = current.copy(
                            status = BatchCommandStatus.PENDING,
                            isLeftUnexecutedForReview = false,
                            executionMessage = rolledBackNote,
                            createdTransactionId = null
                        )
                        resultById[target.id] = reverted
                        onProgress(0, totalToProcess, reverted)
                    }
                }
                reportBuilder.appendLine()
                reportBuilder.appendLine(
                    if (isEnglish) "🛡️ ATOMIC ROLLBACK EXECUTED: Zero partial writes committed (${rollback.triggerMessage})."
                    else "🛡️ تم التراجع الذري الكامل عن الحزمة: لم يتم ترحيل أي قيود جزئية (${rollback.triggerMessage})."
                )
            }
        } else {
            runBatchLoop()
        }

        // Preserve skipped status for unselected items that haven't already succeeded
        items.filter { !it.isSelected && it.status != BatchCommandStatus.SUCCESS }.forEach { unselected ->
            resultById[unselected.id] = unselected.copy(
                status = BatchCommandStatus.SKIPPED,
                isLeftUnexecutedForReview = false,
                executionMessage = if (isEnglish) "Excluded from batch" else "تم استبعادها من الحزمة"
            )
        }

        val orderedResults = items.map { resultById[it.id] ?: it }
        val selectedResults = orderedResults.filter { it.isSelected }
        val successCount = selectedResults.count { it.status == BatchCommandStatus.SUCCESS }
        val failedCount = selectedResults.count { it.status == BatchCommandStatus.FAILED }
        val unexecutedForReviewCount = selectedResults.count { it.isLeftUnexecutedForReview }
        val skippedCount = orderedResults.count { it.status == BatchCommandStatus.SKIPPED || !it.isSelected }
        val returnedReviewItems = selectedResults.filter { it.needsPostExecutionReview }

        var totalInflow = 0.0
        var totalOutflow = 0.0
        var salesTotal = 0.0
        var purchasesTotal = 0.0
        var transfersCount = 0

        for (resItem in selectedResults) {
            if (resItem.status != BatchCommandStatus.SUCCESS) continue
            val intent = resItem.parsedIntent
            val amt = intent?.amount ?: 0.0
            when {
                intent?.action == "SALE_INVOICE" || intent?.transactionType == TransactionType.PRODUCT_SALE -> {
                    salesTotal += amt
                    totalInflow += amt
                }
                intent?.action == "PURCHASE_INVOICE" || intent?.transactionType == TransactionType.PRODUCT_PURCHASE -> {
                    purchasesTotal += amt
                    totalOutflow += amt
                }
                intent?.action == "WAREHOUSE_TRANSFER" -> {
                    transfersCount++
                }
                intent?.transactionType == TransactionType.CUSTOMER_RECEIPT ||
                    intent?.transactionType == TransactionType.INCOME -> {
                    totalInflow += amt
                }
                intent?.transactionType == TransactionType.SUPPLIER_PAYMENT ||
                    intent?.transactionType == TransactionType.EXPENSE -> {
                    totalOutflow += amt
                }
            }
        }

        val durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val summaryReport = buildString {
            if (isEnglish) {
                appendLine("⚡ Batch Execution Summary:")
                if (atomicMode) appendLine("• Mode: Atomic All-or-Nothing Transaction")
                if (rolledBackOnFailure) appendLine("• Status: Rolled Back Cleanly (0 partial writes)")
                if (wasCancelled) appendLine("• Status: Cancelled Mid-Run by User")
                appendLine("• Selected commands: ${selectedResults.size} (Processed now: $totalToProcess • ${durationMs}ms)")
                appendLine("• Succeeded: $successCount")
                if (unexecutedForReviewCount > 0) appendLine("• Left unexecuted for review: $unexecutedForReviewCount")
                if (failedCount > 0) appendLine("• Failed: $failedCount")
                if (skippedCount > 0) appendLine("• Skipped: $skippedCount")
                if (salesTotal > 0) appendLine("• Total Sales Invoices: ${decimalFormat.format(salesTotal)} $currencySymbol")
                if (purchasesTotal > 0) appendLine("• Total Purchase Invoices: ${decimalFormat.format(purchasesTotal)} $currencySymbol")
                if (transfersCount > 0) appendLine("• Warehouse Transfers: $transfersCount")
                appendLine("• Total Inflows & Sales: ${decimalFormat.format(totalInflow)} $currencySymbol")
                appendLine("• Total Outflows & Purchases: ${decimalFormat.format(totalOutflow)} $currencySymbol")
                if (returnedReviewItems.isNotEmpty()) {
                    appendLine()
                    appendLine("⏸️ Items pending review:")
                    returnedReviewItems.forEachIndexed { idx, rev ->
                        appendLine("  ${idx + 1}. ${rev.rawText} — ${rev.executionMessage ?: "Needs review"}")
                    }
                }
                appendLine()
                appendLine("Details:")
                append(reportBuilder.toString())
            } else {
                appendLine("⚡ تقرير تنفيذ حزمة العمليات:")
                if (atomicMode) appendLine("• وضع الأمان: تنفيذ ذري موحّد (الكل أو لا شيء)")
                if (rolledBackOnFailure) appendLine("• النتيجة: تراجع تلقائي كامل (لم يُرحّل أي تعديل جزئي)")
                if (wasCancelled) appendLine("• الحالة: تم إيقاف التنفيذ مؤقتاً بناءً على طلبك")
                appendLine("• إجمالي العمليات في الحزمة: ${selectedResults.size} (معالجة الآن: $totalToProcess • ${durationMs}ms)")
                appendLine("• العمليات الناجحة: $successCount")
                if (unexecutedForReviewCount > 0) {
                    appendLine("• أوامر بقيت بلا تنفيذ للمراجعة: $unexecutedForReviewCount")
                }
                if (failedCount > 0) appendLine("• العمليات المتعثرة: $failedCount")
                if (skippedCount > 0) appendLine("• العمليات المستبعدة: $skippedCount")
                if (salesTotal > 0) appendLine("• إجمالي فواتير المبيعات: ${decimalFormat.format(salesTotal)} $currencySymbol")
                if (purchasesTotal > 0) appendLine("• إجمالي فواتير المشتريات: ${decimalFormat.format(purchasesTotal)} $currencySymbol")
                if (transfersCount > 0) appendLine("• عدد التحويلات المخزنية: $transfersCount")
                appendLine("• إجمالي المقبوضات والمبيعات: ${decimalFormat.format(totalInflow)} $currencySymbol")
                appendLine("• إجمالي المدفوعات والمشتريات: ${decimalFormat.format(totalOutflow)} $currencySymbol")
                if (returnedReviewItems.isNotEmpty()) {
                    appendLine()
                    appendLine("⏸️ أوامر بقيت بلا تنفيذ للمراجعة (تعديل / تجاوز / حذف):")
                    returnedReviewItems.forEachIndexed { idx, rev ->
                        appendLine("  ${idx + 1}. ${rev.rawText} — ${rev.executionMessage ?: "تحتاج مراجعة"}")
                    }
                }
                appendLine()
                appendLine("التفاصيل:")
                append(reportBuilder.toString())
            }
        }.trimIndent()

        BatchExecutionSummary(
            totalCommands = selectedResults.size,
            successfulCount = successCount,
            failedCount = failedCount,
            totalInflow = totalInflow,
            totalOutflow = totalOutflow,
            executionReport = summaryReport,
            executedItemResults = orderedResults,
            skippedCount = skippedCount,
            unexecutedForReviewCount = unexecutedForReviewCount,
            salesTotal = salesTotal,
            purchasesTotal = purchasesTotal,
            warehouseTransfersCount = transfersCount,
            rolledBackOnFailure = rolledBackOnFailure,
            wasCancelled = wasCancelled,
            durationMs = durationMs,
            atomicModeUsed = atomicMode
        )
    }
}
