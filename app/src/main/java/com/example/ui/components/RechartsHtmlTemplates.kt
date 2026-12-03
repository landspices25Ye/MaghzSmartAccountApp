package com.example.ui.components

import com.example.ai.ChatReportCashBoxPoint
import com.example.ai.ChatReportDebtPoint
import com.example.ai.ChatReportVisualSeriesPoint
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class RechartsChartMode {
    BAR,
    DONUT
}

object RechartsHtmlTemplates {

    private const val REACT_CDN = "https://unpkg.com/react@18.3.1/umd/react.production.min.js"
    private const val REACT_DOM_CDN = "https://unpkg.com/react-dom@18.3.1/umd/react-dom.production.min.js"
    private const val PROP_TYPES_CDN = "https://unpkg.com/prop-types@15.8.1/prop-types.min.js"
    private const val RECHARTS_CDN = "https://unpkg.com/recharts@2.12.7/umd/Recharts.js"

    private fun safeJsonScriptPayload(json: String): String {
        return json.replace("</", "<\\/")
    }

    fun buildCashFlowRechartsHtml(
        data: List<DailyCashFlowPoint>,
        currencySymbol: String = "ر.ي",
        isDarkTheme: Boolean = false,
        isEnglish: Boolean = false
    ): String {
        val array = JSONArray().apply {
            data.forEach { pt ->
                put(JSONObject().apply {
                    put("name", pt.dateLabel)
                    put("fullDate", pt.fullDate)
                    put("income", pt.income)
                    put("expense", pt.expense)
                    put("net", pt.income - pt.expense)
                })
            }
        }
        val payloadJson = safeJsonScriptPayload(array.toString())
        val currJson = JSONObject.quote(currencySymbol)
        val emptyMsg = JSONObject.quote(if (isEnglish) "No daily cash flow entries to display" else "لا توجد حركات يومية لعرضها")
        val incomeLbl = JSONObject.quote(if (isEnglish) "Income (+)" else "دخل (+)")
        val expenseLbl = JSONObject.quote(if (isEnglish) "Expense (-)" else "صرف (-)")
        val netLbl = JSONObject.quote(if (isEnglish) "Net" else "صافي")

        val renderRechartsJs = """
            var R = window.Recharts;
            var h = window.React.createElement;
            if (!data || !data.length) {
                return h('div', { className: 'empty-msg' }, $emptyMsg);
            }
            return h('div', { style: { width: '100%', height: 190 } },
                h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                    h(R.ComposedChart, { data: data, margin: { top: 8, right: 8, left: -12, bottom: 2 } },
                        h(R.CartesianGrid, { strokeDasharray: '3 3', stroke: gridColor, vertical: false }),
                        h(R.XAxis, { dataKey: 'name', tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false }),
                        h(R.YAxis, { tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, width: 46, tickFormatter: shortNum }),
                        h(R.Tooltip, { content: CustomTooltip }),
                        h(R.Legend, { wrapperStyle: { fontSize: '10px', paddingTop: '4px' } }),
                        h(R.Bar, { dataKey: 'income', name: $incomeLbl, fill: '#1B8755', radius: [4, 4, 0, 0], maxBarSize: 22 }),
                        h(R.Bar, { dataKey: 'expense', name: $expenseLbl, fill: '#D32F2F', radius: [4, 4, 0, 0], maxBarSize: 22 }),
                        h(R.Line, { type: 'monotone', dataKey: 'net', name: $netLbl, stroke: '#1976D2', strokeWidth: 2.2, dot: { r: 3 } })
                    )
                )
            );
        """.trimIndent()

        val fallbackJs = """
            renderFallbackGroupedBars(data, [
                { key: 'income', label: $incomeLbl, color: '#1B8755' },
                { key: 'expense', label: $expenseLbl, color: '#D32F2F' }
            ]);
        """.trimIndent()

        return wrapRechartsShell(
            title = if (isEnglish) "Daily Cash Flow" else "التدفق النقدي اليومي",
            badge = "Recharts",
            dataJson = payloadJson,
            currencyJson = currJson,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish,
            rechartsBodyJs = renderRechartsJs,
            fallbackBodyJs = fallbackJs
        )
    }

