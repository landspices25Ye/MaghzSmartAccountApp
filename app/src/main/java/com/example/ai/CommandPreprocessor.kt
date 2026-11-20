package com.example.ai

import com.example.BuildConfig
import com.example.data.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AtomizedCommand(
    val id: String = UUID.randomUUID().toString(),
    val commandText: String,                      // النص الصريح المستقل المكتمل للأمر
    val originalSegment: String? = null,          // الجزء الأصلي إن وجد
    val estimatedAction: String = "TRANSACTION",  // "TRANSACTION", "MANAGE_ENTITY", "RECONCILE", "AUDIT"
    val inferredType: TransactionType? = null,
    val amount: Double = 0.0,
    val partyName: String? = null,
    val cashBoxName: String? = null,
    val category: String? = null,
    val note: String? = null
)

data class PreprocessedCommandsResult(
    val rawPrompt: String,
    val userIntentSummary: String,               // ملخص نية المستخدم وفهمه كاملاً
    val globalDirectives: List<String> = emptyList(), // القواعد العامة المستخرجة (مثل: "تقسيم مناصفة بين محمد وعلي")
    val atomizedCommands: List<AtomizedCommand>,  // الأوامر الفردية المستقلة القابلة للتنفيذ
    val isProcessedByAi: Boolean = true
)

