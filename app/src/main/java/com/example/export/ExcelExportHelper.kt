package com.example.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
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
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExcelExportHelper {

    private val dateFormatThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH) }
    private val fileDateFormatThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH) }
    private val currencyFormatThreadLocal = ThreadLocal.withInitial { DecimalFormat("#,##0.##") }
    private val dateFormat: SimpleDateFormat get() = dateFormatThreadLocal.get()!!
    private val fileDateFormat: SimpleDateFormat get() = fileDateFormatThreadLocal.get()!!
    private val currencyFormat: DecimalFormat get() = currencyFormatThreadLocal.get()!!

    private fun resolveIsEnglish(context: Context): Boolean {
        val prefs = LanguagePreferences(context)
        return LanguagePreferences.isEnglishActive(prefs.language.value, context)
    }

    private fun csvCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    private fun writeCompanyHeaderRows(
        writer: OutputStreamWriter,
        profile: CompanyProfile,
        reportTitle: String,
        isEnglish: Boolean = false
    ) {
        val orgName = profile.companyName.ifBlank { AppStrings.tr(isEnglish, "شركة المغز للتجارة", "Al-Maghz Trading Co.") }
        writer.write("${csvCell("$orgName - $reportTitle")}\n")
        if (profile.tagline.isNotBlank()) {
            writer.write("${csvCell(AppStrings.tr(isEnglish, "النشاط التجاري:", "Business Activity:"))},${csvCell(profile.tagline)}\n")
        }
        val contactParts = buildList {
            if (profile.phone.isNotBlank()) add("${AppStrings.tr(isEnglish, "هاتف:", "Tel:")} ${profile.phone}")
            if (profile.email.isNotBlank()) add(profile.email)
            if (profile.address.isNotBlank()) add(profile.address)
            if (profile.taxNumber.isNotBlank()) add("${AppStrings.tr(isEnglish, "الرقم الضريبي:", "Tax ID:")} ${profile.taxNumber}")
        }
        if (contactParts.isNotEmpty()) {
            writer.write("${csvCell(AppStrings.tr(isEnglish, "بيانات الشركة:", "Company Info:"))},${csvCell(contactParts.joinToString(" | "))}\n")
        }
    }

    private fun writeCompanyFooterRows(
        writer: OutputStreamWriter,
        profile: CompanyProfile,
        isEnglish: Boolean = false
    ) {
        writer.write("\n")
        if (profile.footerNote.isNotBlank()) {
            writer.write("${csvCell(AppStrings.tr(isEnglish, "ملاحظة التذييل:", "Footer Note:"))},${csvCell(profile.footerNote)}\n")
        }
        val orgName = profile.companyName.ifBlank { AppStrings.tr(isEnglish, "شركة المغز للتجارة", "Al-Maghz Trading Co.") }
        writer.write("${csvCell(AppStrings.tr(isEnglish, "تقرير صادر عن:", "Issued by:"))},${csvCell("$orgName • ${AppStrings.tr(isEnglish, "نظام محاسبي الذكي", "Smart Accountant System")}")}\n")
    }

    private data class ComputedCsvRow(
        val index: Int,
        val tx: TransactionRecord,
        val debit: Double,
        val credit: Double,
        val runningBalance: Double
    )

    fun exportAccountStatementToExcel(
        context: Context,
        party: Party,
        transactions: List<TransactionRecord>,
        cashBoxes: Map<Long, CashBox>,
        currencySymbol: String = "ر.ي",
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        try {
            val exportDir = File(context.cacheDir, "reports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val safeName = party.name.replace(Regex("[^a-zA-Z0-9\u0600-\u06FF_]"), "_")
            val filePrefix = if (isEnglish) "Statement" else "كشف_حساب"
            val fileName = "${filePrefix}_${safeName}_${fileDateFormat.format(Date())}.csv"
            val file = File(exportDir, fileName)

            val companyProfile = CompanyProfilePreferences(context).getProfile()

            FileOutputStream(file).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    val isCustomer = party.type == PartyType.CUSTOMER
                    val partyTypeLabel = if (isCustomer) AppStrings.tr(isEnglish, "عميل (مدين)", "Customer") else AppStrings.tr(isEnglish, "مورد (دائن)", "Supplier")
                    val balanceLabel = if (isCustomer) {
                        if (party.balance >= 0) {
                            AppStrings.tr(isEnglish, "ما لنا عنده (دين عليه): ${currencyFormat.format(party.balance)} $currencySymbol", "Receivable Due: ${currencyFormat.format(party.balance)} $currencySymbol")
                        } else {
                            AppStrings.tr(isEnglish, "له علينا: ${currencyFormat.format(-party.balance)} $currencySymbol", "Credit Balance: ${currencyFormat.format(-party.balance)} $currencySymbol")
                        }
                    } else {
                        if (party.balance >= 0) {
                            AppStrings.tr(isEnglish, "ما له علينا (دين له): ${currencyFormat.format(party.balance)} $currencySymbol", "Payable Due: ${currencyFormat.format(party.balance)} $currencySymbol")
                        } else {
                            AppStrings.tr(isEnglish, "لنا عنده: ${currencyFormat.format(-party.balance)} $currencySymbol", "Debit Advance: ${currencyFormat.format(-party.balance)} $currencySymbol")
                        }
                    }

                    writeCompanyHeaderRows(
                        writer,
                        companyProfile,
                        AppStrings.tr(isEnglish, "كشف حساب تفصيلي: ${party.name}", "Account Statement: ${party.name}"),
                        isEnglish
                    )
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "نوع الطرف:", "Party Type:"))},${csvCell(partyTypeLabel)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "رقم الهاتف:", "Phone:"))},${csvCell(party.phone)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الرصيد الصافي النهائي:", "Final Net Balance:"))},${csvCell(balanceLabel)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:"))},${csvCell(dateFormat.format(Date()))}\n\n")

                    val headers = if (isEnglish) {
                        listOf("#", AppStrings.referenceLongColumnHeader(true), "Date & Time", "Type", "Description", "Cash Box", "Debit", "Credit", "Running Balance")
                    } else {
                        listOf("م", AppStrings.referenceLongColumnHeader(false), "التاريخ والوقت", "نوع العملية", "البيان والتفاصيل", "الصندوق/الخزينة", "مدين (عليه)", "دائن (له)", "الرصيد بعد الحركة")
                    }
                    writer.write(headers.joinToString(",") { csvCell(it) } + "\n")

                    val chronological = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))
                    var totalDebit = 0.0
                    var totalCredit = 0.0
                    var runningBalance = 0.0

                    val computed = chronological.mapIndexed { index, tx ->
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
                        ComputedCsvRow(index + 1, tx, debit, credit, runningBalance)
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
                        val desc = tx.description.ifBlank { tx.type.displayTitle(isEnglish) }
                        val refVal = tx.referenceNumber.ifBlank { "-" }
                        val balanceSide = if (isCustomer) {
                            if (item.runningBalance >= 0) AppStrings.tr(isEnglish, "عليه", "Dr") else AppStrings.tr(isEnglish, "له", "Cr")
                        } else {
                            if (item.runningBalance >= 0) AppStrings.tr(isEnglish, "له", "Cr") else AppStrings.tr(isEnglish, "عليه", "Dr")
                        }

                        val debitCell = if (item.debit > 0) item.debit.toString() else "0"
                        val creditCell = if (item.credit > 0) item.credit.toString() else "0"
                        val balCell = "${Math.abs(item.runningBalance)} ($balanceSide)"

                        writer.write(
                            listOf(
                                item.index.toString(),
                                refVal,
                                dateStr,
                                tx.type.displayTitle(isEnglish),
                                desc,
                                boxName,
                                debitCell,
                                creditCell,
                                balCell
                            ).joinToString(",") { csvCell(it) } + "\n"
                        )
                    }

                    writer.write("\n${csvCell(AppStrings.tr(isEnglish, "المجموع الكلي", "Grand Total"))},\"\",\"\",\"\",\"\",\"\",\"$totalDebit\",\"$totalCredit\",\"${party.balance}\"\n")
                    writeCompanyFooterRows(writer, companyProfile, isEnglish)
                    writer.flush()
                }
            }
            return file
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun exportCustomReportToExcel(
        context: Context,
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
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        try {
            val exportDir = File(context.cacheDir, "reports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val safeTitle = reportTitle.replace(Regex("[^a-zA-Z0-9\u0600-\u06FF_]"), "_")
            val fileName = "${safeTitle}_${fileDateFormat.format(Date())}.csv"
            val file = File(exportDir, fileName)

            val companyProfile = CompanyProfilePreferences(context).getProfile()

            FileOutputStream(file).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writeCompanyHeaderRows(
                        writer,
                        companyProfile,
                        "${AppStrings.tr(isEnglish, "تقرير مالي:", "Financial Report:")} $reportTitle",
                        isEnglish
                    )
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الفترة الزمنية:", "Period:"))},${csvCell(dateRangeText)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الحسابات المحددة:", "Accounts:"))},${csvCell(accountsText)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "العمليات المشمولة:", "Types:"))},${csvCell(typesText)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الترتيب:", "Sort Order:"))},${csvCell(sortOrder.displayTitle(isEnglish))}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:"))},${csvCell(dateFormat.format(Date()))}\n\n")

                    writer.write("${csvCell(AppStrings.tr(isEnglish, "ملخص التقرير المالي:", "Financial Summary:"))}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي مدين (وارد / عليه):", "Total Debit (Inflow):"))},${csvCell("$totalInflow $currencySymbol")}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي دائن (منصرف / له):", "Total Credit (Outflow):"))},${csvCell("$totalOutflow $currencySymbol")}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "صافي الرصيد:", "Net Balance:"))},${csvCell("$netBalance $currencySymbol")}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "عدد العمليات:", "Transactions:"))},${csvCell("${transactions.size}")}\n\n")

                    val headers = if (isEnglish) {
                        listOf("#", "Voucher #", AppStrings.referenceLongColumnHeader(true), "Date & Time", "Type", "Category", "Party", "Cash Box / Transfer", "Details", "Currency", "Debit", "Credit", "Running Balance")
                    } else {
                        listOf("م", "رقم السند", AppStrings.referenceLongColumnHeader(false), "التاريخ والوقت", "نوع العملية", "التصنيف", "الطرف (عميل/مورد)", "الصندوق/التحويل", "البيان والتفاصيل", "العملة", "مدين (عليه)", "دائن (له)", "الرصيد المتراكم")
                    }
                    writer.write(headers.joinToString(",") { csvCell(it) } + "\n")

                    val chronological = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))
                    var runningCum = 0.0

                    val computed = chronological.mapIndexed { index, tx ->
                        val isDebit = tx.type in listOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.PRODUCT_SALE)
                        val debit = if (isDebit) tx.amount else 0.0
                        val credit = if (!isDebit && tx.type != TransactionType.TRANSFER) tx.amount else 0.0
                        runningCum += (debit - credit)
                        ComputedCsvRow(index + 1, tx, debit, credit, runningCum)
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
                        val boxName = when {
                            tx.type == TransactionType.TRANSFER -> {
                                val fromName = tx.cashBoxId?.let { cashBoxes[it]?.name } ?: "-"
                                val toName = tx.targetCashBoxId?.let { cashBoxes[it]?.name } ?: "-"
                                "$fromName <- $toName"
                            }
                            tx.cashBoxId != null -> cashBoxes[tx.cashBoxId]?.name ?: "-"
                            else -> "-"
                        }
                        val categoryStr = tx.category.ifBlank { "-" }
                        val refVal = tx.referenceNumber.ifBlank { "-" }
                        val txCurr = tx.currency.ifBlank { currencySymbol }
                        val desc = tx.description.ifBlank { tx.type.displayTitle(isEnglish) }

                        writer.write(
                            listOf(
                                item.index.toString(),
                                "#${tx.id}",
                                refVal,
                                dateStr,
                                tx.type.displayTitle(isEnglish),
                                categoryStr,
                                partyName,
                                boxName,
                                desc,
                                txCurr,
                                item.debit.toString(),
                                item.credit.toString(),
                                item.runningBalance.toString()
                            ).joinToString(",") { csvCell(it) } + "\n"
                        )
                    }

                    writer.write("\n${csvCell(AppStrings.tr(isEnglish, "المجموع الكلي", "Grand Total"))},\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"$currencySymbol\",\"$totalInflow\",\"$totalOutflow\",\"$netBalance\"\n\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "ملخص التوزيع حسب نوع العملية:", "Breakdown by Transaction Type:"))}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "نوع العملية", "Type"))},${csvCell(AppStrings.tr(isEnglish, "عدد الحركات", "Count"))},${csvCell(AppStrings.tr(isEnglish, "الإجمالي", "Total"))}\n")
                    transactions.groupBy { it.type }.entries
                        .sortedByDescending { e -> e.value.sumOf { it.amount } }
                        .forEach { (type, list) ->
                            writer.write("${csvCell(type.displayTitle(isEnglish))},${csvCell(list.size.toString())},${csvCell(list.sumOf { it.amount }.toString())}\n")
                        }
                    writeCompanyFooterRows(writer, companyProfile, isEnglish)
                    writer.flush()
                }
            }
            return file
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun exportTransactionsToExcel(
        context: Context,
        reportTitle: String,
        transactions: List<TransactionRecord>,
        parties: Map<Long, Party>,
        cashBoxes: Map<Long, CashBox>,
        totalInflow: Double = 0.0,
        totalOutflow: Double = 0.0,
        netBalance: Double = 0.0,
        currencySymbol: String = "ر.ي",
        sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        return exportCustomReportToExcel(
            context = context,
            reportTitle = reportTitle,
            dateRangeText = AppStrings.tr(isEnglish, "تقرير فوري من المحاسب الذكي", "Instant AI Report"),
            accountsText = AppStrings.tr(isEnglish, "كافة الحسابات المشمولة", "All Included Accounts"),
            typesText = AppStrings.tr(isEnglish, "جميع العمليات", "All Types"),
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes,
            totalInflow = totalInflow,
            totalOutflow = totalOutflow,
            netBalance = netBalance,
            currencySymbol = currencySymbol,
            sortOrder = sortOrder,
            isEnglish = isEnglish
        )
    }

    fun exportTrialBalanceToExcel(
        context: Context,
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        currencySymbol: String = "ر.ي",
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        try {
            val exportDir = File(context.cacheDir, "reports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val prefix = if (isEnglish) "Parties_Trial_Balance" else "ميزان_أرصدة_الأطراف"
            val fileName = "${prefix}_${fileDateFormat.format(Date())}.csv"
            val file = File(exportDir, fileName)

            val txByParty = transactions.groupBy { it.partyId }
            val companyProfile = CompanyProfilePreferences(context).getProfile()

            FileOutputStream(file).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writeCompanyHeaderRows(
                        writer,
                        companyProfile,
                        AppStrings.tr(isEnglish, "ميزان أرصدة الحسابات والأطراف (مدين / دائن / رصيد)", "Parties Trial Balance (Debit / Credit / Net)"),
                        isEnglish
                    )
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:"))},${csvCell(dateFormat.format(Date()))}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "عدد الأطراف المسجلة:", "Total Parties:"))},${csvCell("${parties.size}")}\n\n")

                    var totalCustomerDebit = 0.0
                    var totalSupplierCredit = 0.0

                    parties.forEach { party ->
                        if (party.type == PartyType.CUSTOMER && party.balance > 0) totalCustomerDebit += party.balance
                        if (party.type == PartyType.SUPPLIER && party.balance > 0) totalSupplierCredit += party.balance
                    }

                    writer.write("${csvCell(AppStrings.tr(isEnglish, "ملخص أرصدة السوق:", "Market Summary:"))}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي ديون العملاء (لنا عندهم):", "Customer Receivables:"))},${csvCell("${currencyFormat.format(totalCustomerDebit)} $currencySymbol")}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي التزامات الموردين (علينا لهم):", "Supplier Payables:"))},${csvCell("${currencyFormat.format(totalSupplierCredit)} $currencySymbol")}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "صافي مركز الديون:", "Net Market Position:"))},${csvCell("${currencyFormat.format(totalCustomerDebit - totalSupplierCredit)} $currencySymbol")}\n\n")

                    val headers = if (isEnglish) {
                        listOf("#", "Party Name", "Account Type", "Phone", "Total Debit", "Total Credit", "Net Balance", "Status")
                    } else {
                        listOf("م", "اسم الطرف", "نوع الحساب", "رقم الهاتف", "إجمالي مدين (عليه)", "إجمالي دائن (له)", "الرصيد الصافي", "حالة الرصيد")
                    }
                    writer.write(headers.joinToString(",") { csvCell(it) } + "\n")

                    parties.sortedWith(compareBy({ it.type }, { -Math.abs(it.balance) })).forEachIndexed { index, party ->
                        val isCustomer = party.type == PartyType.CUSTOMER
                        val typeLabel = if (isCustomer) AppStrings.tr(isEnglish, "عميل (مدين)", "Customer") else AppStrings.tr(isEnglish, "مورد (دائن)", "Supplier")
                        val partyTx = txByParty[party.id] ?: emptyList()

                        var partyDebit = 0.0
                        var partyCredit = 0.0

                        partyTx.forEach { tx ->
                            if (isCustomer) {
                                when (tx.type) {
                                    TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> partyDebit += tx.amount
                                    TransactionType.CUSTOMER_RECEIPT -> partyCredit += tx.amount
                                    TransactionType.SETTLEMENT -> if (tx.amount >= 0) partyDebit += tx.amount else partyCredit += -tx.amount
                                    else -> partyDebit += tx.amount
                                }
                            } else {
                                when (tx.type) {
                                    TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> partyCredit += tx.amount
                                    TransactionType.SUPPLIER_PAYMENT -> partyDebit += tx.amount
                                    TransactionType.SETTLEMENT -> if (tx.amount >= 0) partyCredit += tx.amount else partyDebit += -tx.amount
                                    else -> partyCredit += tx.amount
                                }
                            }
                        }

                        val statusLabel = when {
                            party.balance > 0 -> if (isCustomer) AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us") else AppStrings.tr(isEnglish, "له (علينا له)", "Owed To")
                            party.balance < 0 -> if (isCustomer) AppStrings.tr(isEnglish, "له (دائن لنا)", "Credit Bal.") else AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us")
                            else -> AppStrings.tr(isEnglish, "خالص (0.00)", "Settled (0.00)")
                        }

                        writer.write(
                            listOf(
                                (index + 1).toString(),
                                party.name,
                                typeLabel,
                                party.phone,
                                partyDebit.toString(),
                                partyCredit.toString(),
                                Math.abs(party.balance).toString(),
                                statusLabel
                            ).joinToString(",") { csvCell(it) } + "\n"
                        )
                    }

                    writeCompanyFooterRows(writer, companyProfile, isEnglish)
                    writer.flush()
                }
            }
            return file
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun exportGeneralTrialBalanceToExcel(
        context: Context,
        trialBalance: List<com.example.data.model.TrialBalanceRow>,
        summary: com.example.data.model.FinancialStatementSummary?,
        currencySymbol: String = "ر.ي",
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        try {
            val exportDir = File(context.cacheDir, "reports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val prefix = if (isEnglish) "General_Trial_Balance" else "ميزان_المراجعة_العام"
            val fileName = "${prefix}_${fileDateFormat.format(Date())}.csv"
            val file = File(exportDir, fileName)

            val companyProfile = CompanyProfilePreferences(context).getProfile()

            FileOutputStream(file).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writeCompanyHeaderRows(
                        writer,
                        companyProfile,
                        AppStrings.tr(isEnglish, "ميزان المراجعة العام والقوائم المالية (General Trial Balance)", "General Trial Balance & Financial Statements"),
                        isEnglish
                    )
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:"))} ,${csvCell(dateFormat.format(Date()))}\n\n")

                    if (summary != null) {
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "مؤشرات المركز المالي الأساسية:", "Key Financial Position Metrics:"))}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي الأصول:", "Total Assets:"))},${csvCell("${currencyFormat.format(summary.totalAssets)} $currencySymbol")}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي الخصوم والالتزامات:", "Total Liabilities:"))},${csvCell("${currencyFormat.format(summary.totalLiabilities)} $currencySymbol")}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "رأس المال العامل:", "Working Capital:"))},${csvCell("${currencyFormat.format(summary.workingCapital)} $currencySymbol")}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "إجمالي الإيرادات:", "Total Revenue:"))},${csvCell("${currencyFormat.format(summary.totalRevenue)} $currencySymbol")}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "المصروفات التشغيلية:", "Operating Expenses:"))},${csvCell("${currencyFormat.format(summary.totalExpenses)} $currencySymbol")}\n")
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "صافي الربح التشغيلي:", "Net Operating Profit:"))},${csvCell("${currencyFormat.format(summary.netProfit)} $currencySymbol")}\n\n")
                    }

                    val headers = if (isEnglish) {
                        listOf("#", "Account Name", "Accounting Category", "Total Debit", "Total Credit", "Net Debit", "Net Credit", "Balance Status")
                    } else {
                        listOf("م", "اسم الحساب", "التصنيف المحاسبي", "مجموع مدين", "مجموع دائن", "صافي مدين", "صافي دائن", "حالة الرصيد")
                    }
                    writer.write(headers.joinToString(",") { csvCell(it) } + "\n")

                    var totalDebit = 0.0
                    var totalCredit = 0.0

                    trialBalance.forEachIndexed { index, row ->
                        totalDebit += row.totalDebit
                        totalCredit += row.totalCredit
                        val status = if (row.netDebit > 0) AppStrings.tr(isEnglish, "مدين", "Debit") else if (row.netCredit > 0) AppStrings.tr(isEnglish, "دائن", "Credit") else AppStrings.tr(isEnglish, "متزن", "Even")
                        writer.write(
                            listOf(
                                (index + 1).toString(),
                                row.accountName,
                                row.category.displayTitle(isEnglish),
                                row.totalDebit.toString(),
                                row.totalCredit.toString(),
                                row.netDebit.toString(),
                                row.netCredit.toString(),
                                status
                            ).joinToString(",") { csvCell(it) } + "\n"
                        )
                    }

                    writer.write("\n\"\",${csvCell(AppStrings.tr(isEnglish, "الإجمالي العام المتطابق:", "Matched Grand Total:"))},\"\",\"$totalDebit\",\"$totalCredit\",\"\",\"\",${csvCell(if (Math.abs(totalDebit - totalCredit) < 0.01) AppStrings.tr(isEnglish, "متوازن 100% ✓", "Balanced 100% ✓") else AppStrings.tr(isEnglish, "فارق غير متوازن", "Unbalanced"))}\n")
                    writeCompanyFooterRows(writer, companyProfile, isEnglish)
                    writer.flush()
                }
            }
            return file
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun exportStructuredChatReportToExcel(
        context: Context,
        payload: com.example.ai.ChatReportPayload,
        isEnglish: Boolean = resolveIsEnglish(context)
    ): File? {
        try {
            val exportDir = File(context.cacheDir, "reports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val safeTitle = payload.title.replace(Regex("[^a-zA-Z0-9\\u0600-\\u06FF_]"), "_").ifBlank {
                if (isEnglish) "Financial_Report" else "تقرير_مالي"
            }
            val fileName = "${safeTitle}_${fileDateFormat.format(Date())}.csv"
            val file = File(exportDir, fileName)

            val companyProfile = CompanyProfilePreferences(context).getProfile()

            FileOutputStream(file).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writeCompanyHeaderRows(writer, companyProfile, payload.title, isEnglish)
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الوصف:", "Subtitle:"))},${csvCell(payload.subtitle)}\n")
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "الفترة الزمنية:", "Period:"))},${csvCell(payload.dateRangeLabel)}\n")
                    payload.referenceFilter?.takeIf { it.isNotBlank() }?.let {
                        writer.write("${csvCell(AppStrings.referenceLongColumnHeader(isEnglish))},${csvCell(it)}\n")
                    }
                    writer.write("${csvCell(AppStrings.tr(isEnglish, "تاريخ الاستخراج:", "Generated:"))},${csvCell(dateFormat.format(Date(payload.generatedAtMillis)))}\n\n")

                    if (payload.kpis.isNotEmpty()) {
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "المؤشرات الرئيسية (KPIs):", "Key Metrics (KPIs):"))}\n")
                        payload.kpis.forEach { kpi ->
                            val note = kpi.subtitle?.let { " ($it)" } ?: ""
                            writer.write("${csvCell(kpi.label)},${csvCell(kpi.value + note)}\n")
                        }
                        writer.write("\n")
                    }

                    if (payload.columns.isNotEmpty()) {
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "الجدول التفصيلي (${payload.totalRowCount} سجل)", "Detailed Table (${payload.totalRowCount} records)"))}\n")
                        writer.write(payload.columns.joinToString(",") { csvCell(it) } + "\n")
                        payload.rows.forEach { row ->
                            writer.write(row.cells.joinToString(",") { csvCell(it) } + "\n")
                        }
                        if (payload.totalsRow.isNotEmpty()) {
                            writer.write(payload.totalsRow.joinToString(",") { csvCell(it) } + "\n")
                        }
                        writer.write("\n")
                    }

                    if (payload.breakdown.isNotEmpty()) {
                        writer.write("${csvCell(payload.breakdownTitle ?: AppStrings.tr(isEnglish, "التفصيل التحليلي", "Analytical Breakdown"))}\n")
                        val bHeaders = if (isEnglish) {
                            listOf("Item", "Count", "Amount", "Share %", "Budget Limit", "Budget Usage %")
                        } else {
                            listOf("البند", "العدد", "المبلغ", "النسبة %", "حد الميزانية", "استهلاك الميزانية %")
                        }
                        writer.write(bHeaders.joinToString(",") { csvCell(it) } + "\n")
                        payload.breakdown.forEach { b ->
                            writer.write(
                                listOf(
                                    b.label,
                                    b.count.toString(),
                                    b.amountFormatted,
                                    String.format(Locale.ENGLISH, "%.1f%%", b.sharePercent),
                                    b.budgetLimitFormatted ?: "-",
                                    b.budgetUsagePercent?.let { String.format(Locale.ENGLISH, "%.1f%%", it) } ?: "-"
                                ).joinToString(",") { csvCell(it) } + "\n"
                            )
                        }
                        writer.write("\n")
                    }

                    if (payload.highlights.isNotEmpty()) {
                        writer.write("${csvCell(AppStrings.tr(isEnglish, "التنبيهات والملاحظات:", "Highlights & Insights:"))}\n")
                        payload.highlights.forEach { h ->
                            writer.write("${csvCell(h)}\n")
                        }
                        writer.write("\n")
                    }

                    writeCompanyFooterRows(writer, companyProfile, isEnglish)
                    writer.flush()
                }
            }
            return file
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String = "text/csv", isEnglish: Boolean = resolveIsEnglish(context)) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        context.startActivity(
            Intent.createChooser(
                intent,
                AppStrings.tr(isEnglish, "مشاركة التقرير المالي عبر:", "Share Financial Report via:")
            )
        )
    }
}