    fun buildCashBoxesRechartsHtml(
        points: List<ChatReportCashBoxPoint>,
        currencySymbol: String = "ر.ي",
        mode: RechartsChartMode = RechartsChartMode.BAR,
        isDarkTheme: Boolean = false,
        isEnglish: Boolean = false
    ): String {
        val array = JSONArray().apply {
            points.forEach { cb ->
                put(JSONObject().apply {
                    put("name", cb.name)
                    put("balance", cb.balance)
                    put("absBalance", abs(cb.balance))
                    put("inflow", cb.inflow)
                    put("outflow", cb.outflow)
                    put("isDefault", cb.isDefault)
                })
            }
        }
        val payloadJson = safeJsonScriptPayload(array.toString())
        val currJson = JSONObject.quote(currencySymbol)
        val totalBalance = points.sumOf { it.balance }
        val totalFmt = JSONObject.quote(String.format(java.util.Locale.ENGLISH, "%,.0f", totalBalance))

        val emptyDonutMsg = JSONObject.quote(if (isEnglish) "No positive cash box balances for donut chart" else "لا توجد أرصدة صناديق موجبة للرسم الدائري")
        val emptyBarMsg = JSONObject.quote(if (isEnglish) "No cash boxes registered" else "لا توجد صناديق مسجلة")
        val balFullLbl = JSONObject.quote(if (isEnglish) "Current Balance" else "الرصيد الحالي")
        val inflowFullLbl = JSONObject.quote(if (isEnglish) "Inflow (+)" else "الوارد (+)")
        val outflowFullLbl = JSONObject.quote(if (isEnglish) "Outflow (-)" else "الصادر (-)")
        val balShortLbl = JSONObject.quote(if (isEnglish) "Balance" else "الرصيد")
        val inflowShortLbl = JSONObject.quote(if (isEnglish) "Inflow" else "وارد")
        val outflowShortLbl = JSONObject.quote(if (isEnglish) "Outflow" else "صادر")

        val renderRechartsJs = if (mode == RechartsChartMode.DONUT) {
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                var positive = (data || []).filter(function(d) { return (d.absBalance || 0) > 0; });
                if (!positive.length) {
                    return h('div', { className: 'empty-msg' }, $emptyDonutMsg);
                }
                var palette = ['#0D6B42', '#1B8755', '#00897B', '#1976D2', '#D97706', '#7C3AED', '#0EA5E9'];
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        h(R.PieChart, null,
                            h(R.Pie, {
                                data: positive,
                                dataKey: 'absBalance',
                                nameKey: 'name',
                                cx: '50%',
                                cy: '48%',
                                innerRadius: 46,
                                outerRadius: 72,
                                paddingAngle: 3,
                                isAnimationActive: true
                            }, positive.map(function(entry, idx) {
                                return h(R.Cell, { key: 'cell-' + idx, fill: entry.balance < 0 ? '#D32F2F' : palette[idx % palette.length] });
                            })),
                            h(R.Tooltip, { content: CustomTooltip }),
                            h(R.Legend, { wrapperStyle: { fontSize: '10px' } })
                        )
                    )
                );
            """.trimIndent()
        } else {
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                if (!data || !data.length) {
                    return h('div', { className: 'empty-msg' }, $emptyBarMsg);
                }
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        h(R.BarChart, { data: data, margin: { top: 10, right: 8, left: -8, bottom: 4 } },
                            h(R.CartesianGrid, { strokeDasharray: '3 3', stroke: gridColor, vertical: false }),
                            h(R.XAxis, { dataKey: 'name', tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, interval: 0 }),
                            h(R.YAxis, { tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, width: 48, tickFormatter: shortNum }),
                            h(R.Tooltip, { content: CustomTooltip }),
                            h(R.Legend, { wrapperStyle: { fontSize: '10px', paddingTop: '4px' } }),
                            h(R.Bar, { dataKey: 'balance', name: $balFullLbl, fill: '#0D6B42', radius: [4, 4, 0, 0], maxBarSize: 24 }),
                            h(R.Bar, { dataKey: 'inflow', name: $inflowFullLbl, fill: '#1B8755', radius: [4, 4, 0, 0], maxBarSize: 18 }),
                            h(R.Bar, { dataKey: 'outflow', name: $outflowFullLbl, fill: '#D32F2F', radius: [4, 4, 0, 0], maxBarSize: 18 })
                        )
                    )
                );
            """.trimIndent()
        }

        val fallbackJs = if (mode == RechartsChartMode.DONUT) {
            """
                renderFallbackDonut(data.map(function(d, idx) {
                    var palette = ['#0D6B42', '#1B8755', '#00897B', '#1976D2', '#D97706', '#7C3AED'];
                    return { name: d.name, value: Math.abs(d.balance || 0), color: d.balance < 0 ? '#D32F2F' : palette[idx % palette.length] };
                }), $totalFmt);
            """.trimIndent()
        } else {
            """
                renderFallbackGroupedBars(data, [
                    { key: 'balance', label: $balShortLbl, color: '#0D6B42' },
                    { key: 'inflow', label: $inflowShortLbl, color: '#1B8755' },
                    { key: 'outflow', label: $outflowShortLbl, color: '#D32F2F' }
                ]);
            """.trimIndent()
        }

        val subtitle = if (mode == RechartsChartMode.DONUT) {
            if (isEnglish) "Liquidity Share (%)" else "توزيع السيولة (%)"
        } else {
            if (isEnglish) "Balances & Flow Comparison" else "مقارنة الأرصدة والتدفق"
        }
        return wrapRechartsShell(
            title = if (isEnglish) "Cash Box Analytics: $subtitle" else "تحليلات الصناديق: $subtitle",
            badge = "Recharts",
            dataJson = payloadJson,
            currencyJson = currJson,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish,
            rechartsBodyJs = renderRechartsJs,
            fallbackBodyJs = fallbackJs
        )
    }

    fun buildDebtsRechartsHtml(
        points: List<ChatReportDebtPoint>,
        totalReceivables: Double,
        totalPayables: Double,
        currencySymbol: String = "ر.ي",
        mode: RechartsChartMode = RechartsChartMode.BAR,
        isDarkTheme: Boolean = false,
        isEnglish: Boolean = false
    ): String {
        val barPoints = points.take(10)
        val array = JSONArray().apply {
            barPoints.forEach { d ->
                put(JSONObject().apply {
                    put("name", d.name)
                    put("partyRole", d.partyRole)
                    put("netBalance", d.netBalance)
                    put("debitTotal", d.debitTotal)
                    put("creditTotal", d.creditTotal)
                    put("isReceivable", d.isReceivable)
                    put("receivableAmt", if (d.isReceivable) d.netBalance else 0.0)
                    put("payableAmt", if (!d.isReceivable) d.netBalance else 0.0)
                })
            }
        }
        val payloadJson = safeJsonScriptPayload(array.toString())
        val currJson = JSONObject.quote(currencySymbol)
        val recVal = totalReceivables.coerceAtLeast(0.0)
        val payVal = totalPayables.coerceAtLeast(0.0)

        val recSummaryLbl = JSONObject.quote(if (isEnglish) "Receivables (Customers)" else "ديون لنا (العملاء)")
        val paySummaryLbl = JSONObject.quote(if (isEnglish) "Payables (Suppliers)" else "التزامات علينا (الموردين)")
        val debitLbl = JSONObject.quote(if (isEnglish) "Debit (Dr)" else "مدين (عليه)")
        val creditLbl = JSONObject.quote(if (isEnglish) "Credit (Cr)" else "دائن (له)")
        val netBalLbl = JSONObject.quote(if (isEnglish) "Net Balance" else "صافي الرصيد")
        val recBarLbl = JSONObject.quote(if (isEnglish) "Receivable (Cust)" else "لنا (عملاء)")
        val payBarLbl = JSONObject.quote(if (isEnglish) "Payable (Supp)" else "علينا (موردين)")
        val emptyDebtDonutMsg = JSONObject.quote(if (isEnglish) "No open debt or payable balances currently" else "لا توجد أرصدة ديون أو التزامات مفتوحة حالياً")
        val emptyDebtBarMsg = JSONObject.quote(if (isEnglish) "No open debts or balances" else "لا توجد ذمم أو ديون مفتوحة")
        val debitShortLbl = JSONObject.quote(if (isEnglish) "Debit" else "مدين")
        val creditShortLbl = JSONObject.quote(if (isEnglish) "Credit" else "دائن")
        val netShortLbl = JSONObject.quote(if (isEnglish) "Net" else "الصافي")

        val renderRechartsJs = if (mode == RechartsChartMode.DONUT) {
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                var summaryPie = [
                    { name: $recSummaryLbl, value: $recVal, color: '#1B8755' },
                    { name: $paySummaryLbl, value: $payVal, color: '#D32F2F' }
                ].filter(function(item) { return item.value > 0; });
                if (!summaryPie.length && data && data.length === 1) {
                    var p = data[0];
                    summaryPie = [
                        { name: $debitLbl, value: Math.max(0, p.debitTotal || 0), color: '#1B8755' },
                        { name: $creditLbl, value: Math.max(0, p.creditTotal || 0), color: '#D32F2F' }
                    ].filter(function(item) { return item.value > 0; });
                }
                if (!summaryPie.length) {
                    return h('div', { className: 'empty-msg' }, $emptyDebtDonutMsg);
                }
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        h(R.PieChart, null,
                            h(R.Pie, {
                                data: summaryPie,
                                dataKey: 'value',
                                nameKey: 'name',
                                cx: '50%',
                                cy: '48%',
                                innerRadius: 46,
                                outerRadius: 72,
                                paddingAngle: 4,
                                isAnimationActive: true
                            }, summaryPie.map(function(entry, idx) {
                                return h(R.Cell, { key: 'debt-cell-' + idx, fill: entry.color });
                            })),
                            h(R.Tooltip, { content: CustomTooltip }),
                            h(R.Legend, { wrapperStyle: { fontSize: '10px' } })
                        )
                    )
                );
            """.trimIndent()
        } else {
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                if (!data || !data.length) {
                    return h('div', { className: 'empty-msg' }, $emptyDebtBarMsg);
                }
                var isSingleParty = data.length === 1;
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        isSingleParty
                            ? h(R.BarChart, { data: data, margin: { top: 10, right: 8, left: -8, bottom: 4 } },
                                h(R.CartesianGrid, { strokeDasharray: '3 3', stroke: gridColor, vertical: false }),
                                h(R.XAxis, { dataKey: 'name', tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false }),
                                h(R.YAxis, { tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, width: 48, tickFormatter: shortNum }),
                                h(R.Tooltip, { content: CustomTooltip }),
                                h(R.Legend, { wrapperStyle: { fontSize: '10px', paddingTop: '4px' } }),
                                h(R.Bar, { dataKey: 'debitTotal', name: $debitLbl, fill: '#1B8755', radius: [4, 4, 0, 0], maxBarSize: 28 }),
                                h(R.Bar, { dataKey: 'creditTotal', name: $creditLbl, fill: '#D32F2F', radius: [4, 4, 0, 0], maxBarSize: 28 }),
                                h(R.Bar, { dataKey: 'netBalance', name: $netBalLbl, fill: '#1976D2', radius: [4, 4, 0, 0], maxBarSize: 28 })
                            )
                            : h(R.BarChart, { data: data, margin: { top: 10, right: 8, left: -8, bottom: 4 } },
                                h(R.CartesianGrid, { strokeDasharray: '3 3', stroke: gridColor, vertical: false }),
                                h(R.XAxis, { dataKey: 'name', tick: { fill: textMuted, fontSize: 9 }, axisLine: false, tickLine: false, interval: 0 }),
                                h(R.YAxis, { tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, width: 48, tickFormatter: shortNum }),
                                h(R.Tooltip, { content: CustomTooltip }),
                                h(R.Legend, { wrapperStyle: { fontSize: '10px', paddingTop: '4px' } }),
                                h(R.Bar, { dataKey: 'receivableAmt', name: $recBarLbl, fill: '#1B8755', radius: [4, 4, 0, 0], maxBarSize: 22 }),
                                h(R.Bar, { dataKey: 'payableAmt', name: $payBarLbl, fill: '#D32F2F', radius: [4, 4, 0, 0], maxBarSize: 22 })
                            )
                    )
                );
            """.trimIndent()
        }

        val fallbackJs = if (mode == RechartsChartMode.DONUT) {
            """
                var items = [
                    { name: $recBarLbl, value: $recVal, color: '#1B8755' },
                    { name: $payBarLbl, value: $payVal, color: '#D32F2F' }
                ];
                renderFallbackDonut(items, '');
            """.trimIndent()
        } else {
            """
                if (data.length === 1) {
                    renderFallbackGroupedBars(data, [
                        { key: 'debitTotal', label: $debitShortLbl, color: '#1B8755' },
                        { key: 'creditTotal', label: $creditShortLbl, color: '#D32F2F' },
                        { key: 'netBalance', label: $netShortLbl, color: '#1976D2' }
                    ]);
                } else {
                    renderFallbackGroupedBars(data, [
                        { key: 'receivableAmt', label: $recBarLbl, color: '#1B8755' },
                        { key: 'payableAmt', label: $payBarLbl, color: '#D32F2F' }
                    ]);
                }
            """.trimIndent()
        }

        val subtitle = if (mode == RechartsChartMode.DONUT) {
            if (isEnglish) "Receivables vs Payables Ratio" else "نسبة الديون والالتزامات"
        } else {
            if (isEnglish) "Top Balances (Receivable / Payable)" else "أعلى الأرصدة (لنا / علينا)"
        }
        return wrapRechartsShell(
            title = if (isEnglish) "Debt & Balance Analytics: $subtitle" else "تحليلات الديون والذمم: $subtitle",
            badge = "Recharts",
            dataJson = payloadJson,
            currencyJson = currJson,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish,
            rechartsBodyJs = renderRechartsJs,
            fallbackBodyJs = fallbackJs
        )
    }

    fun buildComparisonRechartsHtml(
        title: String,
        points: List<ChatReportVisualSeriesPoint>,
        primaryLabel: String,
        secondaryLabel: String,
        unitLabel: String = "ر.ي",
        mode: RechartsChartMode = RechartsChartMode.BAR,
        isDarkTheme: Boolean = false,
        isEnglish: Boolean = false
    ): String {
        val capped = points.take(8)
        val hasSecondary = capped.any { abs(it.secondaryValue) > 0.0 } && secondaryLabel.isNotBlank()
        val array = JSONArray().apply {
            capped.forEach { pt ->
                put(JSONObject().apply {
                    put("name", pt.label)
                    put("primaryValue", pt.primaryValue)
                    put("absPrimary", abs(pt.primaryValue))
                    put("secondaryValue", pt.secondaryValue)
                    put("category", pt.category)
                })
            }
        }
        val payloadJson = safeJsonScriptPayload(array.toString())
        val unitJson = JSONObject.quote(unitLabel.ifBlank { if (isEnglish) "YER" else "ر.ي" })
        val primaryNameJson = JSONObject.quote(primaryLabel.ifBlank { if (isEnglish) "Primary Value" else "القيمة الأساسية" })
        val secondaryNameJson = JSONObject.quote(secondaryLabel.ifBlank { if (isEnglish) "Comparison" else "المقارنة" })
        val emptyCmpDonutMsg = JSONObject.quote(if (isEnglish) "No positive values for donut chart" else "لا توجد قيم موجبة لعرض التوزيع الدائري")
        val emptyCmpBarMsg = JSONObject.quote(if (isEnglish) "No analytical data to display" else "لا توجد بيانات تحليلية لعرضها")

        val renderRechartsJs = if (mode == RechartsChartMode.DONUT) {
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                var positive = (data || []).filter(function(d) { return (d.absPrimary || 0) > 0; });
                if (!positive.length) {
                    return h('div', { className: 'empty-msg' }, $emptyCmpDonutMsg);
                }
                var palette = ['#0D6B42', '#1B8755', '#00897B', '#1976D2', '#D97706', '#7C3AED', '#0EA5E9', '#E11D48'];
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        h(R.PieChart, null,
                            h(R.Pie, {
                                data: positive,
                                dataKey: 'absPrimary',
                                nameKey: 'name',
                                cx: '50%',
                                cy: '48%',
                                innerRadius: 46,
                                outerRadius: 72,
                                paddingAngle: 3,
                                isAnimationActive: true
                            }, positive.map(function(entry, idx) {
                                return h(R.Cell, { key: 'cmp-cell-' + idx, fill: entry.primaryValue < 0 ? '#D32F2F' : palette[idx % palette.length] });
                            })),
                            h(R.Tooltip, { content: CustomTooltip }),
                            h(R.Legend, { wrapperStyle: { fontSize: '10px' } })
                        )
                    )
                );
            """.trimIndent()
        } else {
            val secondaryBarJs = if (hasSecondary) {
                ",\n                            h(R.Bar, { dataKey: 'secondaryValue', name: $secondaryNameJson, fill: '#D97706', radius: [4, 4, 0, 0], maxBarSize: 22 })"
            } else {
                ""
            }
            """
                var R = window.Recharts;
                var h = window.React.createElement;
                if (!data || !data.length) {
                    return h('div', { className: 'empty-msg' }, $emptyCmpBarMsg);
                }
                return h('div', { style: { width: '100%', height: 205 } },
                    h(R.ResponsiveContainer, { width: '100%', height: '100%' },
                        h(R.BarChart, { data: data, margin: { top: 10, right: 8, left: -8, bottom: 4 } },
                            h(R.CartesianGrid, { strokeDasharray: '3 3', stroke: gridColor, vertical: false }),
                            h(R.XAxis, { dataKey: 'name', tick: { fill: textMuted, fontSize: 9 }, axisLine: false, tickLine: false, interval: 0 }),
                            h(R.YAxis, { tick: { fill: textMuted, fontSize: 10 }, axisLine: false, tickLine: false, width: 48, tickFormatter: shortNum }),
                            h(R.Tooltip, { content: CustomTooltip }),
                            h(R.Legend, { wrapperStyle: { fontSize: '10px', paddingTop: '4px' } }),
                            h(R.Bar, { dataKey: 'primaryValue', name: $primaryNameJson, fill: '#0D6B42', radius: [4, 4, 0, 0], maxBarSize: 24 })$secondaryBarJs
                        )
                    )
                );
            """.trimIndent()
        }

        val fallbackJs = if (mode == RechartsChartMode.DONUT) {
            """
                renderFallbackDonut((data || []).map(function(d, idx) {
                    var palette = ['#0D6B42', '#1B8755', '#00897B', '#1976D2', '#D97706', '#7C3AED', '#0EA5E9', '#E11D48'];
                    return { name: d.name, value: Math.abs(d.primaryValue || 0), color: d.primaryValue < 0 ? '#D32F2F' : palette[idx % palette.length] };
                }), '');
            """.trimIndent()
        } else {
            val secondarySeriesJs = if (hasSecondary) {
                ",\n                    { key: 'secondaryValue', label: $secondaryNameJson, color: '#D97706' }"
            } else {
                ""
            }
            """
                renderFallbackGroupedBars(data, [
                    { key: 'primaryValue', label: $primaryNameJson, color: '#0D6B42' }$secondarySeriesJs
                ]);
            """.trimIndent()
        }

        return wrapRechartsShell(
            title = title.ifBlank { if (isEnglish) "Comparative Chart Analysis" else "التحليل البياني المقارن" },
            badge = "Recharts",
            dataJson = payloadJson,
            currencyJson = unitJson,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish,
            rechartsBodyJs = renderRechartsJs,
            fallbackBodyJs = fallbackJs
        )
    }

    private fun wrapRechartsShell(
        title: String,
        badge: String,
        dataJson: String,
        currencyJson: String,
        isDarkTheme: Boolean,
        isEnglish: Boolean,
        rechartsBodyJs: String,
        fallbackBodyJs: String
    ): String {
        val bgCard = if (isDarkTheme) "#1B2220" else "#FFFFFF"
        val bgBody = "transparent"
        val textPrimary = if (isDarkTheme) "#E8F5EF" else "#111827"
        val textMuted = if (isDarkTheme) "#9CA3AF" else "#6B7280"
        val gridColor = if (isDarkTheme) "#2D3834" else "#E5E7EB"
        val titleColor = if (isDarkTheme) "#6EE7B7" else "#0D6B42"
        val borderColor = if (isDarkTheme) "rgba(110,231,183,0.18)" else "rgba(13,107,66,0.14)"
        val escapedTitle = title.replace("<", "&lt;").replace(">", "&gt;")
        val dirAttr = if (isEnglish) "ltr" else "rtl"
        val langAttr = if (isEnglish) "en" else "ar"
        val alignAttr = if (isEnglish) "left" else "right"
        val noDataDisplayMsg = if (isEnglish) "No data to display" else "لا توجد بيانات للعرض"
        val noValuesDisplayMsg = if (isEnglish) "No values to display" else "لا توجد قيم للعرض"

        return """
            <!DOCTYPE html>
            <html dir="$dirAttr" lang="$langAttr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <style>
                    * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Arial, sans-serif; }
                    body { background: $bgBody; color: $textPrimary; padding: 2px; direction: $dirAttr; overflow-x: hidden; }
                    .card {
                        background: $bgCard;
                        border: 1px solid $borderColor;
                        border-radius: 12px;
                        padding: 10px 10px 6px 10px;
                    }
                    .hdr { display: flex; justify-content: space-between; align-items: center; margin-bottom: 6px; gap: 6px; }
                    .title { font-size: 11.5px; font-weight: 700; color: $titleColor; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                    .badge {
                        font-size: 9.5px; font-weight: 700; padding: 2px 7px; border-radius: 999px;
                        background: rgba(13, 107, 66, 0.14); color: $titleColor; flex-shrink: 0;
                    }
                    #root { width: 100%; min-height: 200px; position: relative; }
                    .empty-msg {
                        height: 190px; display: flex; align-items: center; justify-content: center;
                        color: $textMuted; font-size: 12px; text-align: center;
                    }
                    .rc-tooltip-box {
                        background: rgba(17, 24, 39, 0.94); color: #ffffff;
                        border-radius: 8px; padding: 7px 10px; font-size: 11px;
                        box-shadow: 0 4px 12px rgba(0,0,0,0.25); direction: $dirAttr; text-align: $alignAttr;
                    }
                    .rc-tooltip-title { font-weight: 700; margin-bottom: 3px; color: #6EE7B7; }
                    .fb-legend { display: flex; flex-wrap: wrap; justify-content: center; gap: 10px; margin-top: 4px; font-size: 10px; color: $textMuted; }
                    .fb-legend-item { display: inline-flex; align-items: center; gap: 4px; }
                    .fb-dot { width: 8px; height: 8px; border-radius: 50%; display: inline-block; }
                    .fb-tip {
                        position: absolute; display: none; pointer-events: none; z-index: 20;
                        background: rgba(17,24,39,0.94); color: #fff; padding: 5px 8px;
                        border-radius: 6px; font-size: 10.5px; white-space: nowrap;
                    }
                </style>
                <script src="$REACT_CDN" onerror="window.__rechartsCdnFailed=true"></script>
                <script src="$REACT_DOM_CDN" onerror="window.__rechartsCdnFailed=true"></script>
                <script src="$PROP_TYPES_CDN" onerror="window.__rechartsCdnFailed=true"></script>
                <script src="$RECHARTS_CDN" onerror="window.__rechartsCdnFailed=true"></script>
            </head>
            <body>
                <div class="card">
                    <div class="hdr">
                        <span class="title">$escapedTitle</span>
                        <span class="badge" id="engineBadge">$badge</span>
                    </div>
                    <div id="root"></div>
                </div>
                <script>
                    var data = $dataJson;
                    var currencySymbol = $currencyJson;
                    var textMuted = '$textMuted';
                    var gridColor = '$gridColor';
                    var textPrimary = '$textPrimary';
                    var rendered = false;

                    function shortNum(v) {
                        var absV = Math.abs(v || 0);
                        if (absV >= 1000000) return (v / 1000000).toFixed(1) + 'M';
                        if (absV >= 1000) return (v / 1000).toFixed(1) + 'k';
                        return String(Math.round(v || 0));
                    }

                    function fmtNum(v) {
                        return Number(v || 0).toLocaleString('en-US', { maximumFractionDigits: 2 });
                    }

                    function CustomTooltip(props) {
                        if (!props || !props.active || !props.payload || !props.payload.length) return null;
                        var h = window.React.createElement;
                        var label = props.label || (props.payload[0] && props.payload[0].name) || '';
                        return h('div', { className: 'rc-tooltip-box' },
                            label ? h('div', { className: 'rc-tooltip-title' }, label) : null,
                            props.payload.map(function(entry, idx) {
                                return h('div', { key: idx, style: { color: '#F9FAFB', marginTop: '2px' } },
                                    (entry.name || entry.dataKey) + ': ' + fmtNum(entry.value) + ' ' + currencySymbol
                                );
                            })
                        );
                    }

                    function mountRecharts() {
                        if (rendered) return true;
                        if (!window.React || !window.ReactDOM || !window.Recharts) return false;
                        try {
                            var appElement = (function() {
                                $rechartsBodyJs
                            })();
                            var rootEl = document.getElementById('root');
                            if (window.ReactDOM.createRoot) {
                                window.ReactDOM.createRoot(rootEl).render(appElement);
                            } else {
                                window.ReactDOM.render(appElement, rootEl);
                            }
                            rendered = true;
                            return true;
                        } catch (e) {
                            return false;
                        }
                    }

                    function renderFallbackGroupedBars(rows, seriesList) {
                        var root = document.getElementById('root');
                        if (!rows || !rows.length) {
                            root.innerHTML = '<div class="empty-msg">$noDataDisplayMsg</div>';
                            return;
                        }
                        var w = root.clientWidth || 300;
                        var h = 155;
                        var maxVal = 10;
                        rows.forEach(function(r) {
                            seriesList.forEach(function(s) {
                                var v = Math.abs(Number(r[s.key] || 0));
                                if (v > maxVal) maxVal = v;
                            });
                        });
                        maxVal *= 1.15;
                        var count = rows.length;
                        var groupW = w / count;
                        var barW = Math.min(18, Math.max(6, (groupW * 0.72) / seriesList.length));
                        var svg = '<svg width="100%" height="' + (h + 24) + '" viewBox="0 0 ' + w + ' ' + (h + 24) + '">';
                        for (var g = 0; g <= 3; g++) {
                            var gy = (h / 3) * g;
                            svg += '<line x1="0" y1="' + gy + '" x2="' + w + '" y2="' + gy + '" stroke="' + gridColor + '" stroke-dasharray="3,3" />';
                        }
                        rows.forEach(function(r, idx) {
                            var cx = groupW * idx + groupW / 2;
                            var totalSeriesW = seriesList.length * (barW + 2) - 2;
                            var startX = cx - totalSeriesW / 2;
                            seriesList.forEach(function(s, sIdx) {
                                var val = Math.max(0, Number(r[s.key] || 0));
                                var bh = (val / maxVal) * (h - 10);
                                var bx = startX + sIdx * (barW + 2);
                                var by = h - bh;
                                if (bh > 0) {
                                    svg += '<rect class="fb-bar" data-tip="' + (r.name || '') + ' — ' + s.label + ': ' + fmtNum(val) + ' ' + currencySymbol + '" x="' + bx + '" y="' + by + '" width="' + barW + '" height="' + bh + '" rx="3" fill="' + s.color + '" />';
                                }
                            });
                            var lbl = String(r.name || '');
                            if (lbl.length > 9) lbl = lbl.slice(0, 8) + '…';
                            svg += '<text x="' + cx + '" y="' + (h + 15) + '" text-anchor="middle" font-size="9.5" fill="' + textMuted + '">' + lbl + '</text>';
                        });
                        svg += '</svg>';
                        var leg = '<div class="fb-legend">';
                        seriesList.forEach(function(s) {
                            leg += '<span class="fb-legend-item"><span class="fb-dot" style="background:' + s.color + '"></span>' + s.label + '</span>';
                        });
                        leg += '</div><div class="fb-tip" id="fbTip"></div>';
                        root.innerHTML = svg + leg;
                        bindFallbackTips(root);
                    }

                    function renderFallbackDonut(items, centerLabel) {
                        var root = document.getElementById('root');
                        var clean = (items || []).filter(function(i) { return (i.value || 0) > 0; });
                        if (!clean.length) {
                            root.innerHTML = '<div class="empty-msg">$noValuesDisplayMsg</div>';
                            return;
                        }
                        var total = clean.reduce(function(acc, i) { return acc + i.value; }, 0);
                        var size = 156, r = 56, cx = 80, cy = 78;
                        var circ = 2 * Math.PI * r;
                        var offset = 0;
                        var svg = '<div style="display:flex;justify-content:center;"><svg width="160" height="' + size + '">';
                        clean.forEach(function(item) {
                            var frac = item.value / total;
                            var dash = frac * circ;
                            svg += '<circle class="fb-bar" data-tip="' + item.name + ': ' + fmtNum(item.value) + ' ' + currencySymbol + ' (' + (frac * 100).toFixed(1) + '%)" cx="' + cx + '" cy="' + cy + '" r="' + r + '" fill="transparent" stroke="' + item.color + '" stroke-width="22" stroke-dasharray="' + dash + ' ' + (circ - dash) + '" stroke-dashoffset="' + (-offset) + '" transform="rotate(-90 ' + cx + ' ' + cy + ')" />';
                            offset += dash;
                        });
                        svg += '</svg></div>';
                        var leg = '<div class="fb-legend">';
                        clean.forEach(function(item) {
                            var pct = ((item.value / total) * 100).toFixed(0);
                            leg += '<span class="fb-legend-item"><span class="fb-dot" style="background:' + item.color + '"></span>' + item.name + ' (' + pct + '%)</span>';
                        });
                        leg += '</div><div class="fb-tip" id="fbTip"></div>';
                        root.innerHTML = svg + leg;
                        bindFallbackTips(root);
                    }

                    function bindFallbackTips(root) {
                        var tip = document.getElementById('fbTip');
                        if (!tip) return;
                        var els = root.querySelectorAll('.fb-bar');
                        els.forEach(function(el) {
                            var handler = function(e) {
                                var rect = root.getBoundingClientRect();
                                var cx = (e.touches && e.touches[0] ? e.touches[0].clientX : e.clientX) || rect.left + 80;
                                tip.textContent = el.getAttribute('data-tip') || '';
                                tip.style.left = Math.max(8, Math.min(rect.width - 140, cx - rect.left - 40)) + 'px';
                                tip.style.top = '8px';
                                tip.style.display = 'block';
                            };
                            el.addEventListener('touchstart', handler);
                            el.addEventListener('mouseenter', handler);
                        });
                    }

                    function runFallback() {
                        if (rendered) return;
                        rendered = true;
                        var badge = document.getElementById('engineBadge');
                        if (badge) badge.textContent = 'Recharts SVG';
                        $fallbackBodyJs
                    }

                    (function boot() {
                        if (mountRecharts()) return;
                        if (window.__rechartsCdnFailed) {
                            runFallback();
                            return;
                        }
                        var attempts = 0;
                        var timer = setInterval(function() {
                            attempts++;
                            if (mountRecharts()) {
                                clearInterval(timer);
                            } else if (window.__rechartsCdnFailed || attempts >= 18) {
                                clearInterval(timer);
                                runFallback();
                            }
                        }, 130);
                    })();
                </script>
            </body>
            </html>
        """.trimIndent()
    }
}
