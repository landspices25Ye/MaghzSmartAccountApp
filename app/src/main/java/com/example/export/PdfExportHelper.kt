package com.example.export

import android.app.Activity
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.local.CompanyProfile
import com.example.data.local.CompanyProfilePreferences
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExportHelper {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val currencyFormat = DecimalFormat("#,##0.##")

    fun printTransactionsReport(
        activity: Activity,
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        title: String = "كشف العمليات المالية",
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTransactionsHtml(
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            title = title,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        printHtml(activity, html, title)
    }

    fun printCustomReport(
        activity: Activity,
        reportTitle: String,
        dateRangeText: String,
        accountsText: String,
        typesText: String,
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        totalInflow: Double,
        totalOutflow: Double,
        netBalance: Double,
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildCustomReportHtml(
            reportTitle = reportTitle,
            dateRangeText = dateRangeText,
            accountsText = accountsText,
            typesText = typesText,
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            totalInflow = totalInflow,
            totalOutflow = totalOutflow,
            netBalance = netBalance,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        printHtml(activity, html, reportTitle)
    }

    fun printPartyStatement(
        activity: Activity,
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildPartyHtml(
            party = party,
            transactions = transactions,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        printHtml(activity, html, "كشف_حساب_${party.name}")
    }

    fun printTrialBalanceReport(
        activity: Activity,
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTrialBalanceHtml(
            parties = parties,
            transactions = transactions,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        printHtml(activity, html, "ميزان_أرصدة_الأطراف")
    }

    fun printTransactionVoucher(
        activity: Activity,
        transaction: TransactionRecord,
        party: Party?,
        cashBox: CashBox?,
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTransactionVoucherHtml(
            tx = transaction,
            party = party,
            cashBox = cashBox,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        val title = when (transaction.type) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> "سند_قبض_${transaction.id}"
            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> "سند_صرف_${transaction.id}"
            TransactionType.TRANSFER -> "إشعار_تحويل_${transaction.id}"
            TransactionType.PRODUCT_SALE -> "فاتورة_مبيعات_${transaction.id}"
            TransactionType.PRODUCT_PURCHASE -> "فاتورة_مشتريات_${transaction.id}"
            else -> "سند_قيد_${transaction.id}"
        }
        printHtml(activity, html, title)
    }

    fun printGeneralTrialBalancePdf(
        activity: Activity,
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String = "ر.س"
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildGeneralTrialBalanceHtml(
            trialBalance = trialBalance,
            summary = summary,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        printHtml(activity, html, "ميزان_المراجعة_العام_والقوائم_المالية")
    }

    fun printStructuredChatReport(
        activity: Activity,
        payload: com.example.ai.ChatReportPayload
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildStructuredChatReportHtml(
            payload = payload,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri()
        )
        val safeTitle = payload.title.replace(Regex("[^a-zA-Z0-9\\u0600-\\u06FF_]"), "_").ifBlank { "تقرير_مالي" }
        printHtml(activity, html, safeTitle)
    }

    private fun printHtml(activity: Activity, html: String, jobName: String) {
        val webView = WebView(activity)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                val printAdapter = webView.createPrintDocumentAdapter(jobName)
                val printAttributes = PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()

                printManager?.print(jobName, printAdapter, printAttributes)
            }
        }
        webView.loadDataWithBaseURL("about:blank", html, "text/html; charset=UTF-8", "UTF-8", null)
    }

    private fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun sharedReportCss(): String = """
        @page { size: A4 portrait; margin: 10mm; }
        * { box-sizing: border-box; }
        body {
            font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
            margin: 0;
            padding: 6px 8px;
            direction: rtl;
            color: #1e293b;
            background: #fff;
        }
        .header {
            border-bottom: 2px solid #0D6B42;
            padding-bottom: 8px;
            margin-bottom: 10px;
            page-break-inside: avoid;
            break-inside: avoid;
        }
        .letterhead-table {
            width: 100%;
            border-collapse: collapse;
            margin: 0;
        }
        .letterhead-table td {
            border: none;
            padding: 0;
            vertical-align: middle;
        }
        .letterhead-brand {
            width: 55%;
            text-align: right;
        }
        .letterhead-report {
            width: 45%;
            text-align: left;
        }
        .brand-wrap {
            display: flex;
            align-items: center;
            gap: 10px;
        }
        .company-logo {
            max-height: 52px;
            max-width: 96px;
            border-radius: 8px;
            border: 1px solid #d1fae5;
            object-fit: contain;
            background: #fff;
            padding: 2px;
        }
        .company-name {
            font-size: 16px;
            font-weight: 800;
            color: #0D6B42;
            line-height: 1.25;
        }
        .company-tagline {
            font-size: 10.5px;
            color: #475569;
            margin-top: 2px;
        }
        .company-contact {
            font-size: 9.5px;
            color: #64748b;
            margin-top: 2px;
        }
        .title {
            font-size: 15px;
            font-weight: 800;
            color: #0f172a;
            margin-bottom: 3px;
        }
        .subtitle {
            font-size: 10px;
            color: #475569;
        }
        .filter-pill {
            display: inline-block;
            background: #ecfdf5;
            color: #065f46;
            border: 1px solid #a7f3d0;
            border-radius: 4px;
            padding: 2px 6px;
            font-size: 9.5px;
            margin-left: 5px;
            margin-top: 4px;
        }
        .metrics-container {
            display: flex;
            flex-wrap: wrap;
            gap: 6px;
            margin: 8px 0 10px 0;
            page-break-inside: avoid;
            break-inside: avoid;
        }
        .metric-box {
            flex: 1;
            min-width: 110px;
            padding: 7px 6px;
            border-radius: 6px;
            background: #f8fafc;
            border: 1px solid #cbd5e1;
            text-align: center;
        }
        .metric-title { font-size: 9.5px; color: #64748b; margin-bottom: 2px; }
        .metric-value { font-size: 12.5px; font-weight: bold; }
        .metric-sub { font-size: 8.5px; color: #64748b; margin-top: 2px; }
        .debit { color: #1B8755; font-weight: bold; }
        .credit { color: #D32F2F; font-weight: bold; }
        .balance { color: #0D6B42; font-weight: bold; }
        .highlights-box {
            background: #f0fdf4;
            border: 1px solid #bbf7d0;
            border-radius: 6px;
            padding: 8px 12px;
            margin: 10px 0;
            font-size: 10px;
            page-break-inside: avoid;
            break-inside: avoid;
        }
        .highlights-box ul { margin: 4px 0 0 0; padding-right: 16px; }
        .highlights-box li { margin-bottom: 2px; }
        table.data-table {
            width: 100%;
            border-collapse: collapse;
            margin-top: 6px;
            table-layout: auto;
            page-break-inside: auto;
            break-inside: auto;
        }
        table.data-table thead { display: table-header-group; }
        table.data-table tbody { display: table-row-group; }
        table.data-table tfoot { display: table-row-group; }
        table.data-table tr { page-break-inside: avoid; break-inside: avoid; }
        table.data-table th, table.data-table td {
            border: 1px solid #cbd5e1;
            padding: 4px 5px;
            text-align: right;
            font-size: 9.5px;
            line-height: 1.35;
            word-wrap: break-word;
            overflow-wrap: break-word;
        }
        table.data-table th {
            background-color: #0D6B42;
            color: #ffffff;
            font-weight: bold;
            font-size: 9.5px;
        }
        table.data-table tr:nth-child(even) { background-color: #f8fafc; }
        table.data-table tr.row-warning { background-color: #fef3c7 !important; }
        table.data-table tfoot tr {
            background-color: #ecfdf5;
            font-weight: bold;
            color: #065f46;
        }
        .badge {
            background: #e8f5e9;
            color: #1b5e20;
            padding: 1px 4px;
            border-radius: 3px;
            font-size: 8.5px;
            white-space: nowrap;
        }
        .section-title {
            font-size: 12px;
            font-weight: bold;
            color: #0D6B42;
            margin-top: 10px;
            margin-bottom: 4px;
            page-break-after: avoid;
            break-after: avoid;
        }
        .footer {
            margin-top: 14px;
            text-align: center;
            font-size: 9.5px;
            color: #64748b;
            border-top: 1px solid #e2e8f0;
            padding-top: 6px;
            page-break-inside: avoid;
            break-inside: avoid;
        }
    """.trimIndent()

    private fun buildLetterheadHtml(
        profile: CompanyProfile,
        logoDataUri: String?,
        reportTitle: String,
        reportSubtitle: String,
        filterPillsHtml: String = ""
    ): String {
        val displayCompanyName = profile.companyName.ifBlank { "محاسبي الذكي" }
        val taglineText = profile.tagline.ifBlank {
            if (profile.companyName.isNotBlank()) "نظام المحاسبة الذكي" else "النظام المحاسبي المتكامل"
        }
        val contactParts = buildList {
            if (profile.phone.isNotBlank()) add("هاتف: ${escapeHtml(profile.phone)}")
            if (profile.email.isNotBlank()) add(escapeHtml(profile.email))
            if (profile.address.isNotBlank()) add(escapeHtml(profile.address))
            if (profile.taxNumber.isNotBlank()) add("الرقم الضريبي: ${escapeHtml(profile.taxNumber)}")
        }
        val contactHtml = if (contactParts.isNotEmpty()) {
            "<div class=\"company-contact\">${contactParts.joinToString(" • ")}</div>"
        } else ""

        val logoHtml = if (logoDataUri != null) {
            "<img src=\"$logoDataUri\" alt=\"شعار الشركة\" class=\"company-logo\" />"
        } else ""

        val pillsSection = if (filterPillsHtml.isNotBlank()) {
            "<div style=\"margin-top: 5px;\">$filterPillsHtml</div>"
        } else ""

        return """
            <div class="header">
                <table class="letterhead-table">
                    <tr>
                        <td class="letterhead-brand">
                            <div class="brand-wrap">
                                $logoHtml
                                <div>
                                    <div class="company-name">${escapeHtml(displayCompanyName)}</div>
                                    <div class="company-tagline">${escapeHtml(taglineText)}</div>
                                    $contactHtml
                                </div>
                            </div>
                        </td>
                        <td class="letterhead-report">
                            <div class="title">${escapeHtml(reportTitle)}</div>
                            <div class="subtitle">${escapeHtml(reportSubtitle)}</div>
                        </td>
                    </tr>
                </table>
                $pillsSection
            </div>
        """.trimIndent()
    }

    private fun buildFooterHtml(profile: CompanyProfile): String {
        val org = profile.companyName.ifBlank { "محاسبي الذكي" }
        val customNote = profile.footerNote.takeIf { it.isNotBlank() }?.let {
            "<div style=\"font-weight: bold; color: #0D6B42; margin-bottom: 3px;\">${escapeHtml(it)}</div>"
        } ?: ""
        return """
            <div class="footer">
                $customNote
                <div>تقرير صادر عن ${escapeHtml(org)} • نظام محاسبي الذكي</div>
            </div>
        """.trimIndent()
    }

    internal fun buildCustomReportHtml(
        reportTitle: String,
        dateRangeText: String,
        accountsText: String,
        typesText: String,
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        totalInflow: Double,
        totalOutflow: Double,
        netBalance: Double,
        currencySymbol: String = "ر.س",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val rows = StringBuilder()
        var runningCumulative = 0.0
        val sortedTx = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))

        var totalDebit = 0.0
        var totalCredit = 0.0

        sortedTx.forEachIndexed { i, tx ->
            val dateStr = dateFormat.format(Date(tx.timestamp))
            val partyName = tx.partyId?.let { parties[it]?.name } ?: "-"
            val boxLabel = when {
                tx.type == TransactionType.TRANSFER -> {
                    val fromName = tx.cashBoxId?.let { cashBoxes[it]?.name } ?: "-"
                    val toName = tx.targetCashBoxId?.let { cashBoxes[it]?.name } ?: "-"
                    "$fromName ← $toName"
                }
                tx.cashBoxId != null -> cashBoxes[tx.cashBoxId]?.name ?: "-"
                else -> "-"
            }
            val categoryStr = tx.category.ifBlank { "-" }
            val txCurr = tx.currency.ifBlank { currencySymbol }

            val isDebit = tx.type in listOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.PRODUCT_SALE)
            val debit = if (isDebit) tx.amount else 0.0
            val credit = if (!isDebit && tx.type != TransactionType.TRANSFER) tx.amount else 0.0

            totalDebit += debit
            totalCredit += credit
            runningCumulative += (debit - credit)

            val debitStr = if (debit > 0) "${currencyFormat.format(debit)} $txCurr" else if (tx.type == TransactionType.TRANSFER) "${currencyFormat.format(tx.amount)} $txCurr (تحويل)" else "-"
            val creditStr = if (credit > 0) "${currencyFormat.format(credit)} $txCurr" else "-"
            val cumStr = "${currencyFormat.format(runningCumulative)} $currencySymbol"

            rows.append("""
                <tr>
                    <td style="text-align:center;">${i + 1}</td>
                    <td style="text-align:center;color:#0D6B42;font-weight:bold;">#${tx.id}</td>
                    <td>${escapeHtml(dateStr)}</td>
                    <td><span class="badge">${escapeHtml(tx.type.titleAr)}</span></td>
                    <td>${escapeHtml(categoryStr)}</td>
                    <td>${escapeHtml(partyName)}</td>
                    <td>${escapeHtml(boxLabel)}</td>
                    <td>${escapeHtml(tx.description.ifBlank { tx.type.titleAr })}</td>
                    <td style="text-align:center;">${escapeHtml(txCurr)}</td>
                    <td class="debit">$debitStr</td>
                    <td class="credit">$creditStr</td>
                    <td class="balance">$cumStr</td>
                </tr>
            """.trimIndent())
        }

        val typeBreakdownRows = StringBuilder()
        val grandAmt = transactions.sumOf { it.amount }.coerceAtLeast(1.0)
        transactions.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.amount } }
            .forEach { (type, list) ->
                val sum = list.sumOf { it.amount }
                val pct = String.format(Locale.ENGLISH, "%.1f", sum / grandAmt * 100.0)
                typeBreakdownRows.append("""
                    <tr>
                        <td><strong>${escapeHtml(type.titleAr)}</strong></td>
                        <td style="text-align:center;">${list.size}</td>
                        <td style="text-align:center;">$pct%</td>
                        <td><strong>${currencyFormat.format(sum)} $currencySymbol</strong></td>
                    </tr>
                """.trimIndent())
            }

        val filterPills = """
            <span class="filter-pill">الفترة: ${escapeHtml(dateRangeText)}</span>
            <span class="filter-pill">الحسابات: ${escapeHtml(accountsText)}</span>
            <span class="filter-pill">العمليات: ${escapeHtml(typesText)}</span>
        """.trimIndent()

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = reportTitle,
            reportSubtitle = "تاريخ الاستخراج: ${dateFormat.format(Date())} • إجمالي الصفوف: ${transactions.size}",
            filterPillsHtml = filterPills
        )

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss()}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">إجمالي مدين (وارد / عليه)</div>
                        <div class="metric-value debit">+${currencyFormat.format(totalDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">إجمالي دائن (منصرف / له)</div>
                        <div class="metric-value credit">-${currencyFormat.format(totalCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">صافي الرصيد</div>
                        <div class="metric-value balance">${currencyFormat.format(netBalance)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">عدد العمليات</div>
                        <div class="metric-value">${transactions.size}</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>السند</th>
                            <th>التاريخ والوقت</th>
                            <th>نوع الحركة</th>
                            <th>التصنيف</th>
                            <th>الطرف</th>
                            <th>الصندوق / التحويل</th>
                            <th>البيان والتفاصيل</th>
                            <th>العملة</th>
                            <th>مدين (وارد)</th>
                            <th>دائن (منصرف)</th>
                            <th>الرصيد المتراكم</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="9" style="text-align: center;">المجموع الكلي (${sortedTx.size} عملية)</td>
                            <td class="debit">${currencyFormat.format(totalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(totalCredit)} $currencySymbol</td>
                            <td class="balance">${currencyFormat.format(netBalance)} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                <div class="section-title">ملخص التوزيع حسب نوع العملية</div>
                <table class="data-table" style="width: 75%;">
                    <thead>
                        <tr>
                            <th>نوع العملية</th>
                            <th style="text-align:center;">عدد الحركات</th>
                            <th style="text-align:center;">النسبة</th>
                            <th>الإجمالي</th>
                        </tr>
                    </thead>
                    <tbody>
                        $typeBreakdownRows
                    </tbody>
                </table>

                ${buildFooterHtml(companyProfile)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTransactionsHtml(
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        title: String,
        currencySymbol: String = "ر.س",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        return buildCustomReportHtml(
            reportTitle = title,
            dateRangeText = "كافة الفترات",
            accountsText = "كافة الحسابات",
            typesText = "كافة العمليات",
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            totalInflow = transactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount },
            totalOutflow = transactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount },
            netBalance = transactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount } - transactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount },
            currencySymbol = currencySymbol,
            companyProfile = companyProfile,
            logoDataUri = logoDataUri
        )
    }

    private fun buildPartyHtml(
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.س",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val rows = StringBuilder()
        val isCustomer = party.type == PartyType.CUSTOMER
        val sortedTx = transactions.sortedBy { it.timestamp }

        var totalDebit = 0.0
        var totalCredit = 0.0
        var runningBalance = 0.0

        sortedTx.forEachIndexed { i, tx ->
            val dateStr = dateFormat.format(Date(tx.timestamp))
            val boxName = tx.cashBoxId?.let { cashBoxes[it]?.name } ?: "-"

            var debit = 0.0
            var credit = 0.0

            if (isCustomer) {
                when (tx.type) {
                    TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> {
                        debit = tx.amount
                        runningBalance += tx.amount
                    }
                    TransactionType.CUSTOMER_RECEIPT -> {
                        credit = tx.amount
                        runningBalance -= tx.amount
                    }
                    TransactionType.SETTLEMENT -> {
                        if (tx.amount >= 0) {
                            debit = tx.amount
                            runningBalance += tx.amount
                        } else {
                            credit = -tx.amount
                            runningBalance -= -tx.amount
                        }
                    }
                    else -> {
                        debit = tx.amount
                        runningBalance += tx.amount
                    }
                }
            } else {
                when (tx.type) {
                    TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> {
                        credit = tx.amount
                        runningBalance += tx.amount
                    }
                    TransactionType.SUPPLIER_PAYMENT -> {
                        debit = tx.amount
                        runningBalance -= tx.amount
                    }
                    TransactionType.SETTLEMENT -> {
                        if (tx.amount >= 0) {
                            credit = tx.amount
                            runningBalance += tx.amount
                        } else {
                            debit = -tx.amount
                            runningBalance -= -tx.amount
                        }
                    }
                    else -> {
                        credit = tx.amount
                        runningBalance += tx.amount
                    }
                }
            }

            totalDebit += debit
            totalCredit += credit

            val balanceSide = if (isCustomer) {
                if (runningBalance >= 0) "عليه" else "له"
            } else {
                if (runningBalance >= 0) "له" else "عليه"
            }

            val debitStr = if (debit > 0) "${currencyFormat.format(debit)} $currencySymbol" else "-"
            val creditStr = if (credit > 0) "${currencyFormat.format(credit)} $currencySymbol" else "-"
            val balStr = "${currencyFormat.format(Math.abs(runningBalance))} $currencySymbol ($balanceSide)"

            rows.append("""
                <tr>
                    <td style="text-align:center;">${i + 1}</td>
                    <td>${escapeHtml(dateStr)}</td>
                    <td>${escapeHtml(tx.description.ifBlank { tx.type.titleAr })}</td>
                    <td>${escapeHtml(boxName)}</td>
                    <td class="debit">$debitStr</td>
                    <td class="credit">$creditStr</td>
                    <td class="balance">$balStr</td>
                </tr>
            """.trimIndent())
        }

        val partyTypeLabel = if (isCustomer) "عميل (مدين)" else "مورد (دائن)"
        val balanceDesc = if (isCustomer) {
            if (party.balance >= 0) "ما لنا عنده (دين عليه): ${currencyFormat.format(party.balance)} $currencySymbol"
            else "ما له علينا: ${currencyFormat.format(-party.balance)} $currencySymbol"
        } else {
            if (party.balance >= 0) "ما له علينا (دين له): ${currencyFormat.format(party.balance)} $currencySymbol"
            else "ما لنا عنده: ${currencyFormat.format(-party.balance)} $currencySymbol"
        }

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = "كشف حساب: ${party.name}",
            reportSubtitle = "نوع الطرف: $partyTypeLabel | الهاتف: ${party.phone.ifBlank { "غير مسجل" }} | ${dateFormat.format(Date())}",
            filterPillsHtml = "<span class=\"filter-pill\">الرصيد النهائي: ${escapeHtml(balanceDesc)}</span> <span class=\"filter-pill\">عدد العمليات: ${transactions.size}</span>"
        )

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss()}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">إجمالي مدين (عليه)</div>
                        <div class="metric-value debit">${currencyFormat.format(totalDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">إجمالي دائن (له)</div>
                        <div class="metric-value credit">${currencyFormat.format(totalCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">الرصيد الصافي</div>
                        <div class="metric-value balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>التاريخ والوقت</th>
                            <th>البيان والتفاصيل</th>
                            <th>الصندوق</th>
                            <th>مدين (عليه)</th>
                            <th>دائن (له)</th>
                            <th>الرصيد</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="4" style="text-align: center;">المجموع الكلي</td>
                            <td class="debit">${currencyFormat.format(totalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(totalCredit)} $currencySymbol</td>
                            <td class="balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTrialBalanceHtml(
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val txByParty = transactions.groupBy { it.partyId }
        val rows = StringBuilder()

        var totalCustDebit = 0.0
        var totalSuppCredit = 0.0
        var grandTotalDebit = 0.0
        var grandTotalCredit = 0.0

        parties.sortedWith(compareBy({ it.type }, { -Math.abs(it.balance) })).forEachIndexed { index, party ->
            val isCustomer = party.type == PartyType.CUSTOMER
            val partyTypeLabel = if (isCustomer) "عميل (مدين)" else "مورد (دائن)"
            val partyTx = txByParty[party.id] ?: emptyList()

            var debit = 0.0
            var credit = 0.0

            partyTx.forEach { tx ->
                if (isCustomer) {
                    when (tx.type) {
                        TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> debit += tx.amount
                        TransactionType.CUSTOMER_RECEIPT -> credit += tx.amount
                        TransactionType.SETTLEMENT -> if (tx.amount >= 0) debit += tx.amount else credit += -tx.amount
                        else -> debit += tx.amount
                    }
                } else {
                    when (tx.type) {
                        TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> credit += tx.amount
                        TransactionType.SUPPLIER_PAYMENT -> debit += tx.amount
                        TransactionType.SETTLEMENT -> if (tx.amount >= 0) credit += tx.amount else debit += -tx.amount
                        else -> credit += tx.amount
                    }
                }
            }

            grandTotalDebit += debit
            grandTotalCredit += credit

            if (isCustomer && party.balance > 0) totalCustDebit += party.balance
            if (!isCustomer && party.balance > 0) totalSuppCredit += party.balance

            val statusText = when {
                party.balance > 0 -> if (isCustomer) "عليه (لنا عنده)" else "له (علينا له)"
                party.balance < 0 -> if (isCustomer) "له (دائن لنا)" else "عليه (لنا عنده)"
                else -> "خالص (0.00)"
            }

            val statusClass = if (party.balance > 0) {
                if (isCustomer) "debit" else "credit"
            } else "balance"

            rows.append("""
                <tr>
                    <td style="text-align:center;">${index + 1}</td>
                    <td><strong>${escapeHtml(party.name)}</strong></td>
                    <td>$partyTypeLabel</td>
                    <td>${escapeHtml(party.phone.ifBlank { "-" })}</td>
                    <td class="debit">${currencyFormat.format(debit)} $currencySymbol</td>
                    <td class="credit">${currencyFormat.format(credit)} $currencySymbol</td>
                    <td class="balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</td>
                    <td class="$statusClass">$statusText</td>
                </tr>
            """.trimIndent())
        }

        val netMarketPosition = totalCustDebit - totalSuppCredit
        val netPositionText = if (netMarketPosition >= 0) "فائض مستحقات لنا بالسوق" else "عجز التزامات علينا للموردين"

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = "ميزان أرصدة الحسابات والأطراف",
            reportSubtitle = "تاريخ الاستخراج: ${dateFormat.format(Date())} • عدد الأطراف: ${parties.size} جهة"
        )

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss()}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">إجمالي ديون العملاء (لنا عندهم)</div>
                        <div class="metric-value debit">${currencyFormat.format(totalCustDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">إجمالي التزامات الموردين (علينا لهم)</div>
                        <div class="metric-value credit">${currencyFormat.format(totalSuppCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">صافي مركز ديون السوق ($netPositionText)</div>
                        <div class="metric-value balance">${currencyFormat.format(Math.abs(netMarketPosition))} $currencySymbol</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>اسم الطرف</th>
                            <th>النوع</th>
                            <th>الهاتف</th>
                            <th>إجمالي مدين (عليه)</th>
                            <th>إجمالي دائن (له)</th>
                            <th>الرصيد الصافي</th>
                            <th>حالة الرصيد</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="4" style="text-align: center;">إجمالي حركة العمليات</td>
                            <td class="debit">${currencyFormat.format(grandTotalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(grandTotalCredit)} $currencySymbol</td>
                            <td class="balance" colspan="2">${currencyFormat.format(Math.abs(netMarketPosition))} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTransactionVoucherHtml(
        tx: TransactionRecord,
        party: Party?,
        cashBox: CashBox?,
        currencySymbol: String,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val (voucherTitle, titleColor, personLabel) = when (tx.type) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> Triple("سند قبض مالي", "#1B8755", "استلمنا من السيد / الجهة")
            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> Triple("سند صرف مالي", "#D32F2F", "يصرف إلى السيد / الجهة")
            TransactionType.TRANSFER -> Triple("إشعار تحويل نقدية", "#00897B", "الطرف المستفيد / المحول إليه")
            TransactionType.CUSTOMER_NEW_DEBIT -> Triple("سند قيد مبيعات / ذمة مدينة", "#1976D2", "قيد على حساب العميل")
            TransactionType.SUPPLIER_NEW_CREDIT -> Triple("سند قيد مشتريات / ذمة دائنة", "#C2185B", "قيد لصالح المورد")
            TransactionType.SETTLEMENT -> Triple("سند تسوية حساب", "#7B1FA2", "تسوية حساب السيد")
            TransactionType.PRODUCT_SALE -> Triple("فاتورة / سند مبيعات", "#0D6B42", "العميل / المشتري")
            TransactionType.PRODUCT_PURCHASE -> Triple("فاتورة / سند مشتريات", "#1565C0", "المورد / البائع")
        }

        val formattedDate = dateFormat.format(Date(tx.timestamp))
        val partyName = party?.name ?: "نقدي - بدون جهة محددة"
        val partyPhone = party?.phone?.ifBlank { "-" } ?: "-"
        val partyTypeStr = party?.type?.let { if (it == PartyType.CUSTOMER) "عميل" else "مورد" } ?: "-"
        val boxName = cashBox?.name ?: "الخزينة الرئيسية"
        val desc = tx.description.ifBlank { tx.type.titleAr }
        val categoryStr = tx.category.ifBlank { "عام" }

        val orgName = companyProfile.companyName.ifBlank { "محاسبي الذكي" }
        val orgTagline = companyProfile.tagline.ifBlank { "النظام المحاسبي المتكامل" }
        val orgContact = listOfNotNull(
            companyProfile.phone.takeIf { it.isNotBlank() },
            companyProfile.taxNumber.takeIf { it.isNotBlank() }?.let { "ضريبي: $it" }
        ).joinToString(" • ")
        val logoHtml = if (logoDataUri != null) {
            "<img src=\"$logoDataUri\" alt=\"شعار\" style=\"max-height:46px;max-width:86px;border-radius:6px;object-fit:contain;margin-left:8px;\" />"
        } else ""
        val customFooter = companyProfile.footerNote.ifBlank {
            "تم إصدار هذا السند إلكترونياً عبر $orgName • صالح ومعتمد لإثبات الحركة المالية"
        }

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    @page { size: A4 portrait; margin: 12mm; }
                    body {
                        font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                        margin: 10px;
                        direction: rtl;
                        color: #222;
                    }
                    .voucher-frame {
                        border: 3px double $titleColor;
                        border-radius: 14px;
                        padding: 20px;
                        background: #fdfdfd;
                    }
                    .header-table {
                        width: 100%;
                        border-bottom: 2px solid $titleColor;
                        padding-bottom: 12px;
                        margin-bottom: 18px;
                    }
                    .system-name { font-size: 16px; font-weight: bold; color: #0D6B42; }
                    .voucher-title { font-size: 22px; font-weight: 900; color: $titleColor; text-align: center; }
                    .voucher-number { font-size: 13px; font-weight: bold; color: #555; text-align: left; }
                    .amount-box {
                        background: #f5f8f5;
                        border: 2px dashed $titleColor;
                        border-radius: 10px;
                        padding: 12px 18px;
                        margin: 14px 0 20px 0;
                        display: flex;
                        justify-content: space-between;
                        align-items: center;
                    }
                    .amount-label { font-size: 14px; font-weight: bold; color: #444; }
                    .amount-value { font-size: 22px; font-weight: 900; color: $titleColor; }
                    .details-table { width: 100%; border-collapse: collapse; margin-bottom: 24px; }
                    .details-table td { padding: 9px 10px; border-bottom: 1px solid #eee; font-size: 13px; }
                    .details-table .label-col { width: 28%; font-weight: bold; color: #555; background-color: #fafafa; }
                    .signatures { display: flex; justify-content: space-between; margin-top: 32px; padding-top: 12px; }
                    .sig-box { text-align: center; width: 28%; border-top: 1px dashed #888; padding-top: 8px; font-size: 12px; font-weight: bold; color: #444; }
                    .footer-note { text-align: center; font-size: 10.5px; color: #666; margin-top: 20px; }
                </style>
            </head>
            <body>
                <div class="voucher-frame">
                    <table class="header-table">
                        <tr>
                            <td style="width: 36%;">
                                <div style="display:flex;align-items:center;">
                                    $logoHtml
                                    <div>
                                        <div class="system-name">${escapeHtml(orgName)}</div>
                                        <div style="font-size: 10.5px; color: #666;">${escapeHtml(orgTagline)}</div>
                                        ${if (orgContact.isNotBlank()) "<div style=\"font-size: 9.5px; color: #777;\">${escapeHtml(orgContact)}</div>" else ""}
                                    </div>
                                </div>
                            </td>
                            <td style="width: 36%; text-align: center;">
                                <div class="voucher-title">$voucherTitle</div>
                            </td>
                            <td style="width: 28%; text-align: left;">
                                <div class="voucher-number">رقم السند: #${tx.id}</div>
                                <div style="font-size: 11px; color: #666; margin-top: 4px;">التاريخ: $formattedDate</div>
                            </td>
                        </tr>
                    </table>

                    <div class="amount-box">
                        <div class="amount-label">المبلغ المطلوب / المقبوض:</div>
                        <div class="amount-value">${currencyFormat.format(tx.amount)} $currencySymbol</div>
                    </div>

                    <table class="details-table">
                        <tr>
                            <td class="label-col">$personLabel:</td>
                            <td><strong>${escapeHtml(partyName)}</strong> (صفة الحساب: $partyTypeStr | الهاتف: ${escapeHtml(partyPhone)})</td>
                        </tr>
                        <tr>
                            <td class="label-col">الصندوق / الحساب المالي:</td>
                            <td>${escapeHtml(boxName)}</td>
                        </tr>
                        <tr>
                            <td class="label-col">التصنيف المحاسبي:</td>
                            <td>${escapeHtml(categoryStr)}</td>
                        </tr>
                        <tr>
                            <td class="label-col">البيان والشرح:</td>
                            <td><strong>${escapeHtml(desc)}</strong></td>
                        </tr>
                    </table>

                    <div class="signatures">
                        <div class="sig-box">توقيع المستلم</div>
                        <div class="sig-box">توقيع المحاسب / أمين الصندوق</div>
                        <div class="sig-box">الختم والاعتماد</div>
                    </div>

                    <div class="footer-note">${escapeHtml(customFooter)}</div>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildGeneralTrialBalanceHtml(
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val currentDate = dateFormat.format(Date())
        val totalDebit = trialBalance.sumOf { it.totalDebit }
        val totalCredit = trialBalance.sumOf { it.totalCredit }
        val isBalanced = Math.abs(totalDebit - totalCredit) < 0.01

        val rowsHtml = StringBuilder()
        trialBalance.forEachIndexed { index, row ->
            val status = if (row.netDebit > 0) "مدين" else if (row.netCredit > 0) "دائن" else "متزن"
            rowsHtml.append("""
                <tr>
                    <td style="text-align:center;">${index + 1}</td>
                    <td style="text-align: right; font-weight: bold;">${escapeHtml(row.accountName)}</td>
                    <td><span class="badge">${escapeHtml(row.category.titleAr)}</span></td>
                    <td>${if (row.totalDebit > 0) currencyFormat.format(row.totalDebit) else "-"}</td>
                    <td>${if (row.totalCredit > 0) currencyFormat.format(row.totalCredit) else "-"}</td>
                    <td class="debit">${if (row.netDebit > 0) currencyFormat.format(row.netDebit) else "-"}</td>
                    <td class="credit">${if (row.netCredit > 0) currencyFormat.format(row.netCredit) else "-"}</td>
                    <td>$status</td>
                </tr>
            """.trimIndent())
        }

        val kpiSection = if (summary != null) """
            <div class="metrics-container">
                <div class="metric-box">
                    <div class="metric-title">إجمالي الأصول</div>
                    <div class="metric-value debit">${currencyFormat.format(summary.totalAssets)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">الخصوم والالتزامات</div>
                    <div class="metric-value credit">${currencyFormat.format(summary.totalLiabilities)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">رأس المال العامل</div>
                    <div class="metric-value" style="color: #1E40AF;">${currencyFormat.format(summary.workingCapital)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">صافي الربح التشغيلي</div>
                    <div class="metric-value" style="color: ${if (summary.netProfit >= 0) "#10B981" else "#EF4444"};">${currencyFormat.format(summary.netProfit)} $currencySymbol</div>
                </div>
            </div>
        """.trimIndent() else ""

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = "ميزان المراجعة العام والقوائم المالية",
            reportSubtitle = "نظام القيد المزدوج المتكامل • تاريخ الإصدار: $currentDate"
        )

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="UTF-8">
                <style>${sharedReportCss()}</style>
            </head>
            <body>
                $letterhead
                $kpiSection

                <div style="padding: 8px; border-radius: 6px; text-align: center; font-weight: bold; font-size: 11px; margin-bottom: 10px; background: ${if (isBalanced) "#ECFDF5; color: #065F46; border: 1px solid #A7F3D0;" else "#FEF2F2; color: #991B1B; border: 1px solid #FECACA;"}">
                    ${if (isBalanced) "حالة الميزان: متوازن محاسبياً 100% (مجموع المدين يطابق مجموع الدائن تماماً) ✓" else "حالة الميزان: يوجد فارق غير متوازن قدره ${currencyFormat.format(Math.abs(totalDebit - totalCredit))} $currencySymbol ⚠"}
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>اسم الحساب</th>
                            <th>التصنيف</th>
                            <th>مجموع مدين</th>
                            <th>مجموع دائن</th>
                            <th>صافي مدين</th>
                            <th>صافي دائن</th>
                            <th>الحالة</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rowsHtml
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="3" style="text-align: right;">الإجمالي العام المتطابق:</td>
                            <td class="debit">${currencyFormat.format(totalDebit)}</td>
                            <td class="credit">${currencyFormat.format(totalCredit)}</td>
                            <td colspan="2" style="font-weight: bold;">${if (isBalanced) "متوازن 0.00 ✓" else "${currencyFormat.format(Math.abs(totalDebit - totalCredit))}"}</td>
                            <td>-</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile)}
            </body>
            </html>
        """.trimIndent()
    }

    internal fun buildStructuredChatReportHtml(
        payload: com.example.ai.ChatReportPayload,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null
    ): String {
        val kpiHtml = if (payload.kpis.isNotEmpty()) {
            val cards = payload.kpis.joinToString("\n") { kpi ->
                val toneColor = when (kpi.tone) {
                    com.example.ai.ReportMetricTone.INCOME -> "#16A34A"
                    com.example.ai.ReportMetricTone.EXPENSE -> "#DC2626"
                    com.example.ai.ReportMetricTone.WARNING -> "#D97706"
                    com.example.ai.ReportMetricTone.INFO -> "#2563EB"
                    com.example.ai.ReportMetricTone.PRIMARY -> "#0D6B42"
                }
                val sub = kpi.subtitle?.takeIf { it.isNotBlank() }?.let {
                    "<div class=\"metric-sub\">${escapeHtml(it)}</div>"
                } ?: ""
                """
                <div class="metric-box">
                    <div class="metric-title">${escapeHtml(kpi.label)}</div>
                    <div class="metric-value" style="color: $toneColor;">${escapeHtml(kpi.value)}</div>
                    $sub
                </div>
                """.trimIndent()
            }
            "<div class=\"metrics-container\">$cards</div>"
        } else ""

        // Primary movements/transactions table comes IMMEDIATELY after Header + KPIs so rows flow naturally one after another
        val tableHtml = if (payload.columns.isNotEmpty()) {
            val headers = payload.columns.joinToString("") { "<th>${escapeHtml(it)}</th>" }
            val bodyRows = if (payload.rows.isEmpty()) {
                "<tr><td colspan=\"${payload.columns.size}\" style=\"text-align:center;color:#666;\">لا توجد صفوف مطابقة للفلتر المحدد.</td></tr>"
            } else {
                payload.rows.joinToString("\n") { row ->
                    val rowClass = when (row.tone) {
                        com.example.ai.ReportMetricTone.INCOME -> "row-income"
                        com.example.ai.ReportMetricTone.EXPENSE -> "row-expense"
                        com.example.ai.ReportMetricTone.WARNING -> "row-warning"
                        else -> ""
                    }
                    val cells = row.cells.joinToString("") { cell -> "<td>${escapeHtml(cell)}</td>" }
                    "<tr class=\"$rowClass\">$cells</tr>"
                }
            }
            val footerRow = if (payload.totalsRow.isNotEmpty()) {
                val fCells = payload.totalsRow.joinToString("") { cell -> "<td>${escapeHtml(cell)}</td>" }
                "<tfoot><tr>$fCells</tr></tfoot>"
            } else ""

            """
            <div class="section-title">الجدول التفصيلي (${payload.totalRowCount} سجل)</div>
            <table class="data-table">
                <thead><tr>$headers</tr></thead>
                <tbody>$bodyRows</tbody>
                $footerRow
            </table>
            """.trimIndent()
        } else ""

        val breakdownHtml = if (payload.breakdown.isNotEmpty()) {
            val bRows = payload.breakdown.joinToString("\n") { item ->
                val barColor = if (item.isWarning) "#DC2626" else "#0D6B42"
                val pct = String.format(Locale.ENGLISH, "%.1f", item.sharePercent)
                val budgetInfo = if (!item.budgetLimitFormatted.isNullOrBlank() && item.budgetUsagePercent != null) {
                    "حد الميزانية: ${escapeHtml(item.budgetLimitFormatted)} (${String.format(Locale.ENGLISH, "%.0f", item.budgetUsagePercent)}%)"
                } else {
                    "-"
                }
                """
                <tr>
                    <td><strong>${escapeHtml(item.label)}</strong></td>
                    <td style="text-align:center;">${item.count}</td>
                    <td><strong>${escapeHtml(item.amountFormatted)}</strong></td>
                    <td>
                        <div style="display:flex;align-items:center;gap:6px;">
                            <div style="flex:1;background:#e5e7eb;height:6px;border-radius:4px;overflow:hidden;">
                                <div style="width:${item.sharePercent.coerceIn(0.0, 100.0)}%;background:$barColor;height:100%;"></div>
                            </div>
                            <span>$pct%</span>
                        </div>
                    </td>
                    <td>$budgetInfo</td>
                </tr>
                """.trimIndent()
            }
            """
            <div class="section-title">${escapeHtml(payload.breakdownTitle ?: "التفصيل والتوزيع التحليلي")}</div>
            <table class="data-table">
                <thead>
                    <tr>
                        <th>البند / الفئة</th>
                        <th style="text-align:center;">العدد</th>
                        <th>الإجمالي</th>
                        <th>النسبة</th>
                        <th>مؤشر الميزانية</th>
                    </tr>
                </thead>
                <tbody>$bRows</tbody>
            </table>
            """.trimIndent()
        } else ""

        val highlightsHtml = if (payload.highlights.isNotEmpty()) {
            val items = payload.highlights.joinToString("\n") { h -> "<li>${escapeHtml(h)}</li>" }
            """
            <div class="highlights-box">
                <div class="section-title" style="margin-top:0;">مؤشرات وتنبيهات التقرير</div>
                <ul>$items</ul>
            </div>
            """.trimIndent()
        } else ""

        val filterPills = buildList {
            add("الفترة: ${payload.dateRangeLabel}")
            payload.partyName?.let { add("الطرف: $it") }
            payload.cashBoxName?.let { add("الصندوق: $it") }
            payload.warehouseName?.let { add("المخزن: $it") }
            payload.categoryFilter?.let { add("التصنيف: $it") }
        }.joinToString(" ") { "<span class=\"filter-pill\">${escapeHtml(it)}</span>" }

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = payload.title,
            reportSubtitle = "${payload.subtitle} • تاريخ الإصدار: ${dateFormat.format(Date(payload.generatedAtMillis))}",
            filterPillsHtml = filterPills
        )

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss()}</style>
            </head>
            <body>
                $letterhead
                $kpiHtml
                $tableHtml
                $breakdownHtml
                $highlightsHtml
                ${buildFooterHtml(companyProfile)}
            </body>
            </html>
        """.trimIndent()
    }
}
