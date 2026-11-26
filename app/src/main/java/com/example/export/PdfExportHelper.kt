package com.example.export

import android.app.Activity
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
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
        val html = buildTransactionsHtml(transactions, parties, cashBoxes, title, currencySymbol)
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
        val html = buildCustomReportHtml(
            reportTitle,
            dateRangeText,
            accountsText,
            typesText,
            transactions,
            parties,
            cashBoxes,
            totalInflow,
            totalOutflow,
            netBalance,
            currencySymbol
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
        val html = buildPartyHtml(party, transactions, cashBoxes, currencySymbol)
        printHtml(activity, html, "كشف_حساب_${party.name}")
    }

    fun printTrialBalanceReport(
        activity: Activity,
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String = "ر.س"
    ) {
        val html = buildTrialBalanceHtml(parties, transactions, currencySymbol)
        printHtml(activity, html, "ميزان_أرصدة_الأطراف")
    }

    fun printTransactionVoucher(
        activity: Activity,
        transaction: TransactionRecord,
        party: Party?,
        cashBox: CashBox?,
        currencySymbol: String = "ر.س"
    ) {
        val html = buildTransactionVoucherHtml(transaction, party, cashBox, currencySymbol)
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
        webView.loadDataWithBaseURL(null, html, "text/html; charset=UTF-8", "UTF-8", null)
    }

    private fun buildCustomReportHtml(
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
                    <td>$dateStr</td>
                    <td><span class="badge">${tx.type.titleAr}</span></td>
                    <td>$categoryStr</td>
                    <td>$partyName</td>
                    <td>$boxLabel</td>
                    <td>${tx.description.ifBlank { tx.type.titleAr }}</td>
                    <td style="text-align:center;">$txCurr</td>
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
                        <td><strong>${type.titleAr}</strong></td>
                        <td style="text-align:center;">${list.size}</td>
                        <td style="text-align:center;">$pct%</td>
                        <td><strong>${currencyFormat.format(sum)} $currencySymbol</strong></td>
                    </tr>
                """.trimIndent())
            }

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    @page { size: A4 landscape; margin: 10mm; }
                    body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 14px; direction: rtl; color: #222; }
                    .header { border-bottom: 2px solid #0D6B42; padding-bottom: 10px; margin-bottom: 12px; }
                    .title { font-size: 20px; font-weight: bold; color: #0D6B42; margin-bottom: 4px; }
                    .subtitle { font-size: 11px; color: #555; }
                    .filter-pill { display: inline-block; background: #e8f5e9; color: #1b5e20; border-radius: 4px; padding: 3px 7px; font-size: 10px; margin-left: 6px; }
                    .metrics-container { display: flex; gap: 8px; margin: 12px 0; }
                    .metric-box { flex: 1; padding: 8px; border-radius: 6px; background: #f7faf7; border: 1px solid #dcdfdc; text-align: center; }
                    .metric-title { font-size: 10px; color: #666; margin-bottom: 3px; }
                    .metric-value { font-size: 14px; font-weight: bold; }
                    .debit { color: #1B8755; font-weight: bold; }
                    .credit { color: #D32F2F; font-weight: bold; }
                    .balance { color: #0D6B42; font-weight: bold; }
                    table { width: 100%; border-collapse: collapse; margin-top: 10px; }
                    thead { display: table-header-group; }
                    tr { page-break-inside: avoid; }
                    th, td { border: 1px solid #d4dcd6; padding: 5px 5px; text-align: right; font-size: 10px; }
                    th { background-color: #0D6B42; color: white; font-size: 10px; }
                    tr:nth-child(even) { background-color: #f6fbf8; }
                    tfoot tr { background-color: #e8f5e9; font-weight: bold; }
                    .badge { background: #e8f5e9; color: #1b5e20; padding: 1px 5px; border-radius: 3px; font-size: 9px; white-space: nowrap; }
                    .section-title { font-size: 13px; font-weight: bold; color: #0D6B42; margin-top: 14px; margin-bottom: 4px; }
                </style>
            </head>
            <body>
                <div class="header">
                    <div class="title">محاسبي الذكي - $reportTitle</div>
                    <div class="subtitle">تاريخ الاستخراج: ${dateFormat.format(Date())} • إجمالي الصفوف: ${transactions.size}</div>
                    <div style="margin-top: 6px;">
                        <span class="filter-pill">الفترة: $dateRangeText</span>
                        <span class="filter-pill">الحسابات: $accountsText</span>
                        <span class="filter-pill">العمليات: $typesText</span>
                    </div>
                </div>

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

                <table>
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
                <table style="width: 65%;">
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
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTransactionsHtml(
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        title: String,
        currencySymbol: String = "ر.س"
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
            currencySymbol = currencySymbol
        )
    }

    private fun buildPartyHtml(
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.س"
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
                    <td>${i + 1}</td>
                    <td>$dateStr</td>
                    <td>${tx.description.ifBlank { tx.type.titleAr }}</td>
                    <td>$boxName</td>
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

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 20px; direction: rtl; color: #222; }
                    .header { border-bottom: 2px solid #0D6B42; padding-bottom: 12px; margin-bottom: 16px; }
                    .title { font-size: 24px; font-weight: bold; color: #0D6B42; }
                    .info-box { background: #f0f7f3; border: 1px solid #cce5d6; padding: 12px; border-radius: 8px; margin: 15px 0; display: flex; justify-content: space-between; align-items: center; }
                    .metrics-container { display: flex; gap: 10px; margin: 14px 0; }
                    .metric-box { flex: 1; padding: 10px; border-radius: 8px; background: #f7faf7; border: 1px solid #dcdfdc; text-align: center; }
                    .metric-title { font-size: 11px; color: #666; margin-bottom: 4px; }
                    .metric-value { font-size: 16px; font-weight: bold; }
                    .debit { color: #1B8755; font-weight: bold; }
                    .credit { color: #D32F2F; font-weight: bold; }
                    .balance { color: #0D6B42; font-weight: bold; }
                    table { width: 100%; border-collapse: collapse; margin-top: 15px; }
                    th, td { border: 1px solid #ddd; padding: 8px 6px; text-align: right; font-size: 12px; }
                    th { background-color: #0D6B42; color: white; }
                    tr:nth-child(even) { background-color: #f9fbf9; }
                    tfoot tr { background-color: #e8f5e9; font-weight: bold; }
                    .balance-tag { font-size: 16px; font-weight: bold; color: #0D6B42; }
                </style>
            </head>
            <body>
                <div class="header">
                    <div class="title">كشف حساب: ${party.name}</div>
                    <div style="font-size: 13px; color: #555; margin-top: 4px;">نوع الطرف: $partyTypeLabel | الهاتف: ${party.phone.ifBlank { "غير مسجل" }}</div>
                </div>

                <div class="info-box">
                    <div>
                        <div class="balance-tag">الرصيد النهائي: $balanceDesc</div>
                        <div style="font-size: 11px; color: #666; margin-top: 2px;">تاريخ الاستخراج: ${dateFormat.format(Date())}</div>
                    </div>
                    <div>
                        <span style="background: #0D6B42; color: white; padding: 4px 10px; border-radius: 6px; font-size: 12px;">عدد العمليات: ${transactions.size}</span>
                    </div>
                </div>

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

                <table>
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
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTrialBalanceHtml(
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String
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
                    <td>${index + 1}</td>
                    <td><strong>${party.name}</strong></td>
                    <td>$partyTypeLabel</td>
                    <td>${party.phone.ifBlank { "-" }}</td>
                    <td class="debit">${currencyFormat.format(debit)} $currencySymbol</td>
                    <td class="credit">${currencyFormat.format(credit)} $currencySymbol</td>
                    <td class="balance">${currencyFormat.format(Math.abs(party.balance))} $currencySymbol</td>
                    <td class="$statusClass">$statusText</td>
                </tr>
            """.trimIndent())
        }

        val netMarketPosition = totalCustDebit - totalSuppCredit
        val netPositionText = if (netMarketPosition >= 0) "فائض مستحقات لنا بالسوق" else "عجز التزامات علينا للموردين"

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 20px; direction: rtl; color: #222; }
                    .header { border-bottom: 2px solid #0D6B42; padding-bottom: 12px; margin-bottom: 16px; }
                    .title { font-size: 22px; font-weight: bold; color: #0D6B42; }
                    .metrics-container { display: flex; gap: 10px; margin: 14px 0; }
                    .metric-box { flex: 1; padding: 10px; border-radius: 8px; background: #f7faf7; border: 1px solid #dcdfdc; text-align: center; }
                    .metric-title { font-size: 11px; color: #666; margin-bottom: 4px; }
                    .metric-value { font-size: 16px; font-weight: bold; }
                    .debit { color: #1B8755; font-weight: bold; }
                    .credit { color: #D32F2F; font-weight: bold; }
                    .balance { color: #0D6B42; font-weight: bold; }
                    table { width: 100%; border-collapse: collapse; margin-top: 15px; }
                    th, td { border: 1px solid #ddd; padding: 7px 6px; text-align: right; font-size: 11px; }
                    th { background-color: #0D6B42; color: white; }
                    tr:nth-child(even) { background-color: #f9fbf9; }
                    tfoot tr { background-color: #e8f5e9; font-weight: bold; }
                </style>
            </head>
            <body>
                <div class="header">
                    <div class="title">ميزان أرصدة الحسابات والأطراف (مدين / دائن / رصيد)</div>
                    <div style="font-size: 12px; color: #555; margin-top: 4px;">تاريخ الاستخراج: ${dateFormat.format(Date())} | عدد الأطراف: ${parties.size} جهة</div>
                </div>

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

                <table>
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
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildTransactionVoucherHtml(
        tx: TransactionRecord,
        party: Party?,
        cashBox: CashBox?,
        currencySymbol: String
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

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    body {
                        font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                        margin: 25px;
                        direction: rtl;
                        color: #222;
                    }
                    .voucher-frame {
                        border: 3px double $titleColor;
                        border-radius: 14px;
                        padding: 24px;
                        background: #fdfdfd;
                    }
                    .header-table {
                        width: 100%;
                        border-bottom: 2px solid $titleColor;
                        padding-bottom: 12px;
                        margin-bottom: 20px;
                    }
                    .system-name {
                        font-size: 16px;
                        font-weight: bold;
                        color: #0D6B42;
                    }
                    .voucher-title {
                        font-size: 26px;
                        font-weight: 900;
                        color: $titleColor;
                        text-align: center;
                    }
                    .voucher-number {
                        font-size: 14px;
                        font-weight: bold;
                        color: #555;
                        text-align: left;
                    }
                    .amount-box {
                        background: #f5f8f5;
                        border: 2px dashed $titleColor;
                        border-radius: 10px;
                        padding: 14px 20px;
                        margin: 16px 0 24px 0;
                        display: flex;
                        justify-content: space-between;
                        align-items: center;
                    }
                    .amount-label {
                        font-size: 15px;
                        font-weight: bold;
                        color: #444;
                    }
                    .amount-value {
                        font-size: 24px;
                        font-weight: 900;
                        color: $titleColor;
                    }
                    .details-table {
                        width: 100%;
                        border-collapse: collapse;
                        margin-bottom: 30px;
                    }
                    .details-table td {
                        padding: 10px 12px;
                        border-bottom: 1px solid #eee;
                        font-size: 14px;
                    }
                    .details-table .label-col {
                        width: 25%;
                        font-weight: bold;
                        color: #555;
                        background-color: #fafafa;
                    }
                    .signatures {
                        display: flex;
                        justify-content: space-between;
                        margin-top: 40px;
                        padding-top: 15px;
                    }
                    .sig-box {
                        text-align: center;
                        width: 28%;
                        border-top: 1px dashed #888;
                        padding-top: 8px;
                        font-size: 13px;
                        font-weight: bold;
                        color: #444;
                    }
                    .footer-note {
                        text-align: center;
                        font-size: 11px;
                        color: #888;
                        margin-top: 25px;
                    }
                </style>
            </head>
            <body>
                <div class="voucher-frame">
                    <table class="header-table">
                        <tr>
                            <td style="width: 30%;">
                                <div class="system-name">محاسبي الذكي</div>
                                <div style="font-size: 11px; color: #777;">النظام المحاسبي المتكامل</div>
                            </td>
                            <td style="width: 40%; text-align: center;">
                                <div class="voucher-title">$voucherTitle</div>
                            </td>
                            <td style="width: 30%; text-align: left;">
                                <div class="voucher-number">رقم السند: #${tx.id}</div>
                                <div style="font-size: 12px; color: #666; margin-top: 4px;">التاريخ: $formattedDate</div>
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
                            <td><strong>$partyName</strong> (صفة الحساب: $partyTypeStr | الهاتف: $partyPhone)</td>
                        </tr>
                        <tr>
                            <td class="label-col">الصندوق / الحساب المالي:</td>
                            <td>$boxName</td>
                        </tr>
                        <tr>
                            <td class="label-col">التصنيف المحاسبي:</td>
                            <td>$categoryStr</td>
                        </tr>
                        <tr>
                            <td class="label-col">البيان والشرح:</td>
                            <td><strong>$desc</strong></td>
                        </tr>
                    </table>

                    <div class="signatures">
                        <div class="sig-box">
                            توقيع المستلم
                        </div>
                        <div class="sig-box">
                            توقيع المحاسب / أمين الصندوق
                        </div>
                        <div class="sig-box">
                            الختم والاعتماد
                        </div>
                    </div>

                    <div class="footer-note">
                        تم إصدار هذا السند إلكترونياً عبر تطبيق محاسبي الذكي • صالح ومعتمد لإثبات الحركة المالية
                    </div>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun printGeneralTrialBalancePdf(
        activity: Activity,
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String = "ر.س"
    ) {
        val html = buildGeneralTrialBalanceHtml(trialBalance, summary, currencySymbol)
        printHtml(activity, html, "ميزان_المراجعة_العام_والقوائم_المالية")
    }

    private fun buildGeneralTrialBalanceHtml(
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String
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
                    <td>${index + 1}</td>
                    <td style="text-align: right; font-weight: bold;">${row.accountName}</td>
                    <td><span class="badge">${row.category.titleAr}</span></td>
                    <td>${if (row.totalDebit > 0) currencyFormat.format(row.totalDebit) else "-"}</td>
                    <td>${if (row.totalCredit > 0) currencyFormat.format(row.totalCredit) else "-"}</td>
                    <td style="color: #10B981; font-weight: bold;">${if (row.netDebit > 0) currencyFormat.format(row.netDebit) else "-"}</td>
                    <td style="color: #EF4444; font-weight: bold;">${if (row.netCredit > 0) currencyFormat.format(row.netCredit) else "-"}</td>
                    <td>$status</td>
                </tr>
            """.trimIndent())
        }

        val kpiSection = if (summary != null) """
            <div class="kpi-grid">
                <div class="kpi-card">
                    <div class="kpi-title">إجمالي الأصول</div>
                    <div class="kpi-val" style="color: #10B981;">${currencyFormat.format(summary.totalAssets)} $currencySymbol</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-title">الخصوم والالتزامات</div>
                    <div class="kpi-val" style="color: #EF4444;">${currencyFormat.format(summary.totalLiabilities)} $currencySymbol</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-title">رأس المال العامل</div>
                    <div class="kpi-val" style="color: #1E40AF;">${currencyFormat.format(summary.workingCapital)} $currencySymbol</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-title">صافي الربح التشغيلي</div>
                    <div class="kpi-val" style="color: ${if (summary.netProfit >= 0) "#10B981" else "#EF4444"};">${currencyFormat.format(summary.netProfit)} $currencySymbol</div>
                </div>
            </div>
        """.trimIndent() else ""

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="UTF-8">
                <style>
                    body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 20px; color: #1e293b; background: #fff; }
                    .header { text-align: center; border-bottom: 2px solid #0D9488; padding-bottom: 15px; margin-bottom: 20px; }
                    .title { font-size: 22px; font-weight: bold; color: #0D9488; }
                    .subtitle { font-size: 13px; color: #64748b; margin-top: 5px; }
                    .kpi-grid { display: flex; justify-content: space-between; gap: 10px; margin-bottom: 20px; }
                    .kpi-card { flex: 1; border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px; text-align: center; background: #f8fafc; }
                    .kpi-title { font-size: 11px; color: #64748b; margin-bottom: 4px; }
                    .kpi-val { font-size: 15px; font-weight: bold; }
                    .status-banner { padding: 10px; border-radius: 8px; text-align: center; font-weight: bold; margin-bottom: 15px; background: ${if (isBalanced) "#ECFDF5; color: #065F46; border: 1px solid #A7F3D0;" else "#FEF2F2; color: #991B1B; border: 1px solid #FECACA;"} }
                    table { width: 100%; border-collapse: collapse; margin-top: 10px; font-size: 12px; }
                    th, td { border: 1px solid #cbd5e1; padding: 8px; text-align: center; }
                    th { background-color: #f1f5f9; font-weight: bold; color: #334155; }
                    .total-row { background-color: #f8fafc; font-weight: bold; }
                    .badge { display: inline-block; padding: 2px 6px; font-size: 10px; border-radius: 4px; background: #e2e8f0; color: #475569; }
                    .footer { margin-top: 30px; text-align: center; font-size: 11px; color: #94a3b8; border-top: 1px solid #e2e8f0; padding-top: 10px; }
                </style>
            </head>
            <body>
                <div class="header">
                    <div class="title">ميزان المراجعة العام والقوائم المالية (General Trial Balance)</div>
                    <div class="subtitle">نظام القيد المزدوج المتكامل • تاريخ الإصدار: $currentDate</div>
                </div>

                $kpiSection

                <div class="status-banner">
                    ${if (isBalanced) "حالة الميزان: متوازن محاسبياً 100% (مجموع المدين يطابق مجموع الدائن تماماً) ✓" else "حالة الميزان: يوجد فارق غير متوازن قدره ${currencyFormat.format(Math.abs(totalDebit - totalCredit))} $currencySymbol ⚠"}
                </div>

                <table>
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
                        <tr class="total-row">
                            <td colspan="3" style="text-align: right;">الإجمالي العام المتطابق:</td>
                            <td style="color: #10B981;">${currencyFormat.format(totalDebit)}</td>
                            <td style="color: #EF4444;">${currencyFormat.format(totalCredit)}</td>
                            <td colspan="2" style="font-weight: bold;">${if (isBalanced) "متوازن 0.00 ✓" else "${currencyFormat.format(Math.abs(totalDebit - totalCredit))}"}</td>
                            <td>-</td>
                        </tr>
                    </tbody>
                </table>

                <div class="footer">
                    تم إنشاء هذا التقرير المالي آلياً بواسطة نظام المحاسبة الذكي • معتمد ومطابق للمعايير المحاسبية المزدوجة
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun printStructuredChatReport(
        activity: Activity,
        payload: com.example.ai.ChatReportPayload
    ) {
        val html = buildStructuredChatReportHtml(payload)
        val safeTitle = payload.title.replace(Regex("[^a-zA-Z0-9\\u0600-\\u06FF_]"), "_").ifBlank { "تقرير_مالي" }
        printHtml(activity, html, safeTitle)
    }

    private fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun buildStructuredChatReportHtml(payload: com.example.ai.ChatReportPayload): String {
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

        val highlightsHtml = if (payload.highlights.isNotEmpty()) {
            val items = payload.highlights.joinToString("\n") { h -> "<li>${escapeHtml(h)}</li>" }
            """
            <div class="highlights-box">
                <div class="section-title" style="margin-top:0;">مؤشرات وتنبيهات التقرير</div>
                <ul>$items</ul>
            </div>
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
                            <div style="flex:1;background:#e5e7eb;height:7px;border-radius:4px;overflow:hidden;">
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
            <table>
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
            <table>
                <thead><tr>$headers</tr></thead>
                <tbody>$bodyRows</tbody>
                $footerRow
            </table>
            """.trimIndent()
        } else ""

        val filterPills = buildList {
            add("الفترة: ${payload.dateRangeLabel}")
            payload.partyName?.let { add("الطرف: $it") }
            payload.cashBoxName?.let { add("الصندوق: $it") }
            payload.warehouseName?.let { add("المخزن: $it") }
            payload.categoryFilter?.let { add("التصنيف: $it") }
        }.joinToString(" ") { "<span class=\"filter-pill\">${escapeHtml(it)}</span>" }

        return """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
                <meta charset="utf-8">
                <style>
                    @page { size: A4 landscape; margin: 10mm; }
                    body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 14px; direction: rtl; color: #1e293b; }
                    .header { border-bottom: 2px solid #0D6B42; padding-bottom: 10px; margin-bottom: 12px; }
                    .title { font-size: 20px; font-weight: bold; color: #0D6B42; margin-bottom: 4px; }
                    .subtitle { font-size: 11px; color: #475569; }
                    .filter-pill { display: inline-block; background: #ecfdf5; color: #065f46; border: 1px solid #a7f3d0; border-radius: 4px; padding: 3px 7px; font-size: 10px; margin-left: 6px; margin-top: 4px; }
                    .metrics-container { display: flex; flex-wrap: wrap; gap: 8px; margin: 12px 0; }
                    .metric-box { flex: 1; min-width: 140px; padding: 9px; border-radius: 8px; background: #f8fafc; border: 1px solid #cbd5e1; text-align: center; }
                    .metric-title { font-size: 10px; color: #64748b; margin-bottom: 3px; }
                    .metric-value { font-size: 14px; font-weight: bold; }
                    .metric-sub { font-size: 9px; color: #64748b; margin-top: 2px; }
                    .highlights-box { background: #f0fdf4; border: 1px solid #bbf7d0; border-radius: 8px; padding: 10px 14px; margin: 10px 0; font-size: 11px; }
                    .highlights-box ul { margin: 4px 0 0 0; padding-right: 18px; }
                    .highlights-box li { margin-bottom: 3px; }
                    table { width: 100%; border-collapse: collapse; margin-top: 8px; }
                    thead { display: table-header-group; }
                    tr { page-break-inside: avoid; }
                    th, td { border: 1px solid #cbd5e1; padding: 5px 6px; text-align: right; font-size: 10px; }
                    th { background-color: #0D6B42; color: white; font-size: 10px; }
                    tr:nth-child(even) { background-color: #f8fafc; }
                    tr.row-warning { background-color: #fef3c7 !important; }
                    tfoot tr { background-color: #ecfdf5; font-weight: bold; color: #065f46; }
                    .section-title { font-size: 13px; font-weight: bold; color: #0D6B42; margin-top: 14px; margin-bottom: 4px; }
                    .footer { margin-top: 18px; text-align: center; font-size: 10px; color: #94a3b8; border-top: 1px solid #e2e8f0; padding-top: 8px; }
                </style>
            </head>
            <body>
                <div class="header">
                    <div class="title">محاسبي الذكي — ${escapeHtml(payload.title)}</div>
                    <div class="subtitle">${escapeHtml(payload.subtitle)} • تاريخ الإصدار: ${dateFormat.format(Date(payload.generatedAtMillis))}</div>
                    <div style="margin-top: 6px;">$filterPills</div>
                </div>
                $kpiHtml
                $highlightsHtml
                $breakdownHtml
                $tableHtml
                <div class="footer">تقرير مستخرج آلياً من قاعدة البيانات الفعلية • دقة محاسبية 100%</div>
            </body>
            </html>
        """.trimIndent()
    }
}
