package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

enum class ChatReportKind(val titleAr: String) {
    EXECUTIVE_DAILY("ملخص اليوم التنفيذي"),
    PERIOD_SUMMARY("التقرير المالي الدوري"),
    PARTY_STATEMENT("كشف حساب طرف"),
    PARTIES_TRIAL_BALANCE("تقرير الديون وأرصدة الأطراف"),
    CASHBOX_STATEMENT("تقرير الصناديق والسيولة النقدية"),
    EXPENSE_ANALYSIS("تحليل المصروفات والميزانيات"),
    PROFIT_AND_LOSS("قائمة الأرباح والخسائر والمبيعات"),
    SALES_PURCHASES_DETAILED("تقرير المبيعات والمشتريات التفصيلي"),
    INVENTORY_VALUATION("تقرير جرد وتقييم المخزون"),
    INVENTORY_MOVEMENTS("تقرير حركة المخزون والمستودعات"),
    PRODUCT_PARTY_MOVEMENTS("تقرير حركة الأصناف مع العملاء والموردين"),
    TRIAL_BALANCE_AUDIT("ميزان المراجعة والتدقيق المالي"),
    VOUCHERS_REPORT("تقرير وسجل السندات"),
    SMART_ANALYTICS("التحليل المالي والتجاري الذكي"),
    CUSTOM_LEDGER("تقرير قيود وعمليات مخصص");

    companion object {
        fun fromName(raw: String?): ChatReportKind {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM_LEDGER
        }
    }
}

enum class ReportMetricTone {
    PRIMARY, INCOME, EXPENSE, INFO, WARNING;

    companion object {
        fun fromName(raw: String?): ReportMetricTone {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PRIMARY
        }
    }
}

data class ChatReportKpi(
    val label: String,
    val value: String,
    val subtitle: String? = null,
    val tone: ReportMetricTone = ReportMetricTone.PRIMARY
)

data class ChatReportBreakdownItem(
    val label: String,
    val amountFormatted: String,
    val amountValue: Double,
    val count: Int,
    val sharePercent: Double,
    val budgetLimitFormatted: String? = null,
    val budgetUsagePercent: Double? = null,
    val isWarning: Boolean = false
)

data class ChatReportTableRow(
    val cells: List<String>,
    val transactionId: Long? = null,
    val tone: ReportMetricTone = ReportMetricTone.PRIMARY
)

data class ChatReportCashBoxPoint(
    val name: String,
    val balance: Double,
    val inflow: Double,
    val outflow: Double,
    val isDefault: Boolean = false
)

data class ChatReportDebtPoint(
    val name: String,
    val partyRole: String,
    val netBalance: Double,
    val debitTotal: Double,
    val creditTotal: Double,
    val isReceivable: Boolean
)

data class ChatReportVisualSeriesPoint(
    val label: String,
    val primaryValue: Double,
    val secondaryValue: Double = 0.0,
    val category: String = ""
)