class CommandPreprocessor(
    private val preferencesManager: AiPreferencesManager? = null
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    /**
     * Analyzes full user prompt text using Gemini API, understands global intent and context,
     * rephrases & applies rules if necessary, and splits it into explicit, atomized, executable actions.
     */
    suspend fun processPrompt(
        userPrompt: String,
        existingParties: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList(),
        availableExpenseCategories: List<String> = emptyList(),
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultCurrencySymbol: String = "ر.س"
    ): PreprocessedCommandsResult = withContext(Dispatchers.IO) {
        val trimmedPrompt = userPrompt.trim()
        if (trimmedPrompt.isBlank()) {
            return@withContext PreprocessedCommandsResult(
                rawPrompt = userPrompt,
                userIntentSummary = "لم يتم تقديم نص للمعالجة",
                atomizedCommands = emptyList(),
                isProcessedByAi = false
            )
        }

        val apiKey = preferencesManager?.getEffectiveApiKey() ?: BuildConfig.GEMINI_API_KEY

        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext processLocally(trimmedPrompt, defaultCashBoxName)
        }

        val selectedModel = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL

        try {
            val categoriesStr = if (availableExpenseCategories.isNotEmpty()) availableExpenseCategories.joinToString(", ") else "إيجار, فواتير, بنزين, رواتب, صيانة, ضيافة, مشتريات, نثرية"
            val partiesStr = if (existingParties.isNotEmpty()) existingParties.joinToString(", ") else "عميل, مورد"
            val boxesStr = if (existingCashBoxes.isNotEmpty()) existingCashBoxes.joinToString(", ") else defaultCashBoxName

            val systemInstructionText = """
                أنت "محلل ومنظم الأوامر المحاسبية والجردية الذكي" (CommandPreprocessor) الخبير بتفكيك وتأطير مدخلات المستخدم المعقدة والجداول والبرومبتات الشاملة.

                المهمة المطلوبة:
                1. تحليل نص المستخدم المدخل كاملاً بصفته توجيهاً شاملاً (Prompt) لفهم نية المستخدم العامة (Overarching User Intent) وكافة القواعد والتوجيهات السياقية والجداول المرفقة (مثل: إضافة قائمة عملاء/موردين من جدول، تقسيم المبالغ مناصفة أو بنسب، تحديد صندوق أو بنك معين لكافة العمليات، تحويل العملات، تفكيك شراء/بيع منتجات متعددة، إلخ).
                2. قراءة الجداول والنصوص ذات الترويسات (Tabular Inputs):
                   • إذا أدخل المستخدم نصاً يحتوي على ترويسة أو جدول أو أسطر تسبقها كلمة مثل 'ضيف العملاء التاليين مع ارصدتهم:' ومتبوعة بجدول أو صفوف، اقرأ النص كاملاً كتوجيه واحد مترابط.
                   • استخرج نية التوجيه (مثال: إضافة عميل، تسجيل مبيعات، تسديد ديون).
                   • تجاهل أسطر ترويسة العناوين مثل (اسم العميل | الرصيد | التاريخ).
                   • لكل صف بيانات في الجدول، قم بتشديد وصياغة "أمر ذرّي مستقل ومكتمل الشروط" (Atomized Executable Command) يتضمن الإجراء الصريح والاسم والمبلغ والبيان الكامل بعد تطبيق التوجيه.
                3. تفكيك وتقسيم الإدخال الكامل إلى قائمة من "الأوامر الفردية الذرية الصريحة والمستقلة" (Atomized Executable Actions).
                4. يجب أن يكون كل أمر فردي (Atomized Command) عبارة عن سطر نصي صريح ومكتمل بالكامل، مثال:
                   - لصف جدول عملاء: "أضف عميل جديد باسم العميل 1 برصيد 56644"
                   - لصف مبيعات: "قبضت 500 ريال من العميل محمد علي نقد مبيعات"
                   - لتقسيم مبالغ: "قبضت 250 ريال من العميل محمد" و "قبضت 250 ريال من العميل علي"

                بيانات السياق المتاحة في النظام:
                - الصناديق والخزائن المتاحة: $boxesStr (الافتراضي: $defaultCashBoxName)
                - الأطراف المسجلة: $partiesStr
                - بنود المصروفات المعتمدة: $categoriesStr
                - العملة الافتراضية: $defaultCurrencySymbol

                صيغة الرد المطلوبة حصراً (كائن JSON بدون أي markdown أو رموز خارجية):
                {
                  "userIntentSummary": "ملخص واضح وودود لنية المستخدم العامة وكيف تم تفكيك المعطيات والجداول وإعادة صياغة الأوامر الذرية",
                  "globalDirectives": [
                    "التوجيه أو القاعدة الأولى المستخرجة",
                    "التوجيه أو القاعدة الثانية المستخرجة"
                  ],
                  "atomizedCommands": [
                    {
                      "commandText": "النص الصريح والمكتمل للأمر الذري الأول بعد المعالجة وتطبيق القواعد",
                      "estimatedAction": "TRANSACTION" أو "MANAGE_ENTITY" أو "RECONCILE" أو "AUDIT",
                      "inferredType": "CUSTOMER_RECEIPT" أو "SUPPLIER_PAYMENT" أو "EXPENSE" أو "INCOME" أو "CUSTOMER_NEW_DEBIT" أو "SUPPLIER_NEW_CREDIT" أو "TRANSFER" أو null,
                      "amount": 0.0,
                      "partyName": "اسم الطرف إن وجد",
                      "cashBoxName": "اسم الصندوق إن وجد",
                      "category": "البند أو التصنيف إن وجد",
                      "note": "ملاحظة أو بيان مختصر"
                    }
                  ]
                }
            """.trimIndent()

            val contentsArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", trimmedPrompt) })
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

            val requestBody = requestJson.toString().toRequestBody("application/json".toMediaType())
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$selectedModel:generateContent?key=$apiKey"

            val request = Request.Builder().url(url).post(requestBody).build()
            val response = client.newCall(request).execute()

            if (!response.isSuccessful) {
                return@withContext processLocally(trimmedPrompt, defaultCashBoxName)
            }

            val respBody = response.body?.string() ?: return@withContext processLocally(trimmedPrompt, defaultCashBoxName)
            val jsonRoot = JSONObject(respBody)
            val candidates = jsonRoot.optJSONArray("candidates") ?: return@withContext processLocally(trimmedPrompt, defaultCashBoxName)
            if (candidates.length() == 0) return@withContext processLocally(trimmedPrompt, defaultCashBoxName)

            val candidate = candidates.getJSONObject(0)
            val parts = candidate.getJSONObject("content").getJSONArray("parts")
            val rawText = parts.getJSONObject(0).getString("text")

            val parsedJson = JSONObject(rawText)
            val intentSummary = parsedJson.optString("userIntentSummary", "تم تحليل النص وتفكيك الأوامر بنجاح")

            val globalDirectivesArray = parsedJson.optJSONArray("globalDirectives") ?: JSONArray()
            val globalDirectives = mutableListOf<String>()
            for (i in 0 until globalDirectivesArray.length()) {
                globalDirectives.add(globalDirectivesArray.getString(i))
            }

            val commandsArray = parsedJson.optJSONArray("atomizedCommands") ?: JSONArray()
            val atomizedList = mutableListOf<AtomizedCommand>()

            for (i in 0 until commandsArray.length()) {
                val itemObj = commandsArray.getJSONObject(i)
                val cmdText = itemObj.optString("commandText", "").trim()
                if (cmdText.isNotBlank()) {
                    val action = itemObj.optString("estimatedAction", "TRANSACTION")
                    val typeStr = itemObj.optString("inferredType", "")
                    val txType = try {
                        if (typeStr.isNotBlank() && typeStr != "null") TransactionType.valueOf(typeStr) else null
                    } catch (e: Exception) { null }

                    atomizedList.add(
                        AtomizedCommand(
                            commandText = cmdText,
                            estimatedAction = action,
                            inferredType = txType,
                            amount = itemObj.optDouble("amount", 0.0),
                            partyName = itemObj.optString("partyName", "").takeIf { it.isNotBlank() && it != "null" },
                            cashBoxName = itemObj.optString("cashBoxName", "").takeIf { it.isNotBlank() && it != "null" },
                            category = itemObj.optString("category", "").takeIf { it.isNotBlank() && it != "null" },
                            note = itemObj.optString("note", "").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            }

            if (atomizedList.isNotEmpty()) {
                PreprocessedCommandsResult(
                    rawPrompt = userPrompt,
                    userIntentSummary = intentSummary,
                    globalDirectives = globalDirectives,
                    atomizedCommands = atomizedList,
                    isProcessedByAi = true
                )
            } else {
                processLocally(trimmedPrompt, defaultCashBoxName)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            processLocally(trimmedPrompt, defaultCashBoxName)
        }
    }

    /**
     * Fallback local preprocessor that splits prompt text by lines/semicolons and applies smart local directives.
     */
    private fun processLocally(prompt: String, defaultCashBoxName: String): PreprocessedCommandsResult {
        val (summary, commands) = com.example.domain.BatchCommandsEngine.preprocessLocalPromptDirectives(prompt, defaultCashBoxName)
        val atomized = commands.map { cmd ->
            val intent = LocalAccountingNLP.parse(cmd, defaultCashBoxName = defaultCashBoxName)
            AtomizedCommand(
                commandText = cmd,
                estimatedAction = intent.action,
                inferredType = intent.transactionType,
                amount = intent.amount,
                partyName = intent.partyName,
                cashBoxName = intent.cashBoxName,
                category = intent.category,
                note = intent.description
            )
        }

        return PreprocessedCommandsResult(
            rawPrompt = prompt,
            userIntentSummary = summary,
            globalDirectives = listOf("تم المعالجة والتفكيك الذكي محلياً"),
            atomizedCommands = atomized,
            isProcessedByAi = false
        )
    }
}
