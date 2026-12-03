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
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LanguagePreferences
import com.example.localization.displayTitle
import com.example.ui.components.reports.ReportSortOrder
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExportHelper {

    private val dateFormatThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH) }
    private val currencyFormatThreadLocal = ThreadLocal.withInitial { DecimalFormat("#,##0.##") }
    private val dateFormat: SimpleDateFormat get() = dateFormatThreadLocal.get()!!
    private val currencyFormat: DecimalFormat get() = currencyFormatThreadLocal.get()!!

    private fun resolveIsEnglish(context: Context): Boolean {
        val prefs = LanguagePreferences(context)
        return LanguagePreferences.isEnglishActive(prefs.language.value, context)
    }

    fun printTransactionsReport(
        activity: Activity,
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        title: String? = null,
        currencySymbol: String = "ر.ي",
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val resolvedTitle = title ?: AppStrings.tr(isEnglish, "كشف العمليات المالية", "Financial Transactions Statement")
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTransactionsHtml(
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            title = resolvedTitle,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            sortOrder = sortOrder,
            isEnglish = isEnglish
        )
        printHtml(activity, html, resolvedTitle)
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
        currencySymbol: String = "ر.ي",
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = resolveIsEnglish(activity)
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
            logoDataUri = prefs.getLogoDataUri(),
            sortOrder = sortOrder,
            isEnglish = isEnglish
        )
        printHtml(activity, html, reportTitle)
    }

    fun printPartyStatement(
        activity: Activity,
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.ي",
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildPartyHtml(
            party = party,
            transactions = transactions,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            sortOrder = sortOrder,
            isEnglish = isEnglish
        )
        val jobTitle = if (isEnglish) "Statement_${party.name}" else "كشف_حساب_${party.name}"
        printHtml(activity, html, jobTitle)
    }

    fun printTrialBalanceReport(
        activity: Activity,
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String = "ر.ي",
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTrialBalanceHtml(
            parties = parties,
            transactions = transactions,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            isEnglish = isEnglish
        )
        printHtml(activity, html, if (isEnglish) "Parties_Trial_Balance" else "ميزان_أرصدة_الأطراف")
    }

    fun printTransactionVoucher(
        activity: Activity,
        transaction: TransactionRecord,
        party: Party?,
        cashBox: CashBox?,
        currencySymbol: String = "ر.ي",
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildTransactionVoucherHtml(
            tx = transaction,
            party = party,
            cashBox = cashBox,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            isEnglish = isEnglish
        )
        val title = if (isEnglish) {
            when (transaction.type) {
                TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> "Receipt_Voucher_${transaction.id}"
                TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> "Payment_Voucher_${transaction.id}"
                TransactionType.TRANSFER -> "Transfer_Notice_${transaction.id}"
                TransactionType.PRODUCT_SALE -> "Sales_Invoice_${transaction.id}"
                TransactionType.PRODUCT_PURCHASE -> "Purchase_Invoice_${transaction.id}"
                else -> "Journal_Voucher_${transaction.id}"
            }
        } else {
            when (transaction.type) {
                TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> "سند_قبض_${transaction.id}"
                TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> "سند_صرف_${transaction.id}"
                TransactionType.TRANSFER -> "إشعار_تحويل_${transaction.id}"
                TransactionType.PRODUCT_SALE -> "فاتورة_مبيعات_${transaction.id}"
                TransactionType.PRODUCT_PURCHASE -> "فاتورة_مشتريات_${transaction.id}"
                else -> "سند_قيد_${transaction.id}"
            }
        }
        printHtml(activity, html, title)
    }

    fun printGeneralTrialBalancePdf(
        activity: Activity,
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String = "ر.ي",
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildGeneralTrialBalanceHtml(
            trialBalance = trialBalance,
            summary = summary,
            currencySymbol = currencySymbol,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            isEnglish = isEnglish
        )
        printHtml(activity, html, if (isEnglish) "General_Trial_Balance" else "ميزان_المراجعة_العام_والقوائم_المالية")
    }

    fun printStructuredChatReport(
        activity: Activity,
        payload: com.example.ai.ChatReportPayload,
        isEnglish: Boolean = resolveIsEnglish(activity)
    ) {
        val prefs = CompanyProfilePreferences(activity)
        val html = buildStructuredChatReportHtml(
            payload = payload,
            companyProfile = prefs.getProfile(),
            logoDataUri = prefs.getLogoDataUri(),
            isEnglish = isEnglish
        )
        val safeTitle = payload.title.replace(Regex("[^a-zA-Z0-9\\u0600-\\u06FF_]"), "_").ifBlank {
            if (isEnglish) "Financial_Report" else "تقرير_مالي"
        }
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

    private fun sharedReportCss(isEnglish: Boolean = false): String {
        val dir = if (isEnglish) "ltr" else "rtl"
        val startAlign = if (isEnglish) "left" else "right"
        val endAlign = if (isEnglish) "right" else "left"
        return """
        @page { size: A4 portrait; margin: 10mm; }
        * { box-sizing: border-box; }
        body {
            font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
            margin: 0;
            padding: 6px 8px;
            direction: $dir;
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
            text-align: $startAlign;
        }
        .letterhead-report {
            width: 45%;
            text-align: $endAlign;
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
            margin-$endAlign: 5px;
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
        .highlights-box ul { margin: 4px 0 0 0; padding-$startAlign: 16px; }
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
            text-align: $startAlign;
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
    }

    private fun buildLetterheadHtml(
        profile: CompanyProfile,
        logoDataUri: String?,
        reportTitle: String,
        reportSubtitle: String,
        filterPillsHtml: String = "",
        isEnglish: Boolean = false
    ): String {
        val defaultAppName = AppStrings.tr(isEnglish, "شركة المغز للتجارة", "Al-Maghz Trading Co.")
        val displayCompanyName = profile.companyName.ifBlank { defaultAppName }
        val taglineText = profile.tagline.ifBlank {
            if (profile.companyName.isNotBlank()) {
                AppStrings.tr(isEnglish, "نظام المحاسبة الذكي", "Smart Accounting System")
            } else {
                AppStrings.tr(isEnglish, "النظام المحاسبي المتكامل", "Integrated Accounting System")
            }
        }
        val contactParts = buildList {
            if (profile.phone.isNotBlank()) add("${AppStrings.tr(isEnglish, "هاتف:", "Tel:")} ${escapeHtml(profile.phone)}")
            if (profile.email.isNotBlank()) add(escapeHtml(profile.email))
            if (profile.address.isNotBlank()) add(escapeHtml(profile.address))
            if (profile.taxNumber.isNotBlank()) add("${AppStrings.tr(isEnglish, "الرقم الضريبي:", "Tax ID:")} ${escapeHtml(profile.taxNumber)}")
        }
        val contactHtml = if (contactParts.isNotEmpty()) {
            "<div class=\"company-contact\">${contactParts.joinToString(" • ")}</div>"
        } else ""

        val logoHtml = if (logoDataUri != null) {
            "<img src=\"$logoDataUri\" alt=\"${AppStrings.tr(isEnglish, "شعار الشركة", "Company Logo")}\" class=\"company-logo\" />"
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

    private fun buildFooterHtml(profile: CompanyProfile, isEnglish: Boolean = false): String {
        val defaultOrg = AppStrings.tr(isEnglish, "شركة المغز للتجارة", "Al-Maghz Trading Co.")
        val org = profile.companyName.ifBlank { defaultOrg }
        val customNote = profile.footerNote.takeIf { it.isNotBlank() }?.let {
            "<div style=\"font-weight: bold; color: #0D6B42; margin-bottom: 3px;\">${escapeHtml(it)}</div>"
        } ?: ""
        val issuedBy = AppStrings.tr(
            isEnglish,
            "تقرير صادر عن ${escapeHtml(org)} • نظام محاسبي الذكي",
            "Generated by ${escapeHtml(org)} • Smart Accountant System"
        )
        return """
            <div class="footer">
                $customNote
                <div>$issuedBy</div>
            </div>
        """.trimIndent()
    }

    private data class ComputedCustomRow(
        val index: Int,
        val tx: TransactionRecord,
        val debit: Double,
        val credit: Double,
        val runningCumulative: Double
    )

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
        currencySymbol: String = "ر.ي",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null,
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = false
    ): String {
        val rows = StringBuilder()
        var runningCumulative = 0.0
        val chronological = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))

        var totalDebit = 0.0
        var totalCredit = 0.0

        val computed = chronological.mapIndexed { i, tx ->
            val isDebit = tx.type in listOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.PRODUCT_SALE)
            val debit = if (isDebit) tx.amount else 0.0
            val credit = if (!isDebit && tx.type != TransactionType.TRANSFER) tx.amount else 0.0

            totalDebit += debit
            totalCredit += credit
            runningCumulative += (debit - credit)
            ComputedCustomRow(i + 1, tx, debit, credit, runningCumulative)
        }

        val displayRows = when (sortOrder) {
            ReportSortOrder.NEWEST -> computed.asReversed()
            ReportSortOrder.OLDEST -> computed
            ReportSortOrder.HIGHEST_AMOUNT -> computed.sortedByDescending { it.tx.amount }
            ReportSortOrder.REFERENCE_ASC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = true)
                    if (refCmp != 0) refCmp else a.tx.timestamp.compareTo(b.tx.timestamp)
                }
            )
            ReportSortOrder.REFERENCE_DESC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = false)
                    if (refCmp != 0) refCmp else b.tx.timestamp.compareTo(a.tx.timestamp)
                }
            )
        }

        displayRows.forEach { item ->
            val tx = item.tx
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
            val refStr = tx.referenceNumber.ifBlank { "-" }
            val txCurr = tx.currency.ifBlank { currencySymbol }
            val typeLabel = tx.type.displayTitle(isEnglish)

            val debitStr = if (item.debit > 0) "${currencyFormat.format(item.debit)} $txCurr" else if (tx.type == TransactionType.TRANSFER) "${currencyFormat.format(tx.amount)} $txCurr (${AppStrings.tr(isEnglish, "تحويل", "Transfer")})" else "-"
            val creditStr = if (item.credit > 0) "${currencyFormat.format(item.credit)} $txCurr" else "-"
            val cumStr = "${currencyFormat.format(item.runningCumulative)} $currencySymbol"

            rows.append("""
                <tr>
                    <td style="text-align:center;">${item.index}</td>
                    <td style="text-align:center;color:#0D6B42;font-weight:bold;">#${tx.id}</td>
                    <td style="text-align:center;font-weight:bold;color:#1e40af;">${escapeHtml(refStr)}</td>
                    <td>${escapeHtml(dateStr)}</td>
                    <td><span class="badge">${escapeHtml(typeLabel)}</span></td>
                    <td>${escapeHtml(categoryStr)}</td>
                    <td>${escapeHtml(partyName)}</td>
                    <td>${escapeHtml(boxLabel)}</td>
                    <td>${escapeHtml(tx.description.ifBlank { typeLabel })}</td>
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
                        <td><strong>${escapeHtml(type.displayTitle(isEnglish))}</strong></td>
                        <td style="text-align:center;">${list.size}</td>
                        <td style="text-align:center;">$pct%</td>
                        <td><strong>${currencyFormat.format(sum)} $currencySymbol</strong></td>
                    </tr>
                """.trimIndent())
            }

        val filterPills = """
            <span class="filter-pill">${AppStrings.tr(isEnglish, "الفترة:", "Period:")} ${escapeHtml(dateRangeText)}</span>
            <span class="filter-pill">${AppStrings.tr(isEnglish, "الحسابات:", "Accounts:")} ${escapeHtml(accountsText)}</span>
            <span class="filter-pill">${AppStrings.tr(isEnglish, "العمليات:", "Types:")} ${escapeHtml(typesText)}</span>
            <span class="filter-pill">${AppStrings.tr(isEnglish, "الترتيب:", "Sort:")} ${escapeHtml(sortOrder.displayTitle(isEnglish))}</span>
        """.trimIndent()

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = reportTitle,
            reportSubtitle = "${AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:")} ${dateFormat.format(Date())} • ${AppStrings.tr(isEnglish, "إجمالي الصفوف:", "Rows:")} ${transactions.size}",
            filterPillsHtml = filterPills,
            isEnglish = isEnglish
        )

        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss(isEnglish)}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي مدين (وارد / عليه)", "Total Debit (Inflow)")}</div>
                        <div class="metric-value debit">+${currencyFormat.format(totalDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي دائن (منصرف / له)", "Total Credit (Outflow)")}</div>
                        <div class="metric-value credit">-${currencyFormat.format(totalCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "صافي الرصيد", "Net Balance")}</div>
                        <div class="metric-value balance">${currencyFormat.format(netBalance)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "عدد العمليات", "Transactions")}</div>
                        <div class="metric-value">${transactions.size}</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>${AppStrings.tr(isEnglish, "السند", "Voucher")}</th>
                            <th>${AppStrings.referenceColumnHeader(isEnglish)}</th>
                            <th>${AppStrings.tr(isEnglish, "التاريخ والوقت", "Date & Time")}</th>
                            <th>${AppStrings.tr(isEnglish, "نوع الحركة", "Type")}</th>
                            <th>${AppStrings.tr(isEnglish, "التصنيف", "Category")}</th>
                            <th>${AppStrings.tr(isEnglish, "الطرف", "Party")}</th>
                            <th>${AppStrings.tr(isEnglish, "الصندوق / التحويل", "Cash Box / Transfer")}</th>
                            <th>${AppStrings.tr(isEnglish, "البيان والتفاصيل", "Description")}</th>
                            <th>${AppStrings.tr(isEnglish, "العملة", "Curr.")}</th>
                            <th>${AppStrings.tr(isEnglish, "مدين (وارد)", "Debit (In)")}</th>
                            <th>${AppStrings.tr(isEnglish, "دائن (منصرف)", "Credit (Out)")}</th>
                            <th>${AppStrings.tr(isEnglish, "الرصيد المتراكم", "Running Bal.")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="10" style="text-align: center;">${AppStrings.tr(isEnglish, "المجموع الكلي (${displayRows.size} عملية)", "Grand Total (${displayRows.size} entries)")}</td>
                            <td class="debit">${currencyFormat.format(totalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(totalCredit)} $currencySymbol</td>
                            <td class="balance">${currencyFormat.format(netBalance)} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                <div class="section-title">${AppStrings.tr(isEnglish, "ملخص التوزيع حسب نوع العملية", "Breakdown by Transaction Type")}</div>
                <table class="data-table" style="width: 75%;">
                    <thead>
                        <tr>
                            <th>${AppStrings.tr(isEnglish, "نوع العملية", "Type")}</th>
                            <th style="text-align:center;">${AppStrings.tr(isEnglish, "عدد الحركات", "Count")}</th>
                            <th style="text-align:center;">${AppStrings.tr(isEnglish, "النسبة", "Share")}</th>
                            <th>${AppStrings.tr(isEnglish, "الإجمالي", "Total")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        $typeBreakdownRows
                    </tbody>
                </table>

                ${buildFooterHtml(companyProfile, isEnglish)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTransactionsHtml(
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        title: String,
        currencySymbol: String = "ر.ي",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null,
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = false
    ): String {
        return buildCustomReportHtml(
            reportTitle = title,
            dateRangeText = AppStrings.tr(isEnglish, "كافة الفترات", "All Periods"),
            accountsText = AppStrings.tr(isEnglish, "كافة الحسابات", "All Accounts"),
            typesText = AppStrings.tr(isEnglish, "كافة العمليات", "All Types"),
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            totalInflow = transactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount },
            totalOutflow = transactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount },
            netBalance = transactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount } - transactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount },
            currencySymbol = currencySymbol,
            companyProfile = companyProfile,
            logoDataUri = logoDataUri,
            sortOrder = sortOrder,
            isEnglish = isEnglish
        )
    }

    internal fun buildPartyHtml(
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.ي",
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null,
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = false
    ): String {
        val rows = StringBuilder()
        val isCustomer = party.type == PartyType.CUSTOMER
        val chronological = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))

        var totalDebit = 0.0
        var totalCredit = 0.0
        var runningBalance = 0.0

        val computed = chronological.mapIndexed { i, tx ->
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
            ComputedCustomRow(i + 1, tx, debit, credit, runningBalance)
        }

        val displayRows = when (sortOrder) {
            ReportSortOrder.NEWEST -> computed.asReversed()
            ReportSortOrder.OLDEST -> computed
            ReportSortOrder.HIGHEST_AMOUNT -> computed.sortedByDescending { it.tx.amount }
            ReportSortOrder.REFERENCE_ASC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = true)
                    if (refCmp != 0) refCmp else a.tx.timestamp.compareTo(b.tx.timestamp)
                }
            )
            ReportSortOrder.REFERENCE_DESC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = false)
                    if (refCmp != 0) refCmp else b.tx.timestamp.compareTo(a.tx.timestamp)
                }
            )
        }

        displayRows.forEach { item ->
            val tx = item.tx
            val dateStr = dateFormat.format(Date(tx.timestamp))
            val boxName = tx.cashBoxId?.let { cashBoxes[it]?.name } ?: "-"
            val refStr = tx.referenceNumber.ifBlank { "-" }
            val balanceSide = if (isCustomer) {
                if (item.runningCumulative >= 0) AppStrings.tr(isEnglish, "عليه", "Dr") else AppStrings.tr(isEnglish, "له", "Cr")
            } else {
                if (item.runningCumulative >= 0) AppStrings.tr(isEnglish, "له", "Cr") else AppStrings.tr(isEnglish, "عليه", "Dr")
            }

            val debitStr = if (item.debit > 0) "${currencyFormat.format(item.debit)} $currencySymbol" else "-"
            val creditStr = if (item.credit > 0) "${currencyFormat.format(item.credit)} $currencySymbol" else "-"
            val balStr = "${currencyFormat.format(Math.abs(item.runningCumulative))} $currencySymbol ($balanceSide)"

            rows.append("""
                <tr>
                    <td style="text-align:center;">${item.index}</td>
                    <td style="text-align:center;font-weight:bold;color:#1e40af;">${escapeHtml(refStr)}</td>
                    <td>${escapeHtml(dateStr)}</td>
                    <td>${escapeHtml(tx.description.ifBlank { tx.type.displayTitle(isEnglish) })}</td>
                    <td>${escapeHtml(boxName)}</td>
                    <td class="debit">$debitStr</td>
                    <td class="credit">$creditStr</td>
                    <td class="balance">$balStr</td>
                </tr>
            """.trimIndent())
        }

        val partyTypeLabel = if (isCustomer) {
            AppStrings.tr(isEnglish, "عميل (مدين)", "Customer (Receivable)")
        } else {
            AppStrings.tr(isEnglish, "مورد (دائن)", "Supplier (Payable)")
        }
        val balanceDesc = if (isCustomer) {
            if (party.balance >= 0) {
                AppStrings.tr(isEnglish, "ما لنا عنده (دين عليه): ${currencyFormat.format(party.balance)} $currencySymbol", "Receivable Due: ${currencyFormat.format(party.balance)} $currencySymbol")
            } else {
                AppStrings.tr(isEnglish, "ما له علينا: ${currencyFormat.format(-party.balance)} $currencySymbol", "Credit Balance: ${currencyFormat.format(-party.balance)} $currencySymbol")
            }
        } else {
            if (party.balance >= 0) {
                AppStrings.tr(isEnglish, "ما له علينا (دين له): ${currencyFormat.format(party.balance)} $currencySymbol", "Payable Due: ${currencyFormat.format(party.balance)} $currencySymbol")
            } else {
                AppStrings.tr(isEnglish, "ما لنا عنده: ${currencyFormat.format(-party.balance)} $currencySymbol", "Debit Advance: ${currencyFormat.format(-party.balance)} $currencySymbol")
            }
        }

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = AppStrings.tr(isEnglish, "كشف حساب: ${party.name}", "Account Statement: ${party.name}"),
            reportSubtitle = "${AppStrings.tr(isEnglish, "نوع الطرف:", "Type:")} $partyTypeLabel | ${AppStrings.tr(isEnglish, "الهاتف:", "Phone:")} ${party.phone.ifBlank { AppStrings.tr(isEnglish, "غير مسجل", "N/A") }} | ${dateFormat.format(Date())}",
            filterPillsHtml = "<span class=\"filter-pill\">${AppStrings.tr(isEnglish, "الرصيد النهائي:", "Final Balance:")} ${escapeHtml(balanceDesc)}</span> <span class=\"filter-pill\">${AppStrings.tr(isEnglish, "عدد العمليات:", "Entries:")} ${transactions.size}</span>",
            isEnglish = isEnglish
        )
        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss(isEnglish)}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي مدين (عليه)", "Total Debit")}</div>
                        <div class="metric-value debit">${currencyFormat.format(totalDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي دائن (له)", "Total Credit")}</div>
                        <div class="metric-value credit">${currencyFormat.format(totalCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "الرصيد الصافي", "Net Balance")}</div>
                        <div class="metric-value balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>${AppStrings.referenceColumnHeader(isEnglish)}</th>
                            <th>${AppStrings.tr(isEnglish, "التاريخ والوقت", "Date & Time")}</th>
                            <th>${AppStrings.tr(isEnglish, "البيان والتفاصيل", "Details")}</th>
                            <th>${AppStrings.tr(isEnglish, "الصندوق", "Cash Box")}</th>
                            <th>${AppStrings.tr(isEnglish, "مدين (عليه)", "Debit")}</th>
                            <th>${AppStrings.tr(isEnglish, "دائن (له)", "Credit")}</th>
                            <th>${AppStrings.tr(isEnglish, "الرصيد", "Balance")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="5" style="text-align: center;">${AppStrings.tr(isEnglish, "المجموع الكلي", "Grand Total")}</td>
                            <td class="debit">${currencyFormat.format(totalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(totalCredit)} $currencySymbol</td>
                            <td class="balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile, isEnglish)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTrialBalanceHtml(
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null,
        isEnglish: Boolean = false
    ): String {
        val txByParty = transactions.groupBy { it.partyId }
        val rows = StringBuilder()

        var totalCustDebit = 0.0
        var totalSuppCredit = 0.0
        var grandTotalDebit = 0.0
        var grandTotalCredit = 0.0

        parties.sortedWith(compareBy({ it.type }, { -Math.abs(it.balance) })).forEachIndexed { index, party ->
            val isCustomer = party.type == PartyType.CUSTOMER
            val partyTypeLabel = if (isCustomer) AppStrings.tr(isEnglish, "عميل (مدين)", "Customer") else AppStrings.tr(isEnglish, "مورد (دائن)", "Supplier")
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
                party.balance > 0 -> if (isCustomer) AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us") else AppStrings.tr(isEnglish, "له (علينا له)", "Owed To")
                party.balance < 0 -> if (isCustomer) AppStrings.tr(isEnglish, "له (دائن لنا)", "Credit Bal.") else AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us")
                else -> AppStrings.tr(isEnglish, "خالص (0.00)", "Settled (0.00)")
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
        val netPositionText = if (netMarketPosition >= 0) {
            AppStrings.tr(isEnglish, "فائض مستحقات لنا بالسوق", "Net Market Receivable")
        } else {
            AppStrings.tr(isEnglish, "عجز التزامات علينا للموردين", "Net Market Payable")
        }

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = AppStrings.tr(isEnglish, "ميزان أرصدة الحسابات والأطراف", "Parties Balances & Trial Balance"),
            reportSubtitle = "${AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:")} ${dateFormat.format(Date())} • ${AppStrings.tr(isEnglish, "عدد الأطراف:", "Parties:")} ${parties.size}",
            isEnglish = isEnglish
        )
        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss(isEnglish)}</style>
            </head>
            <body>
                $letterhead

                <div class="metrics-container">
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي ديون العملاء (لنا عندهم)", "Total Customer Receivables")}</div>
                        <div class="metric-value debit">${currencyFormat.format(totalCustDebit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي التزامات الموردين (علينا لهم)", "Total Supplier Payables")}</div>
                        <div class="metric-value credit">${currencyFormat.format(totalSuppCredit)} $currencySymbol</div>
                    </div>
                    <div class="metric-box">
                        <div class="metric-title">${AppStrings.tr(isEnglish, "صافي مركز ديون السوق", "Net Debt Position")} ($netPositionText)</div>
                        <div class="metric-value balance">${currencyFormat.format(Math.abs(netMarketPosition))} $currencySymbol</div>
                    </div>
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>${AppStrings.tr(isEnglish, "اسم الطرف", "Party Name")}</th>
                            <th>${AppStrings.tr(isEnglish, "النوع", "Type")}</th>
                            <th>${AppStrings.tr(isEnglish, "الهاتف", "Phone")}</th>
                            <th>${AppStrings.tr(isEnglish, "إجمالي مدين (عليه)", "Total Debit")}</th>
                            <th>${AppStrings.tr(isEnglish, "إجمالي دائن (له)", "Total Credit")}</th>
                            <th>${AppStrings.tr(isEnglish, "الرصيد الصافي", "Net Balance")}</th>
                            <th>${AppStrings.tr(isEnglish, "حالة الرصيد", "Status")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rows
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="4" style="text-align: center;">${AppStrings.tr(isEnglish, "إجمالي حركة العمليات", "Grand Total Activity")}</td>
                            <td class="debit">${currencyFormat.format(grandTotalDebit)} $currencySymbol</td>
                            <td class="credit">${currencyFormat.format(grandTotalCredit)} $currencySymbol</td>
                            <td class="balance" colspan="2">${currencyFormat.format(Math.abs(netMarketPosition))} $currencySymbol</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile, isEnglish)}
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
        logoDataUri: String? = null,
        isEnglish: Boolean = false
    ): String {
        val (voucherTitle, titleColor, personLabel) = when (tx.type) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> Triple(
                AppStrings.tr(isEnglish, "سند قبض مالي", "Cash Receipt Voucher"),
                "#1B8755",
                AppStrings.tr(isEnglish, "استلمنا من السيد / الجهة", "Received From")
            )
            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> Triple(
                AppStrings.tr(isEnglish, "سند صرف مالي", "Cash Payment Voucher"),
                "#D32F2F",
                AppStrings.tr(isEnglish, "يصرف إلى السيد / الجهة", "Paid To")
            )
            TransactionType.TRANSFER -> Triple(
                AppStrings.tr(isEnglish, "إشعار تحويل نقدية", "Cash Transfer Notice"),
                "#00897B",
                AppStrings.tr(isEnglish, "الطرف المستفيد / المحول إليه", "Beneficiary / Target")
            )
            TransactionType.CUSTOMER_NEW_DEBIT -> Triple(
                AppStrings.tr(isEnglish, "سند رصيد افتتاحي / عميل", "Customer Opening Balance Voucher"),
                "#1976D2",
                AppStrings.tr(isEnglish, "رصيد افتتاحي على العميل", "Debited Customer Account")
            )
            TransactionType.SUPPLIER_NEW_CREDIT -> Triple(
                AppStrings.tr(isEnglish, "سند قيد مشتريات / ذمة دائنة", "Supplier Payable Voucher"),
                "#C2185B",
                AppStrings.tr(isEnglish, "قيد لصالح المورد", "Credited Supplier Account")
            )
            TransactionType.SETTLEMENT -> Triple(
                AppStrings.tr(isEnglish, "سند تسوية حساب", "Account Settlement Voucher"),
                "#7B1FA2",
                AppStrings.tr(isEnglish, "تسوية حساب السيد", "Account Settlement For")
            )
            TransactionType.PRODUCT_SALE -> Triple(
                AppStrings.tr(isEnglish, "فاتورة / سند مبيعات", "Sales Invoice / Voucher"),
                "#0D6B42",
                AppStrings.tr(isEnglish, "العميل / المشتري", "Customer / Buyer")
            )
            TransactionType.PRODUCT_PURCHASE -> Triple(
                AppStrings.tr(isEnglish, "فاتورة / سند مشتريات", "Purchase Invoice / Voucher"),
                "#1565C0",
                AppStrings.tr(isEnglish, "المورد / البائع", "Supplier / Seller")
            )
        }

        val formattedDate = dateFormat.format(Date(tx.timestamp))
        val partyName = party?.name ?: AppStrings.tr(isEnglish, "نقدي - بدون جهة محددة", "Cash / Walk-in")
        val partyPhone = party?.phone?.ifBlank { "-" } ?: "-"
        val partyTypeStr = party?.type?.displayTitle(isEnglish) ?: "-"
        val boxName = cashBox?.name ?: AppStrings.tr(isEnglish, "الخزينة الرئيسية", "Main Cash Box")
        val desc = tx.description.ifBlank { tx.type.displayTitle(isEnglish) }
        val categoryStr = tx.category.ifBlank { AppStrings.tr(isEnglish, "عام", "General") }
        val refValue = tx.referenceNumber.ifBlank { "-" }

        val defaultOrg = AppStrings.tr(isEnglish, "شركة المغز للتجارة", "Al-Maghz Trading Co.")
        val orgName = companyProfile.companyName.ifBlank { defaultOrg }
        val orgTagline = companyProfile.tagline.ifBlank { AppStrings.tr(isEnglish, "النظام المحاسبي المتكامل", "Integrated Accounting System") }
        val orgContact = listOfNotNull(
            companyProfile.phone.takeIf { it.isNotBlank() },
            companyProfile.taxNumber.takeIf { it.isNotBlank() }?.let { "${AppStrings.tr(isEnglish, "ضريبي:", "Tax ID:")} $it" }
        ).joinToString(" • ")
        val logoHtml = if (logoDataUri != null) {
            "<img src=\"$logoDataUri\" alt=\"Logo\" style=\"max-height:46px;max-width:86px;border-radius:6px;object-fit:contain;margin-${if (isEnglish) "right" else "left"}:8px;\" />"
        } else ""
        val customFooter = companyProfile.footerNote.ifBlank {
            AppStrings.tr(
                isEnglish,
                "تم إصدار هذا السند إلكترونياً عبر $orgName • صالح ومعتمد لإثبات الحركة المالية",
                "Electronically issued by $orgName • Valid official financial voucher"
            )
        }
        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""
        val bodyDir = if (isEnglish) "ltr" else "rtl"
        val endAlign = if (isEnglish) "right" else "left"

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="utf-8">
                <style>
                    @page { size: A4 portrait; margin: 12mm; }
                    body {
                        font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                        margin: 10px;
                        direction: $bodyDir;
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
                    .voucher-number { font-size: 13px; font-weight: bold; color: #555; text-align: $endAlign; }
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
                            <td style="width: 28%; text-align: $endAlign;">
                                <div class="voucher-number">${AppStrings.tr(isEnglish, "رقم السند:", "Voucher #:")} #${tx.id}</div>
                                <div style="font-size: 12px; font-weight: bold; color: #1e40af; margin-top: 2px;">${AppStrings.referenceLongColumnHeader(isEnglish)}: ${escapeHtml(refValue)}</div>
                                <div style="font-size: 11px; color: #666; margin-top: 4px;">${AppStrings.tr(isEnglish, "التاريخ:", "Date:")} $formattedDate</div>
                            </td>
                        </tr>
                    </table>

                    <div class="amount-box">
                        <div class="amount-label">${AppStrings.tr(isEnglish, "المبلغ المطلوب / المقبوض:", "Voucher Amount:")}</div>
                        <div class="amount-value">${currencyFormat.format(tx.amount)} $currencySymbol</div>
                    </div>

                    <table class="details-table">
                        <tr>
                            <td class="label-col">${AppStrings.referenceLongColumnHeader(isEnglish)}:</td>
                            <td><strong>${escapeHtml(refValue)}</strong></td>
                        </tr>
                        <tr>
                            <td class="label-col">$personLabel:</td>
                            <td><strong>${escapeHtml(partyName)}</strong> (${AppStrings.tr(isEnglish, "صفة الحساب:", "Type:")} $partyTypeStr | ${AppStrings.tr(isEnglish, "الهاتف:", "Phone:")} ${escapeHtml(partyPhone)})</td>
                        </tr>
                        <tr>
                            <td class="label-col">${AppStrings.tr(isEnglish, "الصندوق / الحساب المالي:", "Cash Box / Account:")}</td>
                            <td>${escapeHtml(boxName)}</td>
                        </tr>
                        <tr>
                            <td class="label-col">${AppStrings.tr(isEnglish, "التصنيف المحاسبي:", "Category:")}</td>
                            <td>${escapeHtml(categoryStr)}</td>
                        </tr>
                        <tr>
                            <td class="label-col">${AppStrings.tr(isEnglish, "البيان والشرح:", "Description / Notes:")}</td>
                            <td><strong>${escapeHtml(desc)}</strong></td>
                        </tr>
                    </table>

                    <div class="signatures">
                        <div class="sig-box">${AppStrings.tr(isEnglish, "توقيع المستلم", "Receiver Signature")}</div>
                        <div class="sig-box">${AppStrings.tr(isEnglish, "توقيع المحاسب / أمين الصندوق", "Accountant / Cashier")}</div>
                        <div class="sig-box">${AppStrings.tr(isEnglish, "الختم والاعتماد", "Stamp & Approval")}</div>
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
        logoDataUri: String? = null,
        isEnglish: Boolean = false
    ): String {
        val currentDate = dateFormat.format(Date())
        val totalDebit = trialBalance.sumOf { it.totalDebit }
        val totalCredit = trialBalance.sumOf { it.totalCredit }
        val isBalanced = Math.abs(totalDebit - totalCredit) < 0.01

        val rowsHtml = StringBuilder()
        val nameAlign = if (isEnglish) "left" else "right"
        trialBalance.forEachIndexed { index, row ->
            val status = if (row.netDebit > 0) AppStrings.tr(isEnglish, "مدين", "Debit") else if (row.netCredit > 0) AppStrings.tr(isEnglish, "دائن", "Credit") else AppStrings.tr(isEnglish, "متزن", "Even")
            rowsHtml.append("""
                <tr>
                    <td style="text-align:center;">${index + 1}</td>
                    <td style="text-align: $nameAlign; font-weight: bold;">${escapeHtml(row.accountName)}</td>
                    <td><span class="badge">${escapeHtml(row.category.displayTitle(isEnglish))}</span></td>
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
                    <div class="metric-title">${AppStrings.tr(isEnglish, "إجمالي الأصول", "Total Assets")}</div>
                    <div class="metric-value debit">${currencyFormat.format(summary.totalAssets)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">${AppStrings.tr(isEnglish, "الخصوم والالتزامات", "Liabilities")}</div>
                    <div class="metric-value credit">${currencyFormat.format(summary.totalLiabilities)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">${AppStrings.tr(isEnglish, "رأس المال العامل", "Working Capital")}</div>
                    <div class="metric-value" style="color: #1E40AF;">${currencyFormat.format(summary.workingCapital)} $currencySymbol</div>
                </div>
                <div class="metric-box">
                    <div class="metric-title">${AppStrings.tr(isEnglish, "صافي الربح التشغيلي", "Net Operating Profit")}</div>
                    <div class="metric-value" style="color: ${if (summary.netProfit >= 0) "#10B981" else "#EF4444"};">${currencyFormat.format(summary.netProfit)} $currencySymbol</div>
                </div>
            </div>
        """.trimIndent() else ""

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = AppStrings.tr(isEnglish, "ميزان المراجعة العام والقوائم المالية", "General Trial Balance & Financial Statements"),
            reportSubtitle = "${AppStrings.tr(isEnglish, "نظام القيد المزدوج المتكامل", "Double-Entry Accounting System")} • ${AppStrings.tr(isEnglish, "تاريخ الإصدار:", "Issued:")} $currentDate",
            isEnglish = isEnglish
        )
        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="UTF-8">
                <style>${sharedReportCss(isEnglish)}</style>
            </head>
            <body>
                $letterhead
                $kpiSection

                <div style="padding: 8px; border-radius: 6px; text-align: center; font-weight: bold; font-size: 11px; margin-bottom: 10px; background: ${if (isBalanced) "#ECFDF5; color: #065F46; border: 1px solid #A7F3D0;" else "#FEF2F2; color: #991B1B; border: 1px solid #FECACA;"}">
                    ${if (isBalanced) AppStrings.tr(isEnglish, "حالة الميزان: متوازن محاسبياً 100% (مجموع المدين يطابق مجموع الدائن تماماً) ✓", "Trial Balance Status: 100% Balanced (Total Debit matches Total Credit) ✓") else AppStrings.tr(isEnglish, "حالة الميزان: يوجد فارق غير متوازن قدره ${currencyFormat.format(Math.abs(totalDebit - totalCredit))} $currencySymbol ⚠", "Trial Balance Status: Unbalanced difference of ${currencyFormat.format(Math.abs(totalDebit - totalCredit))} $currencySymbol ⚠")}
                </div>

                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>${AppStrings.tr(isEnglish, "اسم الحساب", "Account Name")}</th>
                            <th>${AppStrings.tr(isEnglish, "التصنيف", "Category")}</th>
                            <th>${AppStrings.tr(isEnglish, "مجموع مدين", "Total Debit")}</th>
                            <th>${AppStrings.tr(isEnglish, "مجموع دائن", "Total Credit")}</th>
                            <th>${AppStrings.tr(isEnglish, "صافي مدين", "Net Debit")}</th>
                            <th>${AppStrings.tr(isEnglish, "صافي دائن", "Net Credit")}</th>
                            <th>${AppStrings.tr(isEnglish, "الحالة", "Status")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        $rowsHtml
                    </tbody>
                    <tfoot>
                        <tr>
                            <td colspan="3" style="text-align: $nameAlign;">${AppStrings.tr(isEnglish, "الإجمالي العام المتطابق:", "Matched Grand Total:")}</td>
                            <td class="debit">${currencyFormat.format(totalDebit)}</td>
                            <td class="credit">${currencyFormat.format(totalCredit)}</td>
                            <td colspan="2" style="font-weight: bold;">${if (isBalanced) AppStrings.tr(isEnglish, "متوازن 0.00 ✓", "Balanced 0.00 ✓") else currencyFormat.format(Math.abs(totalDebit - totalCredit))}</td>
                            <td>-</td>
                        </tr>
                    </tfoot>
                </table>

                ${buildFooterHtml(companyProfile, isEnglish)}
            </body>
            </html>
        """.trimIndent()
    }

    internal fun buildStructuredChatReportHtml(
        payload: com.example.ai.ChatReportPayload,
        companyProfile: CompanyProfile = CompanyProfile(),
        logoDataUri: String? = null,
        isEnglish: Boolean = false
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
                "<tr><td colspan=\"${payload.columns.size}\" style=\"text-align:center;color:#666;\">${AppStrings.tr(isEnglish, "لا توجد صفوف مطابقة للفلتر المحدد.", "No matching records found.")}</td></tr>"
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
            <div class="section-title">${AppStrings.tr(isEnglish, "الجدول التفصيلي (${payload.totalRowCount} سجل)", "Detailed Ledger Table (${payload.totalRowCount} records)")}</div>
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
                    "${AppStrings.tr(isEnglish, "حد الميزانية:", "Budget Limit:")} ${escapeHtml(item.budgetLimitFormatted)} (${String.format(Locale.ENGLISH, "%.0f", item.budgetUsagePercent)}%)"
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
            <div class="section-title">${escapeHtml(payload.breakdownTitle ?: AppStrings.tr(isEnglish, "التفصيل والتوزيع التحليلي", "Analytical Breakdown"))}</div>
            <table class="data-table">
                <thead>
                    <tr>
                        <th>${AppStrings.tr(isEnglish, "البند / الفئة", "Category / Item")}</th>
                        <th style="text-align:center;">${AppStrings.tr(isEnglish, "العدد", "Count")}</th>
                        <th>${AppStrings.tr(isEnglish, "الإجمالي", "Total")}</th>
                        <th>${AppStrings.tr(isEnglish, "النسبة", "Share")}</th>
                        <th>${AppStrings.tr(isEnglish, "مؤشر الميزانية", "Budget Status")}</th>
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
                <div class="section-title" style="margin-top:0;">${AppStrings.tr(isEnglish, "مؤشرات وتنبيهات التقرير", "Report Highlights & Insights")}</div>
                <ul>$items</ul>
            </div>
            """.trimIndent()
        } else ""

        val filterPills = buildList {
            add("${AppStrings.tr(isEnglish, "الفترة:", "Period:")} ${payload.dateRangeLabel}")
            payload.partyName?.let { add("${AppStrings.tr(isEnglish, "الطرف:", "Party:")} $it") }
            payload.cashBoxName?.let { add("${AppStrings.tr(isEnglish, "الصندوق:", "Cash Box:")} $it") }
            payload.warehouseName?.let { add("${AppStrings.tr(isEnglish, "المخزن:", "Warehouse:")} $it") }
            payload.categoryFilter?.let { add("${AppStrings.tr(isEnglish, "التصنيف:", "Category:")} $it") }
            payload.referenceFilter?.let { add("${AppStrings.referenceColumnHeader(isEnglish)}: $it") }
        }.joinToString(" ") { "<span class=\"filter-pill\">${escapeHtml(it)}</span>" }

        val letterhead = buildLetterheadHtml(
            profile = companyProfile,
            logoDataUri = logoDataUri,
            reportTitle = payload.title,
            reportSubtitle = "${payload.subtitle} • ${AppStrings.tr(isEnglish, "تاريخ الإصدار:", "Issued:")} ${dateFormat.format(Date(payload.generatedAtMillis))}",
            filterPillsHtml = filterPills,
            isEnglish = isEnglish
        )
        val dirAttr = if (isEnglish) "dir=\"ltr\" lang=\"en\"" else "dir=\"rtl\" lang=\"ar\""

        return """
            <!DOCTYPE html>
            <html $dirAttr>
            <head>
                <meta charset="utf-8">
                <style>${sharedReportCss(isEnglish)}</style>
            </head>
            <body>
                $letterhead
                $kpiHtml
                $tableHtml
                $breakdownHtml
                $highlightsHtml
                ${buildFooterHtml(companyProfile, isEnglish)}
            </body>
            </html>
        """.trimIndent()
    }
}