data class ChatReportPayload(
    val kind: ChatReportKind,
    val title: String,
    val subtitle: String,
    val dateRangeLabel: String,
    val generatedAtMillis: Long = System.currentTimeMillis(),
    val currencySymbol: String = "ر.ي",
    val kpis: List<ChatReportKpi> = emptyList(),
    val highlights: List<String> = emptyList(),
    val breakdownTitle: String? = null,
    val breakdown: List<ChatReportBreakdownItem> = emptyList(),
    val columns: List<String> = emptyList(),
    val rows: List<ChatReportTableRow> = emptyList(),
    val totalsRow: List<String> = emptyList(),
    val totalRowCount: Int = rows.size,
    val partyId: Long? = null,
    val partyName: String? = null,
    val cashBoxId: Long? = null,
    val cashBoxName: String? = null,
    val warehouseName: String? = null,
    val categoryFilter: String? = null,
    val startTimestamp: Long? = null,
    val endTimestamp: Long? = null,
    val minAmount: Double? = null,
    val maxAmount: Double? = null,
    val totalIn: Double = 0.0,
    val totalOut: Double = 0.0,
    val netBalance: Double = 0.0,
    val txTypeNames: List<String> = emptyList(),
    val cashBoxAnalytics: List<ChatReportCashBoxPoint> = emptyList(),
    val debtAnalytics: List<ChatReportDebtPoint> = emptyList(),
    val totalReceivables: Double = 0.0,
    val totalPayables: Double = 0.0,
    val productName: String? = null,
    val visualSeriesTitle: String? = null,
    val visualPrimaryLabel: String = "الوارد / المبيعات",
    val visualSecondaryLabel: String = "الصادر / المشتريات",
    val visualUnitLabel: String = "",
    val visualSeries: List<ChatReportVisualSeriesPoint> = emptyList(),
    val searchKeyword: String? = null,
    val referenceFilter: String? = null,
    val hasReferenceOnly: Boolean = false,
    val sortBy: String? = null,
    val invoiceNumberFilter: String? = null
) {
    fun toJsonString(): String {
        val root = JSONObject()
        root.put("kind", kind.name)
        root.put("title", title)
        root.put("subtitle", subtitle)
        root.put("dateRangeLabel", dateRangeLabel)
        root.put("generatedAtMillis", generatedAtMillis)
        root.put("currencySymbol", currencySymbol)
        root.put("totalRowCount", totalRowCount)
        partyId?.let { root.put("partyId", it) }
        partyName?.let { root.put("partyName", it) }
        cashBoxId?.let { root.put("cashBoxId", it) }
        cashBoxName?.let { root.put("cashBoxName", it) }
        warehouseName?.let { root.put("warehouseName", it) }
        categoryFilter?.let { root.put("categoryFilter", it) }
        startTimestamp?.let { root.put("startTimestamp", it) }
        endTimestamp?.let { root.put("endTimestamp", it) }
        minAmount?.let { root.put("minAmount", it) }
        maxAmount?.let { root.put("maxAmount", it) }
        root.put("totalIn", totalIn)
        root.put("totalOut", totalOut)
        root.put("netBalance", netBalance)
        breakdownTitle?.let { root.put("breakdownTitle", it) }

        root.put("kpis", JSONArray().apply {
            kpis.forEach { kpi ->
                put(JSONObject().apply {
                    put("label", kpi.label)
                    put("value", kpi.value)
                    kpi.subtitle?.let { put("subtitle", it) }
                    put("tone", kpi.tone.name)
                })
            }
        })

        root.put("highlights", JSONArray().apply {
            highlights.forEach { put(it) }
        })

        root.put("breakdown", JSONArray().apply {
            breakdown.forEach { b ->
                put(JSONObject().apply {
                    put("label", b.label)
                    put("amountFormatted", b.amountFormatted)
                    put("amountValue", b.amountValue)
                    put("count", b.count)
                    put("sharePercent", b.sharePercent)
                    b.budgetLimitFormatted?.let { put("budgetLimitFormatted", it) }
                    b.budgetUsagePercent?.let { put("budgetUsagePercent", it) }
                    put("isWarning", b.isWarning)
                })
            }
        })

        root.put("columns", JSONArray().apply {
            columns.forEach { put(it) }
        })

        root.put("rows", JSONArray().apply {
            rows.forEach { row ->
                put(JSONObject().apply {
                    put("cells", JSONArray().apply { row.cells.forEach { put(it) } })
                    row.transactionId?.let { put("transactionId", it) }
                    put("tone", row.tone.name)
                })
            }
        })

        root.put("totalsRow", JSONArray().apply {
            totalsRow.forEach { put(it) }
        })

        root.put("txTypeNames", JSONArray().apply {
            txTypeNames.forEach { put(it) }
        })

        root.put("totalReceivables", totalReceivables)
        root.put("totalPayables", totalPayables)
        productName?.let { root.put("productName", it) }
        visualSeriesTitle?.let { root.put("visualSeriesTitle", it) }
        root.put("visualPrimaryLabel", visualPrimaryLabel)
        root.put("visualSecondaryLabel", visualSecondaryLabel)
        root.put("visualUnitLabel", visualUnitLabel)

        root.put("cashBoxAnalytics", JSONArray().apply {
            cashBoxAnalytics.forEach { cb ->
                put(JSONObject().apply {
                    put("name", cb.name)
                    put("balance", cb.balance)
                    put("inflow", cb.inflow)
                    put("outflow", cb.outflow)
                    put("isDefault", cb.isDefault)
                })
            }
        })

        root.put("debtAnalytics", JSONArray().apply {
            debtAnalytics.forEach { d ->
                put(JSONObject().apply {
                    put("name", d.name)
                    put("partyRole", d.partyRole)
                    put("netBalance", d.netBalance)
                    put("debitTotal", d.debitTotal)
                    put("creditTotal", d.creditTotal)
                    put("isReceivable", d.isReceivable)
                })
            }
        })

        root.put("visualSeries", JSONArray().apply {
            visualSeries.forEach { v ->
                put(JSONObject().apply {
                    put("label", v.label)
                    put("primaryValue", v.primaryValue)
                    put("secondaryValue", v.secondaryValue)
                    put("category", v.category)
                })
            }
        })
        searchKeyword?.let { root.put("searchKeyword", it) }
        referenceFilter?.let { root.put("referenceFilter", it) }
        if (hasReferenceOnly) root.put("hasReferenceOnly", true)
        sortBy?.let { root.put("sortBy", it) }
        invoiceNumberFilter?.let { root.put("invoiceNumberFilter", it) }

        return root.toString()
    }

    companion object {
        const val ACTION_PREFIX = "REPORT_JSON:"

        fun fromJsonString(jsonStr: String): ChatReportPayload? {
            return try {
                val root = JSONObject(jsonStr)
                val kpis = mutableListOf<ChatReportKpi>()
                root.optJSONArray("kpis")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        kpis.add(
                            ChatReportKpi(
                                label = obj.optString("label"),
                                value = obj.optString("value"),
                                subtitle = obj.optString("subtitle").takeIf { it.isNotBlank() },
                                tone = ReportMetricTone.fromName(obj.optString("tone"))
                            )
                        )
                    }
                }

                val highlights = mutableListOf<String>()
                root.optJSONArray("highlights")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optString(i)?.takeIf { it.isNotBlank() }?.let { highlights.add(it) }
                    }
                }

                val breakdown = mutableListOf<ChatReportBreakdownItem>()
                root.optJSONArray("breakdown")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val budgetPct = if (obj.has("budgetUsagePercent") && !obj.isNull("budgetUsagePercent")) {
                            obj.optDouble("budgetUsagePercent").takeIf { !it.isNaN() }
                        } else null
                        breakdown.add(
                            ChatReportBreakdownItem(
                                label = obj.optString("label"),
                                amountFormatted = obj.optString("amountFormatted"),
                                amountValue = obj.optDouble("amountValue", 0.0),
                                count = obj.optInt("count", 0),
                                sharePercent = obj.optDouble("sharePercent", 0.0),
                                budgetLimitFormatted = obj.optString("budgetLimitFormatted").takeIf { it.isNotBlank() },
                                budgetUsagePercent = budgetPct,
                                isWarning = obj.optBoolean("isWarning", false)
                            )
                        )
                    }
                }

                val columns = mutableListOf<String>()
                root.optJSONArray("columns")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        columns.add(arr.optString(i))
                    }
                }

                val rows = mutableListOf<ChatReportTableRow>()
                root.optJSONArray("rows")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val cells = mutableListOf<String>()
                        obj.optJSONArray("cells")?.let { cArr ->
                            for (j in 0 until cArr.length()) {
                                cells.add(cArr.optString(j))
                            }
                        }
                        val txId = if (obj.has("transactionId") && !obj.isNull("transactionId")) {
                            obj.optLong("transactionId").takeIf { it > 0L }
                        } else null
                        rows.add(
                            ChatReportTableRow(
                                cells = cells,
                                transactionId = txId,
                                tone = ReportMetricTone.fromName(obj.optString("tone"))
                            )
                        )
                    }
                }

                val totalsRow = mutableListOf<String>()
                root.optJSONArray("totalsRow")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        totalsRow.add(arr.optString(i))
                    }
                }

                val txTypeNames = mutableListOf<String>()
                root.optJSONArray("txTypeNames")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optString(i)?.takeIf { it.isNotBlank() }?.let { txTypeNames.add(it) }
                    }
                }

                val cashBoxAnalytics = mutableListOf<ChatReportCashBoxPoint>()
                root.optJSONArray("cashBoxAnalytics")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        cashBoxAnalytics.add(
                            ChatReportCashBoxPoint(
                                name = obj.optString("name"),
                                balance = obj.optDouble("balance", 0.0),
                                inflow = obj.optDouble("inflow", 0.0),
                                outflow = obj.optDouble("outflow", 0.0),
                                isDefault = obj.optBoolean("isDefault", false)
                            )
                        )
                    }
                }

                val debtAnalytics = mutableListOf<ChatReportDebtPoint>()
                root.optJSONArray("debtAnalytics")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        debtAnalytics.add(
                            ChatReportDebtPoint(
                                name = obj.optString("name"),
                                partyRole = obj.optString("partyRole"),
                                netBalance = obj.optDouble("netBalance", 0.0),
                                debitTotal = obj.optDouble("debitTotal", 0.0),
                                creditTotal = obj.optDouble("creditTotal", 0.0),
                                isReceivable = obj.optBoolean("isReceivable", true)
                            )
                        )
                    }
                }

                val visualSeries = mutableListOf<ChatReportVisualSeriesPoint>()
                root.optJSONArray("visualSeries")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        visualSeries.add(
                            ChatReportVisualSeriesPoint(
                                label = obj.optString("label"),
                                primaryValue = obj.optDouble("primaryValue", 0.0),
                                secondaryValue = obj.optDouble("secondaryValue", 0.0),
                                category = obj.optString("category")
                            )
                        )
                    }
                }

                ChatReportPayload(
                    kind = ChatReportKind.fromName(root.optString("kind")),
                    title = root.optString("title"),
                    subtitle = root.optString("subtitle"),
                    dateRangeLabel = root.optString("dateRangeLabel"),
                    generatedAtMillis = root.optLong("generatedAtMillis", System.currentTimeMillis()),
                    currencySymbol = root.optString("currencySymbol", "ر.ي"),
                    kpis = kpis,
                    highlights = highlights,
                    breakdownTitle = root.optString("breakdownTitle").takeIf { it.isNotBlank() },
                    breakdown = breakdown,
                    columns = columns,
                    rows = rows,
                    totalsRow = totalsRow,
                    totalRowCount = root.optInt("totalRowCount", rows.size),
                    partyId = root.optLong("partyId", 0L).takeIf { it > 0L },
                    partyName = root.optString("partyName").takeIf { it.isNotBlank() },
                    cashBoxId = root.optLong("cashBoxId", 0L).takeIf { it > 0L },
                    cashBoxName = root.optString("cashBoxName").takeIf { it.isNotBlank() },
                    warehouseName = root.optString("warehouseName").takeIf { it.isNotBlank() },
                    categoryFilter = root.optString("categoryFilter").takeIf { it.isNotBlank() },
                    startTimestamp = if (root.has("startTimestamp") && !root.isNull("startTimestamp")) root.optLong("startTimestamp") else null,
                    endTimestamp = if (root.has("endTimestamp") && !root.isNull("endTimestamp")) root.optLong("endTimestamp") else null,
                    minAmount = if (root.has("minAmount") && !root.isNull("minAmount")) root.optDouble("minAmount") else null,
                    maxAmount = if (root.has("maxAmount") && !root.isNull("maxAmount")) root.optDouble("maxAmount") else null,
                    totalIn = root.optDouble("totalIn", 0.0),
                    totalOut = root.optDouble("totalOut", 0.0),
                    netBalance = root.optDouble("netBalance", 0.0),
                    txTypeNames = txTypeNames,
                    cashBoxAnalytics = cashBoxAnalytics,
                    debtAnalytics = debtAnalytics,
                    totalReceivables = root.optDouble("totalReceivables", 0.0),
                    totalPayables = root.optDouble("totalPayables", 0.0),
                    productName = root.optString("productName").takeIf { it.isNotBlank() },
                    visualSeriesTitle = root.optString("visualSeriesTitle").takeIf { it.isNotBlank() },
                    visualPrimaryLabel = root.optString("visualPrimaryLabel", "الوارد / المبيعات").ifBlank { "الوارد / المبيعات" },
                    visualSecondaryLabel = root.optString("visualSecondaryLabel", "الصادر / المشتريات").ifBlank { "الصادر / المشتريات" },
                    visualUnitLabel = root.optString("visualUnitLabel", ""),
                    visualSeries = visualSeries,
                    searchKeyword = root.optString("searchKeyword").takeIf { it.isNotBlank() },
                    referenceFilter = root.optString("referenceFilter").takeIf { it.isNotBlank() },
                    hasReferenceOnly = root.optBoolean("hasReferenceOnly", false),
                    sortBy = root.optString("sortBy").takeIf { it.isNotBlank() },
                    invoiceNumberFilter = root.optString("invoiceNumberFilter").takeIf { it.isNotBlank() }
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
