package com.example.ai

import com.example.BuildConfig
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiAccountingService(
    private val preferencesManager: AiPreferencesManager? = null
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    internal fun sanitizeJsonString(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace in 0 until lastBrace) {
            trimmed.substring(firstBrace, lastBrace + 1).trim()
        } else {
            trimmed
        }
    }

    private sealed interface GeminiHttpOutcome {
        data class Success(val body: String, val modelUsed: String) : GeminiHttpOutcome
        data class Failure(val code: Int, val message: String) : GeminiHttpOutcome
    }

    private fun executeRequestWithRetryOutcome(request: Request, maxRetries: Int = 2): Pair<String?, Pair<Int, String>?> {
        var attempt = 0
        var backoffMs = 600L
        var lastCode = 0
        var lastErrBody = ""
        while (attempt <= maxRetries) {
            try {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        return Pair(response.body?.string(), null)
                    }
                    lastCode = response.code
                    lastErrBody = response.body?.string().orEmpty()
                    val shouldRetry = (lastCode == 429 || lastCode in 500..599) && attempt < maxRetries
                    if (!shouldRetry) {
                        return Pair(null, Pair(lastCode, lastErrBody))
                    }
                }
            } catch (e: java.io.IOException) {
                lastErrBody = e.localizedMessage.orEmpty()
                if (attempt >= maxRetries) return Pair(null, Pair(lastCode, lastErrBody))
            }
            attempt++
            try {
                Thread.sleep(backoffMs)
            } catch (_: InterruptedException) {
                return Pair(null, Pair(lastCode, lastErrBody))
            }
            backoffMs *= 2
        }
        return Pair(null, Pair(lastCode, lastErrBody))
    }

    private fun buildModelCandidateList(primaryModel: String): List<String> {
        val cleaned = primaryModel.trim().ifBlank { AiPreferencesManager.DEFAULT_MODEL }
        val fallbacks = when {
            cleaned.contains("pro", ignoreCase = true) ->
                listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite")
            cleaned.contains("lite", ignoreCase = true) ->
                listOf("gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash")
            else ->
                listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash")
        }
        return (listOf(cleaned) + fallbacks).distinct()
    }

    private fun isModelNotFoundFailure(code: Int, errBody: String): Boolean {
        if (code == 404) return true
        if (code == 400 && (errBody.contains("not found", ignoreCase = true) ||
                errBody.contains("not supported for generateContent", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    private fun extractGeminiErrorMessage(code: Int, errBody: String): String {
        return try {
            val j = JSONObject(errBody)
            j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "رمز الخطأ: $code"
        } catch (_: Exception) {
            if (errBody.isNotBlank() && code == 0) errBody else "رمز الخطأ: $code"
        }
    }

    private fun executeGenerateContentWithFallback(
        primaryModel: String,
        apiKey: String,
        requestJson: JSONObject
    ): GeminiHttpOutcome {
        val candidates = buildModelCandidateList(primaryModel)
        val payload = requestJson.toString()
        var lastCode = 0
        var lastErr = ""

        for ((idx, modelId) in candidates.withIndex()) {
            val requestBody = payload.toRequestBody("application/json".toMediaType())
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
            val request = Request.Builder().url(url).post(requestBody).build()
            val (okBody, failure) = executeRequestWithRetryOutcome(request)
            if (okBody != null) {
                return GeminiHttpOutcome.Success(okBody, modelId)
            }
            if (failure != null) {
                lastCode = failure.first
                lastErr = failure.second
                val canFallback = isModelNotFoundFailure(lastCode, lastErr) && idx < candidates.lastIndex
                if (canFallback) {
                    continue
                }
                return GeminiHttpOutcome.Failure(lastCode, extractGeminiErrorMessage(lastCode, lastErr))
            }
        }
        return GeminiHttpOutcome.Failure(lastCode, extractGeminiErrorMessage(lastCode, lastErr))
    }

    suspend fun analyzeAccountingMessage(
        userInput: String,
        existingParties: List<String>,
        existingCashBoxes: List<String>,
        defaultCashBoxName: String = "الصندوق الرئيسي",
        availableExpenseCategories: List<String> = emptyList(),
        availableCurrencies: List<String> = emptyList(),
        defaultCurrencySymbol: String = "ر.ي",
        activeMemories: List<com.example.data.model.AiMemoryFact> = emptyList(),
        conversationHistory: List<Pair<String, Boolean>> = emptyList(),
        partiesWithBalances: List<String> = emptyList(),
        cashBoxesWithBalances: List<String> = emptyList(),
        productsWithDetails: List<String> = emptyList(),
        warehousesWithDetails: List<String> = emptyList(),
        defaultWarehouseName: String = "المخزن الرئيسي",
        sessionContextSummary: String = "",
        customApiKey: String? = null,
        modelOverride: String? = null,
        temperatureOverride: Float? = null,
        isEnglish: Boolean = false
    ): ParsedAccountingIntent? = withContext(Dispatchers.IO) {
        val apiKey = customApiKey?.ifBlank { null }
            ?: preferencesManager?.getEffectiveApiKey()
            ?: BuildConfig.GEMINI_API_KEY

        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext null
        }

        val selectedModel = modelOverride?.ifBlank { null }
            ?: preferencesManager?.getEffectiveModel()
            ?: AiPreferencesManager.DEFAULT_MODEL

        val temp = temperatureOverride?.toDouble()
            ?: preferencesManager?.temperature?.value?.toDouble()
            ?: 0.1

        try {
            val categoriesStr = if (availableExpenseCategories.isNotEmpty()) availableExpenseCategories.joinToString(", ") else "إيجار, فواتير ومرافق, رواتب وأجور, نقل ومواصلات وبنزين, صيانة وتشغيل, ضيافة وبوفيه ومأكولات, بضاعة ومشتريات, تسويق وإعلانات, نثرية ومصروفات عامة"
            val currenciesStr = if (availableCurrencies.isNotEmpty()) availableCurrencies.joinToString(", ") else "ر.ي (YER), ر.س (SAR), $ (USD), ج.م (EGP), د.إ (AED), د.ك (KWD)"
            val partiesDetails = if (partiesWithBalances.isNotEmpty()) partiesWithBalances.joinToString("; ") else existingParties.joinToString(", ")
            val boxesDetails = if (cashBoxesWithBalances.isNotEmpty()) cashBoxesWithBalances.joinToString("; ") else existingCashBoxes.joinToString(", ")
            val productsDetailsStr = if (productsWithDetails.isNotEmpty()) productsWithDetails.joinToString("; ") else "لا توجد أصناف مسجلة بعد (يمكنك إنشاؤها تلقائياً)"
            val warehousesDetailsStr = if (warehousesWithDetails.isNotEmpty()) warehousesWithDetails.joinToString("; ") else defaultWarehouseName

            val memorySection = if (activeMemories.isNotEmpty()) {
                """
                🧠 ذاكرة محاسب AI طويلة المدى (حقائق وقواعد محفوظة مسبقاً):
                ${activeMemories.joinToString("\n") { "• [${it.category.titleAr}] ${it.key}: ${it.fact}" }}
                (اعتمد هذه القواعد والحقائق بشكل طبيعي في فهم سياق العمليات والردود).
                """.trimIndent()
            } else {
                "🧠 ذاكرة المحاسب: لا توجد قواعد خاصة محفوظة بعد."
            }

            val nowMillis = System.currentTimeMillis()
            val todayIso = ArabicDateParser.formatIsoDate(nowMillis)
            val todayLabel = ArabicDateParser.formatDateLabel(nowMillis)

            val systemInstructionText = """
                أنت "المحاسب المالي الذكي" الخبير والمستشار المالي والتجاري لتطبيق محاسبة وإدارة مبيعات ومشتريات ومخازن متكامل.

                سياق العمل والأرصدة والمخزون الحالي:
                • تاريخ الجهاز اليوم: $todayIso ($todayLabel)
                • الصناديق/الخزائن والأرصدة: $boxesDetails (الصندوق الافتراضي: $defaultCashBoxName)
                • المخازن والمستودعات: $warehousesDetailsStr (المخزن الافتراضي: $defaultWarehouseName)
                • الأصناف والمنتجات المتوفرة: $productsDetailsStr
                • الأطراف (العملاء والموردين) والأرصدة: $partiesDetails
                • بنود المصروفات المعتمدة: $categoriesStr
                • العملات المتاحة: $currenciesStr (العملة الافتراضية: $defaultCurrencySymbol)
                ${if (sessionContextSummary.isNotBlank()) "• $sessionContextSummary (استفد منه لفهم الضمائر مثل: نفس العميل، نفس المخزن، عليه/له، واكمل المعنى بسلاسة)." else ""}

                $memorySection

                قواعد منع الهلوسة والقص الصارمة (إلزامية):
                • انقل أسماء العملاء والموردين والأصناف والمخازن والملاحظات حرفياً وبشكل كامل كما كتبها المستخدم دون اختصار أو قص أو حذف أي أرقام مدمجة في الاسم (مثل "العميل 1") ودون وضع "...".
                • ممنوع اختراع أو تخمين أرقام أو أسعار أو كميات أو تواريخ أو أسماء وهمية (لا تكتب أبداً أسماء مزيفة مثل "عميل جديد" أو "مورد جديد" أو "صنف جديد" أو "مخزن جديد" أو أصفار بديلة! إذا لم يرد الاسم المطلوب اتركه null، وإذا غابت الكمية أو المبلغ في الجرد/التسوية/السند ضع "hasExplicitQuantityOrAmount": false).
                • مطابقة حقول قاعدة البيانات بعمق وحفظ الفائض في الملاحظات:
                  - للأصناف (ADD_PRODUCT/UPDATE_PRODUCT): طابق الحقول sku (كود/باركود)، minAlertQuantity (حد التنبيه)، category (التصنيف)، productUnit، costPrice، sellingPrice، initialQuantity، warehouseName.
                  - للمخازن (ADD_WAREHOUSE/UPDATE_WAREHOUSE): طابق warehouseLocation (الموقع/العنوان)، warehouseManager (المدير/المسؤول).
                  - لبنود المصروفات (ADD_EXPENSE_CATEGORY/UPDATE_EXPENSE_CATEGORY): طابق monthlyBudget (الميزانية/السقف الشهري).
                  - جميع الملاحظات الصريحة والتفاصيل الإضافية غير المطابقة لأعمدة الجدول (مثل العنوان/الحي، البريد، الرقم الضريبي، رقم السجل، شروط الدفع، الضمان، اسم السائق، الأعمدة الزائدة) ضعها كاملةً في الحقل "extraNotes" كي تُحفظ داخل حقل الملاحظات في قاعدة البيانات!
                • ممنوع دمج عمليتين أو أكثر في كائن JSON واحد! إذا احتوى طلب المستخدم على عمليتين مستقلتين أو أكثر (مثل: فاتورة ومصروف، أو إضافة عميل ثم بيع له، أو قبض من عميل وسداد لمورد، أو مصروفين منفصلين، أو تحويلين، أو جدول/توجيهات لدفعة أوامر)، فاختر "action": "MULTI_COMMAND" وأعد قائمة الأوامر الفردية مكتملة السياق في مصفوفة "subCommands" ليعالجها محرك الدفعات بدقة تامة. أما الفاتورة الواحدة متعددة الأصناف لنفس العميل/المورد فتظل عملية واحدة ("SALE_INVOICE" أو "PURCHASE_INVOICE").
                • التواريخ: إذا ذكر المستخدم تاريخاً صريحاً أو نسبياً (مثل: 27-8-2026، أمس، قبل يومين، بتاريخ 15 أغسطس 2026) للأرصدة الافتتاحية أو لأي عملية، استخرجه في الحقل "transactionDate" بصيغة YYYY-MM-DD بناءً على تاريخ اليوم ($todayIso). وإذا لم يذكر المستخدم تاريخاً فضعه null ليُعتمد وقت الجهاز تلقائياً.

                ${AccountingTaxonomy.toGeminiSystemGlossary()}

                • تقارير الدردشة ومنع هلوسة الأرقام: عند طلب أي تقرير أو سجل سندات (قبض، صرف، تحويل، رصيد افتتاحي، تسوية، أو سند برقم محدد أو رقم مرجع ورقي) أو كشف حساب أو جرد أو أرباح أو ميزان مراجعة أو استعلام أرصدة أو حركة صنف أو مبيعات/مشتريات صنف/عميل/فاتورة محددة أو تحليلات ذكية ومؤشرات أداء، ممنوع تخمين أو كتابة أرقام من ذاكرتك أو اختيار "CHAT"؛ اختر دائماً "action": "REPORT" وحدد "reportType" والفلاتر الدقيقة (partyName, warehouseName, cashBoxName, items[0].productName, category, voucherNumber, invoiceNumberFilter, tradeDirectionFilter, referenceFilter, hasReferenceOnly, searchKeyword, reportStartDate, reportEndDate) وسيتولى محرك التقارير المحلي الحتمي استخراج الأرقام الحقيقية 100% من قاعدة البيانات.
                • رقم المرجع الورقي ورقم الفاتورة: إذا ذكر المستخدم رقم مرجع ورقي (مثل: "مرجع 105" أو "INV-12") عند الإنشاء استخرجه في "referenceNumber". وإذا سأل عن فاتورة أو فواتير محددة (مثل "فاتورة رقم SL-1001" أو "فواتير رقم 1 و 2") استخرجها في "invoiceNumberFilter"، وإذا حدد مبيعات فقط ضع tradeDirectionFilter="SALE" أو مشتريات فقط "PURCHASE".
                • متابعة الأسئلة المعلقة والضمائر: إذا كان هناك سؤال توضيحي معلق في سياق الجلسة وأجاب المستخدم بإجابة قصيرة (مثل: "قبض" أو "دفع للمورد" أو "رصيد افتتاحي" أو "نقداً" أو "آجل")، ادمج الإجابة مع العملية السابقة ونفذها بدقة. وفسّر الضمائر المتصلة والمنفصلة (رصيده، حسابه، فواتيره، له، عليه، منه، سدد له، his balance، for him، same warehouse) بالاعتماد على سياق الجلسة.
                • تثبيت سياق الجلسة: إذا طلب المستخدم تثبيت مخزن أو صندوق للجلسة (مثل "ثبت مخزن جدة" أو "اعتمد بنك الراجحي للجلسة") اختر action="MANAGE_ENTITY" مع entityOperation="PIN_SESSION_WAREHOUSE" أو "PIN_SESSION_CASH_BOX" (أو "UNPIN_SESSION_CONTEXT" لإلغاء التثبيت).
                • لغة الرد: ${if (isEnglish) "واجهة التطبيق حالياً باللغة الإنجليزية — اكتب حقل replyMessage باللغة الإنجليزية الواضحة، أو حسب لغة رسالة المستخدم." else "اكتب حقل replyMessage بلغة رسالة المستخدم (العربية افتراضياً، أو الإنجليزية إذا كتب بالإنجليزية)."}

                قدراتك ومهامك:
                1. "SALE_INVOICE": تسجيل فاتورة مبيعات (صنف واحد أو عدة أصناف). حدد warehouseName (الافتراضي: $defaultWarehouseName)، partyName (العميل إن وجد)، isCash (true للنقد، false للآجل أو الدفع الجزئي)، paidAmount (إن كان دفعاً جزئياً)، discount، referenceNumber (رقم المرجع الورقي إن وجد)، ومصفوفة items. إذا ذكر المستخدم صنفاً غير موجود يتم إنشاؤه تلقائياً عند التنفيذ.
                2. "PURCHASE_INVOICE": تسجيل فاتورة مشتريات وتوريد للمخزن (صنف واحد أو عدة أصناف). حدد warehouseName، partyName (المورد إن وجد)، isCash، paidAmount، discount، referenceNumber، ومصفوفة items.
                3. "WAREHOUSE_TRANSFER": تحويل كمية بضاعة من مخزن إلى مخزن آخر. حدد warehouseName (المصدر)، targetWarehouseName (المستلم)، ومصفوفة items (المنتج والكمية).
                4. "ADJUST_STOCK": جرد وتسوية كمية منتج في مخزن معين. حدد warehouseName، items[0].productName، و amount (الكمية الفعلية الجديدة).
                5. "REPORT": توليد أي تقرير احترافي تفصيلي من قاعدة البيانات:
                   - reportType المسموحة: "VOUCHERS" (سندات القبض، الصرف، التحويل، الرصيد الافتتاحي، التسوية، أو سند برقم محدد — ولا تُستخدم لفواتير المبيعات/المشتريات)، "SALES_PURCHASES_DETAILED" (تقرير فواتير المبيعات أو المشتريات أو مبيعات/مشتريات صنف معين خلال فترة أو لعميل/مورد أو لفاتورة/فواتير محددة عبر invoiceNumberFilter)، "INVENTORY_MOVEMENTS" (حركة صنف خلال فترة أو حركة المخزون والمستودعات والوارد والصادر والتحويلات)، "PRODUCT_PARTY_MOVEMENTS" (مقارنة حركة صنف مع العملاء والموردين)، "SMART_ANALYTICS" (التحليل الذكي ومؤشرات الأداء وأعلى الأصناف ربحية ومبيعا وتقييم العملاء والموردين والأصناف الراكدة)، "DAILY"، "PERIOD_SUMMARY"، "PARTY" (كشف حساب)، "PARTIES_TRIAL_BALANCE" (ديون وأرصدة الأطراف)، "CASH" (الصناديق والسيولة)، "EXPENSE_ANALYSIS"، "PROFIT_LOSS"، "INVENTORY"، "AUDIT"، "CUSTOM_LEDGER".
                   - حدد reportStartDate و reportEndDate بصيغة YYYY-MM-DD (أو null إن لم تحدد فترة) و reportDateRangeLabel.
                6. "INVENTORY_QUERY": الاستعلام المباشر عن رصيد صنف معين أو حالة المخازن.
                7. "TRANSACTION": تسجيل عملية مالية عامة (قبض: CUSTOMER_RECEIPT، صرف لمورد: SUPPLIER_PAYMENT، رصيد افتتاحي على عميل: CUSTOMER_NEW_DEBIT، رصيد افتتاحي/التزام لمورد: SUPPLIER_NEW_CREDIT، مصروف: EXPENSE، إيراد: INCOME، تحويل: TRANSFER) مع referenceNumber إن ذكر.
                8. "MANAGE_ENTITY": إدارة وإضافة وتعديل وحذف أي كيان:
                   - entityOperation: "ADD_PARTY", "UPDATE_PARTY", "DELETE_PARTY", "ADD_CASH_BOX", "UPDATE_CASH_BOX", "DELETE_CASH_BOX", "TRANSFER_CASH", "ADD_EXPENSE_CATEGORY", "UPDATE_EXPENSE_CATEGORY", "DELETE_EXPENSE_CATEGORY", "SET_DEFAULT_CURRENCY", "ADD_CURRENCY", "DELETE_TRANSACTION", "ADD_PRODUCT", "UPDATE_PRODUCT", "DELETE_PRODUCT", "ADD_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE"
                9. "MULTI_COMMAND": تفكيك الرسالة إلى أوامر فردية صريحة داخل "subCommands" عند وجود أكثر من عملية.
                10. "QUERY" / "ADVICE" / "QUESTION" / "REMEMBER" / "CHAT" / "AUDIT" / "RECONCILE" / "FINANCIAL_STATEMENTS".

                يجب أن يكون الرد بصيغة JSON حصراً بدون markdown code block بهذا الشكل:
                {
                  "action": "SALE_INVOICE" أو "PURCHASE_INVOICE" أو "WAREHOUSE_TRANSFER" أو "ADJUST_STOCK" أو "INVENTORY_QUERY" أو "TRANSACTION" أو "MANAGE_ENTITY" أو "MULTI_COMMAND" أو "QUERY" أو "QUESTION" أو "CHAT" أو "REMEMBER" أو "ADVICE" أو "REPORT" أو "AUDIT" أو "RECONCILE" أو "FINANCIAL_STATEMENTS",
                  "subCommands": ["الأمر الأول كاملاً مع السياق إن كان MULTI_COMMAND", "الأمر الثاني كاملاً"],
                  "entityOperation": "ADD_PARTY" أو "ADD_PRODUCT" أو "ADD_WAREHOUSE" ... أو null,
                  "transactionType": "CUSTOMER_RECEIPT" أو "SUPPLIER_PAYMENT" أو "CUSTOMER_NEW_DEBIT" أو "SUPPLIER_NEW_CREDIT" أو "EXPENSE" أو "INCOME" أو "TRANSFER" أو "SETTLEMENT" أو "PRODUCT_SALE" أو "PRODUCT_PURCHASE" أو null,
                  "partyName": "اسم العميل أو المورد كاملاً إن وجد",
                  "partyType": "CUSTOMER" أو "SUPPLIER" أو null,
                  "phone": "رقم الهاتف إن وجد",
                  "cashBoxName": "اسم الصندوق أو البنك فقط إذا ذكره المستخدم صراحة أو null",
                  "targetCashBoxName": "اسم الصندوق المحول له إن وجد",
                  "warehouseName": "اسم المخزن فقط إذا ذكره المستخدم صراحة أو null",
                  "targetWarehouseName": "اسم المخزن المستلم للتحويل إن وجد",
                  "warehouseLocation": "موقع/عنوان المخزن أو null",
                  "warehouseManager": "مدير/أمين المخزن أو null",
                  "transactionDate": "YYYY-MM-DD أو null",
                  "referenceNumber": "رقم المرجع الورقي إن وجد أو فارغ",
                  "isCash": true,
                  "paidAmount": null,
                  "discount": 0.0,
                  "hasExplicitQuantityOrAmount": true,
                  "items": [
                    {
                      "productName": "اسم الصنف كاملاً",
                      "quantity": 1.0,
                      "unitPrice": null,
                      "unit": "الوحدة إن ذكرت"
                    }
                  ],
                  "productUnit": "الوحدة عند إضافة منتج",
                  "sku": "كود/باركود الصنف أو null",
                  "minAlertQuantity": null,
                  "costPrice": 0.0,
                  "sellingPrice": 0.0,
                  "initialQuantity": 0.0,
                  "category": "بند المصروف أو تصنيف الصنف",
                  "monthlyBudget": null,
                  "currency": "$defaultCurrencySymbol أو العملة المحددة",
                  "amount": 0.0,
                  "newName": "الاسم الجديد كاملاً عند التعديل أو إضافة منتج أو null",
                  "description": "بيان كامل وواضح دون اختصار",
                  "extraNotes": "الملاحظات الصريحة وأي تفاصيل/خصائص إضافية غير مطابقة لأعمدة الجدول أو null",
                  "reportType": "VOUCHERS" أو "DAILY" أو "PERIOD_SUMMARY" أو "PARTY" أو "PARTIES_TRIAL_BALANCE" أو "CASH" أو "EXPENSE_ANALYSIS" أو "PROFIT_LOSS" أو "SALES_PURCHASES_DETAILED" أو "INVENTORY" أو "INVENTORY_MOVEMENTS" أو "PRODUCT_PARTY_MOVEMENTS" أو "SMART_ANALYTICS" أو "AUDIT" أو "CUSTOM_LEDGER" أو null,
                  "voucherNumber": null,
                  "invoiceNumberFilter": "رقم الفاتورة أو الفواتير (مثل SL-1001,SL-1002) أو null",
                  "tradeDirectionFilter": "SALE" أو "PURCHASE" أو null,
                  "referenceFilter": "رقم المرجع المطلوب البحث عنه أو null",
                  "hasReferenceOnly": false,
                  "searchKeyword": "كلمة البحث في الوصف أو البيان إن وجدت أو null",
                  "reportStartDate": "YYYY-MM-DD أو null",
                  "reportEndDate": "YYYY-MM-DD أو null",
                  "reportDateRangeLabel": "وصف الفترة أو null",
                  "minAmount": null,
                  "maxAmount": null,
                  "sortBy": "NEWEST" أو "OLDEST" أو "HIGHEST" أو "REFERENCE_ASC" أو "REFERENCE_DESC" أو null,
                  "filterLowStockOnly": false,
                  "replyMessage": "رسالتك التفاعلية للمستخدم",
                  "newMemory": null
                }
            """.trimIndent()

            val contentsArray = JSONArray()
            val recentTurns = conversationHistory.takeLast(10)
            for ((msgText, isUserTurn) in recentTurns) {
                if (msgText.isNotBlank()) {
                    contentsArray.put(JSONObject().apply {
                        put("role", if (isUserTurn) "user" else "model")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", msgText) })
                        })
                    })
                }
            }
            contentsArray.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", userInput) })
                })
            })

            val requestJson = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", systemInstructionText) })
                    })
                })
                put("contents", contentsArray)
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", temp)
                })
            }

            val outcome = executeGenerateContentWithFallback(selectedModel, apiKey, requestJson)
            val respBody = (outcome as? GeminiHttpOutcome.Success)?.body ?: return@withContext null
            val jsonRoot = JSONObject(respBody)
            val candidates = jsonRoot.optJSONArray("candidates") ?: return@withContext null
            if (candidates.length() == 0) return@withContext null

            val rawText = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val parsedJson = JSONObject(sanitizeJsonString(rawText))
            val action = parsedJson.optString("action", "TRANSACTION")
            val typeStr = parsedJson.optString("transactionType", "")
            val type = try {
                if (typeStr.isNotBlank() && typeStr != "null") TransactionType.valueOf(typeStr) else null
            } catch (e: Exception) { null }

            val pTypeStr = parsedJson.optString("partyType", "")
            val partyType = try {
                if (pTypeStr.isNotBlank() && pTypeStr != "null") PartyType.valueOf(pTypeStr) else null
            } catch (e: Exception) { null }

            val newMemoryObj = parsedJson.optJSONObject("newMemory")
            val memCategory = newMemoryObj?.optString("category", "GENERAL")?.ifBlank { "GENERAL" }
            val memKey = newMemoryObj?.optString("key", "")?.ifBlank { null }
            val memFact = newMemoryObj?.optString("fact", "")?.ifBlank { null }

            val itemsList = mutableListOf<ParsedInvoiceItem>()
            val itemsJson = parsedJson.optJSONArray("items")
            if (itemsJson != null) {
                for (i in 0 until itemsJson.length()) {
                    val obj = itemsJson.optJSONObject(i) ?: continue
                    val pName = obj.optString("productName", "").trim()
                    if (pName.isNotBlank() && pName != "null") {
                        val unitPrice = if (!obj.isNull("unitPrice")) obj.optDouble("unitPrice") else null
                        itemsList.add(
                            ParsedInvoiceItem(
                                productName = pName,
                                quantity = obj.optDouble("quantity", 1.0).takeIf { it > 0 } ?: 1.0,
                                unitPrice = unitPrice?.takeIf { !it.isNaN() && it >= 0.0 },
                                unit = obj.optString("unit", "").takeIf { it != "null" } ?: ""
                            )
                        )
                    }
                }
            }

            val isCashVal = if (parsedJson.has("isCash") && !parsedJson.isNull("isCash")) {
                parsedJson.optBoolean("isCash", true)
            } else null
            val paidAmtVal = if (parsedJson.has("paidAmount") && !parsedJson.isNull("paidAmount")) {
                parsedJson.optDouble("paidAmount").takeIf { !it.isNaN() }
            } else null

            val geminiDatePair = ArabicDateParser.parseIsoDate(parsedJson.optString("transactionDate", ""))
            val explicitDateInfo = ArabicDateParser.extractDateInfo(userInput).takeIf { it.timestampMillis != null }
            val resolvedDateMillis = explicitDateInfo?.timestampMillis ?: geminiDatePair?.first
            val resolvedDateLabel = explicitDateInfo?.formattedLabel ?: geminiDatePair?.second

            val geminiReportStart = ArabicDateParser.parseIsoDate(parsedJson.optString("reportStartDate", ""))?.first
                ?.let { ArabicDateParser.startOfDayMillis(it) }
            val geminiReportEnd = ArabicDateParser.parseIsoDate(parsedJson.optString("reportEndDate", ""))?.first
                ?.let { ArabicDateParser.endOfDayMillis(it) }
            val localRange = ArabicDateParser.extractDateRange(userInput)
            val resolvedReportStart = localRange.startMillis ?: geminiReportStart
            val resolvedReportEnd = localRange.endMillis ?: geminiReportEnd
            val resolvedReportDateLabel = localRange.label
                ?: parsedJson.optString("reportDateRangeLabel", "").takeIf { it.isNotBlank() && it != "null" }

            val minAmtVal = if (parsedJson.has("minAmount") && !parsedJson.isNull("minAmount")) {
                parsedJson.optDouble("minAmount").takeIf { !it.isNaN() && it >= 0.0 }
            } else null
            val maxAmtVal = if (parsedJson.has("maxAmount") && !parsedJson.isNull("maxAmount")) {
                parsedJson.optDouble("maxAmount").takeIf { !it.isNaN() && it >= 0.0 }
            } else null
            val sortByVal = parsedJson.optString("sortBy", "").takeIf { it.isNotBlank() && it != "null" }
                ?: ReferenceNumberUtils.detectReferenceSortOrder(userInput.lowercase())
            val filterLowStockVal = parsedJson.optBoolean("filterLowStockOnly", false)
            val voucherNumVal = if (parsedJson.has("voucherNumber") && !parsedJson.isNull("voucherNumber")) {
                parsedJson.optLong("voucherNumber").takeIf { it > 0L }
            } else null
            val searchKwVal = parsedJson.optString("searchKeyword", "").takeIf { it.isNotBlank() && it != "null" }
            val refNumberVal = ReferenceNumberUtils.normalizeReference(
                parsedJson.optString("referenceNumber", "").takeIf { it.isNotBlank() && it != "null" }
                    ?: ReferenceNumberUtils.extractReferenceNumber(userInput)
            )
            val refFilterVal = ReferenceNumberUtils.normalizeReference(
                parsedJson.optString("referenceFilter", "").takeIf { it.isNotBlank() && it != "null" }
            ).ifBlank { null }
            val hasRefOnlyVal = parsedJson.optBoolean("hasReferenceOnly", false) ||
                ReferenceNumberUtils.hasReferenceOnlyKeyword(userInput.lowercase()) ||
                refFilterVal != null

            val subCommandsList = mutableListOf<String>()
            val subArr = parsedJson.optJSONArray("subCommands")
            if (subArr != null) {
                for (i in 0 until subArr.length()) {
                    subArr.optString(i)?.trim()?.takeIf { it.isNotBlank() && it != "null" }?.let { subCommandsList.add(it) }
                }
            }

            val isReadOnlyReportAction = action in listOf(
                "REPORT", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE", "INVENTORY_QUERY", "QUERY"
            )
            val normUserInput = AccountingTaxonomy.normalizeForMatching(userInput)
            val rawCashBoxName = parsedJson.optString("cashBoxName", "").takeIf { it.isNotBlank() && it != "null" }
            val isCashBoxExplicit = rawCashBoxName != null && (
                !AccountingTaxonomy.normalizedEquals(rawCashBoxName, defaultCashBoxName, relaxAlPrefix = true) ||
                    normUserInput.contains(AccountingTaxonomy.normalizeForMatching(rawCashBoxName)) ||
                    AccountingTaxonomy.normalizedEquals(userInput, rawCashBoxName, relaxAlPrefix = true)
                )
            val resolvedCashBoxName = if (isReadOnlyReportAction) {
                rawCashBoxName?.takeIf { isCashBoxExplicit }
            } else {
                rawCashBoxName?.takeIf { isCashBoxExplicit } ?: defaultCashBoxName.takeIf { it.isNotBlank() }
            }

            val rawWarehouseName = parsedJson.optString("warehouseName", "").takeIf { it.isNotBlank() && it != "null" }
            val isWarehouseExplicit = rawWarehouseName != null && (
                !AccountingTaxonomy.normalizedEquals(rawWarehouseName, defaultWarehouseName, relaxAlPrefix = true) ||
                    normUserInput.contains(AccountingTaxonomy.normalizeForMatching(rawWarehouseName)) ||
                    AccountingTaxonomy.normalizedEquals(userInput, rawWarehouseName, relaxAlPrefix = true)
                )
            val resolvedWarehouseName = if (isReadOnlyReportAction) {
                rawWarehouseName?.takeIf { isWarehouseExplicit }
            } else {
                rawWarehouseName?.takeIf { isWarehouseExplicit }
            }

            val parsedAmountVal = parsedJson.optDouble("amount", 0.0).takeIf { !it.isNaN() } ?: 0.0
            val hasExplicitQtyOrAmt = if (parsedJson.has("hasExplicitQuantityOrAmount") && !parsedJson.isNull("hasExplicitQuantityOrAmount")) {
                parsedJson.optBoolean("hasExplicitQuantityOrAmount", true)
            } else {
                when (action) {
                    "ADJUST_STOCK", "RECONCILE" -> parsedAmountVal > 0.0 ||
                        Regex("""\d+(?:\.\d+)?""").containsMatchIn(userInput)
                    "WAREHOUSE_TRANSFER" -> itemsList.any { it.quantity > 0.0 }
                    else -> parsedAmountVal > 0.0 || itemsList.isNotEmpty()
                }
            }
            val rawExtraNotes = parsedJson.optString("extraNotes", "").takeIf { it.isNotBlank() && it != "null" }
            val minAlertVal = if (parsedJson.has("minAlertQuantity") && !parsedJson.isNull("minAlertQuantity")) {
                parsedJson.optDouble("minAlertQuantity").takeIf { !it.isNaN() && it >= 0.0 }
            } else null
            val budgetVal = if (parsedJson.has("monthlyBudget") && !parsedJson.isNull("monthlyBudget")) {
                parsedJson.optDouble("monthlyBudget").takeIf { !it.isNaN() && it >= 0.0 }
            } else null

            val rawIntent = ParsedAccountingIntent(
                action = action,
                transactionType = type,
                partyName = BatchSchemaMapper.cleanNonPlaceholder(
                    parsedJson.optString("partyName", "").takeIf { it.isNotBlank() && it != "null" }
                ),
                partyType = partyType,
                partyPhone = parsedJson.optString("phone", "").takeIf { it.isNotBlank() && it != "null" },
                cashBoxName = BatchSchemaMapper.cleanNonPlaceholder(resolvedCashBoxName),
                targetCashBoxName = BatchSchemaMapper.cleanNonPlaceholder(
                    parsedJson.optString("targetCashBoxName", "").takeIf { it.isNotBlank() && it != "null" }
                ),
                category = parsedJson.optString("category", "").takeIf { it.isNotBlank() && it != "null" } ?: "",
                currency = parsedJson.optString("currency", defaultCurrencySymbol).takeIf { it.isNotBlank() && it != "null" } ?: defaultCurrencySymbol,
                amount = parsedAmountVal,
                description = parsedJson.optString("description", "").takeIf { it != "null" } ?: "",
                replyMessage = parsedJson.optString("replyMessage", "تمت معالجة طلبك بنجاح"),
                learnedMemoryCategory = memCategory,
                learnedMemoryKey = memKey,
                learnedMemoryFact = memFact,
                reportType = parsedJson.optString("reportType", "").takeIf { it.isNotBlank() && it != "null" },
                entityOperation = parsedJson.optString("entityOperation", "").takeIf { it.isNotBlank() && it != "null" }?.let { raw ->
                    when (raw.uppercase()) {
                        "ADD_CUSTOMER", "ADD_SUPPLIER" -> "ADD_PARTY"
                        "EDIT_CUSTOMER", "EDIT_SUPPLIER", "EDIT_PARTY", "UPDATE_CUSTOMER", "UPDATE_SUPPLIER" -> "UPDATE_PARTY"
                        "DELETE_CUSTOMER", "DELETE_SUPPLIER" -> "DELETE_PARTY"
                        "ADD_BANK", "ADD_BANK_ACCOUNT", "NEW_BANK" -> "ADD_CASH_BOX"
                        "EDIT_CASH_BOX", "EDIT_BOX" -> "UPDATE_CASH_BOX"
                        "DELETE_BOX", "DELETE_BANK" -> "DELETE_CASH_BOX"
                        "ADD_CATEGORY" -> "ADD_EXPENSE_CATEGORY"
                        "EDIT_CATEGORY", "EDIT_EXPENSE_CATEGORY", "UPDATE_CATEGORY" -> "UPDATE_EXPENSE_CATEGORY"
                        "DELETE_CATEGORY" -> "DELETE_EXPENSE_CATEGORY"
                        "DELETE_LAST_TRANSACTION", "REVERT_TRANSACTION", "CANCEL_TRANSACTION" -> "DELETE_TRANSACTION"
                        "NEW_PRODUCT", "CREATE_PRODUCT" -> "ADD_PRODUCT"
                        "EDIT_PRODUCT" -> "UPDATE_PRODUCT"
                        "NEW_WAREHOUSE", "CREATE_WAREHOUSE" -> "ADD_WAREHOUSE"
                        "EDIT_WAREHOUSE" -> "UPDATE_WAREHOUSE"
                        else -> raw.uppercase()
                    }
                },
                newName = BatchSchemaMapper.cleanNonPlaceholder(
                    parsedJson.optString("newName", "").takeIf { it.isNotBlank() && it != "null" }
                ),
                initialBalance = parsedJson.optDouble("initialBalance", parsedJson.optDouble("amount", 0.0)).takeIf { !it.isNaN() } ?: 0.0,
                warehouseName = BatchSchemaMapper.cleanNonPlaceholder(resolvedWarehouseName),
                targetWarehouseName = BatchSchemaMapper.cleanNonPlaceholder(
                    parsedJson.optString("targetWarehouseName", "").takeIf { it.isNotBlank() && it != "null" }
                ),
                productItems = itemsList.filter { !BatchSchemaMapper.isPlaceholderOrBlank(it.productName) },
                isCash = isCashVal,
                paidAmount = paidAmtVal,
                discount = parsedJson.optDouble("discount", 0.0).takeIf { !it.isNaN() && it >= 0.0 } ?: 0.0,
                productUnit = parsedJson.optString("productUnit", "").takeIf { it.isNotBlank() && it != "null" },
                costPrice = if (parsedJson.has("costPrice") && !parsedJson.isNull("costPrice")) parsedJson.optDouble("costPrice").takeIf { !it.isNaN() } else null,
                sellingPrice = if (parsedJson.has("sellingPrice") && !parsedJson.isNull("sellingPrice")) parsedJson.optDouble("sellingPrice").takeIf { !it.isNaN() } else null,
                initialQuantity = parsedJson.optDouble("initialQuantity", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                transactionDateMillis = resolvedDateMillis,
                transactionDateLabel = resolvedDateLabel,
                subCommands = subCommandsList,
                reportStartDateMillis = resolvedReportStart,
                reportEndDateMillis = resolvedReportEnd,
                reportDateRangeLabel = resolvedReportDateLabel,
                minAmount = minAmtVal,
                maxAmount = maxAmtVal,
                sortBy = sortByVal,
                filterLowStockOnly = filterLowStockVal,
                filterPartyTypeOnly = partyType,
                voucherNumberFilter = voucherNumVal,
                searchKeyword = searchKwVal,
                referenceNumber = refNumberVal,
                referenceFilter = refFilterVal,
                hasReferenceOnly = hasRefOnlyVal,
                invoiceNumberFilter = parsedJson.optString("invoiceNumberFilter", "").takeIf { it.isNotBlank() && it != "null" }
                    ?: AccountingTaxonomy.extractInvoiceNumbers(userInput),
                tradeDirectionFilter = parsedJson.optString("tradeDirectionFilter", "").takeIf { it.isNotBlank() && it != "null" }?.uppercase()
                    ?: AccountingTaxonomy.detectTradeDirection(userInput),
                isCashBoxExplicit = isCashBoxExplicit,
                isWarehouseExplicit = isWarehouseExplicit,
                productSku = parsedJson.optString("sku", "").takeIf { it.isNotBlank() && it != "null" },
                minAlertQuantity = minAlertVal,
                warehouseLocation = parsedJson.optString("warehouseLocation", "").takeIf { it.isNotBlank() && it != "null" },
                warehouseManager = parsedJson.optString("warehouseManager", "").takeIf { it.isNotBlank() && it != "null" },
                monthlyBudget = budgetVal,
                extraNotes = rawExtraNotes,
                hasExplicitQuantityOrAmount = hasExplicitQtyOrAmt
            )
            BatchSchemaMapper.enrichAndInspect(
                intent = rawIntent,
                rawText = userInput,
                defaultCashBoxName = defaultCashBoxName,
                defaultWarehouseName = defaultWarehouseName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                explicitExtraNotes = rawExtraNotes
            ).enrichedIntent
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank() || trimmedKey == "MY_GEMINI_API_KEY") {
            return@withContext Result.failure(Exception("مفتاح API غير صالح أو فارغ. يرجى إدخال مفتاح تم إنشاؤه من Google AI Studio."))
        }

        try {
            val testPrompt = "Test accounting model connection. Reply with a short JSON: {\"status\":\"ok\"}"
            val requestJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", testPrompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 50)
                })
            }

            val start = System.currentTimeMillis()
            val outcome = executeGenerateContentWithFallback(model, trimmedKey, requestJson)
            val latency = System.currentTimeMillis() - start

            return@withContext when (outcome) {
                is GeminiHttpOutcome.Success -> {
                    val effective = outcome.modelUsed
                    if (effective == model.trim()) {
                        Result.success("تم الاتصال بنجاح بنموذج $effective خلال ${latency}ms ✓")
                    } else {
                        Result.success("تم الاتصال بنجاح خلال ${latency}ms ✓ (النموذج الفعلي: $effective)")
                    }
                }
                is GeminiHttpOutcome.Failure -> Result.failure(Exception(outcome.message))
            }
        } catch (e: Exception) {
            Result.failure(Exception("فشل الاتصال: ${e.localizedMessage}"))
        }
    }

    suspend fun transcribeAudioBytes(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        customApiKey: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val apiKey = customApiKey?.ifBlank { null }
            ?: preferencesManager?.getEffectiveApiKey()
            ?: BuildConfig.GEMINI_API_KEY

        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext null
        }

        try {
            val base64Audio = android.util.Base64.encodeToString(audioBytes, android.util.Base64.NO_WRAP)
            val requestJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("inlineData", JSONObject().apply {
                                    put("mimeType", mimeType)
                                    put("data", base64Audio)
                                })
                            })
                            put(JSONObject().apply {
                                put("text", "Listen carefully to this voice recording in Arabic or English. Transcribe the exact spoken words accurately into text. Reply with ONLY the transcribed text, without any conversational preamble or markdown formatting.")
                            })
                        })
                    })
                })
            }

            val model = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL
            val outcome = executeGenerateContentWithFallback(model, apiKey, requestJson)
            val respBody = (outcome as? GeminiHttpOutcome.Success)?.body ?: return@withContext null
            val jsonResp = JSONObject(respBody)
            val candidates = jsonResp.optJSONArray("candidates") ?: return@withContext null
            val candidate = candidates.optJSONObject(0) ?: return@withContext null
            val content = candidate.optJSONObject("content") ?: return@withContext null
            val parts = content.optJSONArray("parts") ?: return@withContext null
            val textPart = parts.optJSONObject(0) ?: return@withContext null
            textPart.optString("text", "").trim().takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun preprocessAndStructureBatchPrompt(
        userPrompt: String,
        existingParties: List<String>,
        existingCashBoxes: List<String>,
        availableExpenseCategories: List<String>,
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultCurrencySymbol: String = "ر.ي",
        existingProducts: List<String> = emptyList(),
        existingWarehouses: List<String> = emptyList(),
        customApiKey: String? = null
    ): Pair<String, List<String>>? = withContext(Dispatchers.IO) {
        val apiKey = customApiKey?.ifBlank { null }
            ?: preferencesManager?.getEffectiveApiKey()
            ?: BuildConfig.GEMINI_API_KEY

        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext null
        }

        val selectedModel = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL

        try {
            val categoriesStr = if (availableExpenseCategories.isNotEmpty()) availableExpenseCategories.joinToString(", ") else "عام"
            val partiesStr = if (existingParties.isNotEmpty()) existingParties.joinToString(", ") else "عميل عام"
            val boxesStr = if (existingCashBoxes.isNotEmpty()) existingCashBoxes.joinToString(", ") else defaultCashBoxName
            val productsStr = if (existingProducts.isNotEmpty()) existingProducts.joinToString(", ") else "أصناف عامة"
            val warehousesStr = if (existingWarehouses.isNotEmpty()) existingWarehouses.joinToString(", ") else "المخزن الرئيسي"

            val todayIso = ArabicDateParser.formatIsoDate(System.currentTimeMillis())
            val systemInstructionText = """
                أنت "مساعد محاسب AI" المطور الخبير بتفكيك وتحليل حزم التوجيهات والأوامر المحاسبية والجردية وأوامر المبيعات والمشتريات والمخازن.
                يقوم المستخدم بتقديم "توجيه عام أو حزمة أوامر" قد تحتوي على تعليمات وقواعد عامة أو جداول مبيعات ومشتريات ومخازن.

                سياق النظام الحالي:
                • تاريخ الجهاز اليوم: $todayIso
                • الصناديق والخزائن: $boxesStr (الصندوق الافتراضي: $defaultCashBoxName)
                • المخازن والمستودعات: $warehousesStr
                • الأصناف والمنتجات: $productsStr
                • الأطراف (العملاء والموردين): $partiesStr
                • التصنيفات والبنود: $categoriesStr
                • العملة الافتراضية: $defaultCurrencySymbol

                مهامك المطلوبة بدقة (دون قص أو هلوسة):
                1. قراءة وفهم الإدخال كاملاً (بالعربية أو الإنجليزية) وسياق توجيهات المستخدم والكتل المتعددة وتفاصيل القواعد التي حددها.
                2. الحفاظ التام والكامل على أسماء العملاء والموردين والأصناف والأرقام والتواريخ كما وردت حرفياً (مثل "العميل 1" و "27-8-2026") دون حذف أو اختصار أو تقطيع، وتجاهل صفوف الفواصل الشكلية في جداول Markdown مثل |---|---|.
                3. تطبيق كافة التعليمات والقواعد والتقسيمات الصريحة أو الضمنية على كل كتلة/عملية (مثل تبديل المخزن أو الصندوق أو العميل من كتلة لأخرى، مع بقاء المصروفات النثرية مستقلة عن العميل الموروث).
                4. إعادة ترتيب وتفكيك كافة العمليات الناتجة إلى "قائمة أوامر فردية صريحة وواضحة" متضمنة تواريخها وأرقام مراجعها المذكورة إن وجدت.
                5. إذا اشترط المستخدم تقسيم مبلغ أو عملية بين شخصين أو أكثر، قم بتوليد أمر فردي صريح لكل طرف بمبلغه المخصص.

                يجب أن يكون المخرج حصراً كائن JSON بدون أي أسور أو كود خارجي بهذا الشكل:
                {
                  "directivesSummary": "شرح ودود ومختصر يوضح كيف فهمت توجيه المستخدم والقواعد التي طبقتها على الأوامر",
                  "commands": [
                    "الأمر الأول الصريح والمكتمل بعد المعالجة والتنسيق",
                    "الأمر الثاني الصريح والمكتمل بعد المعالجة والتنسيق"
                  ]
                }
            """.trimIndent()

            val contentsArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", userPrompt) })
                    })
                })
            }

            val requestJson = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", systemInstructionText) })
                    })
                })
                put("contents", contentsArray)
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.1)
                })
            }

            val outcome = executeGenerateContentWithFallback(selectedModel, apiKey, requestJson)
            val respBody = (outcome as? GeminiHttpOutcome.Success)?.body ?: return@withContext null

            val jsonRoot = JSONObject(respBody)
            val candidates = jsonRoot.optJSONArray("candidates") ?: return@withContext null
            if (candidates.length() == 0) return@withContext null

            val candidate = candidates.getJSONObject(0)
            val parts = candidate.getJSONObject("content").getJSONArray("parts")
            val rawText = parts.getJSONObject(0).getString("text")

            val parsedJson = JSONObject(sanitizeJsonString(rawText))
            val summary = parsedJson.optString("directivesSummary", "تمت معالجة وتفكيك التوجيهات بنجاح")
            val commandsArray = parsedJson.optJSONArray("commands") ?: JSONArray()
            val commandList = mutableListOf<String>()
            for (i in 0 until commandsArray.length()) {
                val cmd = commandsArray.optString(i, "").trim()
                if (cmd.isNotBlank()) {
                    commandList.add(cmd)
                }
            }

            if (commandList.isNotEmpty()) {
                Pair(summary, commandList)
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
