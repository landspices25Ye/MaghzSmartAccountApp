package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.ChatReportEngine
import com.example.ai.ChatReportKind
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
import com.example.localization.AppLanguage
import com.example.localization.AppStrings
import com.example.localization.LanguagePreferences
import com.example.localization.displayTitle
import com.example.search.IntelligentSearchEngine
import com.example.ui.components.reports.ReportSortOrder
import com.example.ui.viewmodel.ChatReportAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReferenceNumberAndBilingualUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("smart_accountant_language_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun calAt(year: Int, monthOneBased: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthOneBased - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `natural reference comparator sorts numerically and keeps blanks last in asc and desc`() {
        val raw = listOf("", "INV-10", "INV-2", "100", "9", "   ", "INV-1")

        val asc = raw.sortedWith { a, b -> ReferenceNumberUtils.compareNatural(a, b, ascending = true) }
        // Numeric chunks first ('9' < '100'), then 'INV-1' < 'INV-2' < 'INV-10', blanks last
        assertEquals(listOf("9", "100", "INV-1", "INV-2", "INV-10", "", "   ").take(5), asc.take(5))
        assertTrue(asc[5].isBlank() && asc[6].isBlank())

        val desc = raw.sortedWith { a, b -> ReferenceNumberUtils.compareNatural(a, b, ascending = false) }
        assertEquals(listOf("INV-10", "INV-2", "INV-1", "100", "9"), desc.take(5))
        assertTrue(desc[5].isBlank() && desc[6].isBlank())

        assertTrue(ReferenceNumberUtils.compareNatural("2", "10", ascending = true) < 0)
        assertTrue(ReferenceNumberUtils.compareNatural("RV-2", "RV-10", ascending = true) < 0)
        assertTrue(ReferenceNumberUtils.compareNatural("", "INV-1", ascending = false) > 0)
    }

    @Test
    fun `reference extractor and sort detector handle arabic eastern digits and english phrases`() {
        assertEquals("105", ReferenceNumberUtils.extractReferenceNumber("قبض 500 من خالد رقم المرجع ١٠٥"))
        assertEquals("INV-42", ReferenceNumberUtils.extractReferenceNumber("Show voucher with ref: INV-42"))
        assertEquals("BK-12", ReferenceNumberUtils.extractReferenceNumber("مستند رقم BK-12"))

        assertTrue(ReferenceNumberUtils.hasReferenceOnlyKeyword("سندات لها رقم مرجع فقط"))
        assertTrue(ReferenceNumberUtils.hasReferenceOnlyKeyword("vouchers with reference only"))

        assertEquals("REFERENCE_ASC", ReferenceNumberUtils.detectReferenceSortOrder("رتب السندات حسب رقم المرجع تصاعدياً"))
        assertEquals("REFERENCE_DESC", ReferenceNumberUtils.detectReferenceSortOrder("فرز حسب المرجع تنازلياً"))
        assertEquals("REFERENCE_ASC", ReferenceNumberUtils.detectReferenceSortOrder("sort vouchers by reference ascending"))
        assertEquals("REFERENCE_DESC", ReferenceNumberUtils.detectReferenceSortOrder("order by paper ref descending"))
    }

    @Test
    fun `invoice and linked transaction persist and bidirectionally sync referenceNumber`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val box = repository.ensureDefaultCashBox()
        val wh = repository.ensureDefaultWarehouse()
        val custId = repository.addParty(Party(name = "شركة الخليج", type = PartyType.CUSTOMER))
        val productId = database.productDao().insert(
            Product(name = "قهوة مختصة", unit = "كرتون", costPrice = 50.0, sellingPrice = 90.0, quantity = 20.0)
        )
        database.warehouseStockDao().upsert(WarehouseStock(warehouseId = wh.id, productId = productId, quantity = 20.0))

        val invoiceWithLines = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(productId, "قهوة مختصة", "كرتون", 3.0, 90.0)),
            warehouseId = wh.id,
            partyId = custId,
            cashBoxId = box.id,
            isCash = true,
            note = "فاتورة بيع ورقية",
            referenceNumber = "INV-١٠٢"
        )

        assertEquals("INV-102", invoiceWithLines.invoice.referenceNumber)
        val linkedTxId = invoiceWithLines.invoice.transactionId!!
        val linkedTx = database.transactionDao().getTransactionById(linkedTxId)!!
        assertEquals("INV-102", linkedTx.referenceNumber)

        // Updating transaction referenceNumber syncs back to linked Invoice
        val updateResult = repository.updateTransaction(
            oldTransaction = linkedTx,
            updatedTransaction = linkedTx.copy(referenceNumber = "INV-205")
        )
        assertTrue(updateResult.isSuccess)
        assertEquals("INV-205", database.transactionDao().getTransactionById(linkedTxId)!!.referenceNumber)
        assertEquals("INV-205", database.invoiceDao().getInvoiceWithLinesById(invoiceWithLines.invoice.id)!!.invoice.referenceNumber)
    }

    @Test
    fun `nlp intelligent search and chat report engine support reference filtering sorting and bilingual output`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        repository.ensureDefaultWarehouse()
        val custId = repository.addParty(Party(name = "Khalid Trading", type = PartyType.CUSTOMER))
        val suppId = repository.addParty(Party(name = "Al-Noor Supply", type = PartyType.SUPPLIER))

        val ts = calAt(2026, 11, 20)
        val idRef10 = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 900.0,
                cashBoxId = mainBox.id,
                partyId = custId,
                description = "Receipt Ref 10",
                referenceNumber = "RV-10",
                timestamp = ts
            )
        )
        val idRef2 = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.SUPPLIER_PAYMENT,
                amount = 450.0,
                cashBoxId = mainBox.id,
                partyId = suppId,
                description = "Payment Ref 2",
                referenceNumber = "PV-2",
                timestamp = ts + 1000
            )
        )
        val idNoRef = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 120.0,
                cashBoxId = mainBox.id,
                description = "Office stationery",
                referenceNumber = "",
                timestamp = ts + 2000
            )
        )

        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val currencies = repository.getAllCurrenciesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()
        val allTx = listOf(
            database.transactionDao().getTransactionById(idRef10)!!,
            database.transactionDao().getTransactionById(idRef2)!!,
            database.transactionDao().getTransactionById(idNoRef)!!
        )

        // 1. IntelligentSearchEngine matches exact/partial paper reference
        val searchSummary = IntelligentSearchEngine.executeSearch("ref RV-10", allTx, parties, boxes)
        assertEquals(1, searchSummary.count)
        assertEquals(idRef10, searchSummary.transactions.first().id)

        // 2. NLP parses English receipt creation with referenceNumber and English voucher report sorted by ref
        val createIntent = LocalAccountingNLP.parse("Received 300 from Khalid Trading ref RV-15", availableParties = parties.map { it.name })
        assertEquals("TRANSACTION", createIntent.action)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, createIntent.transactionType)
        assertEquals("RV-15", createIntent.referenceNumber)

        val reportIntentEn = LocalAccountingNLP.parse(
            "Show vouchers report sorted by paper ref ascending",
            availableParties = parties.map { it.name },
            nowMillis = ts
        )
        assertEquals("REPORT", reportIntentEn.action)
        assertEquals("VOUCHERS", reportIntentEn.reportType)
        assertEquals("REFERENCE_ASC", reportIntentEn.sortBy)

        // 3. ChatReportEngine English execution returns Ref # column & natural sorted rows (blanks last)
        val assistant = AccountingAssistant()
        val enResult = assistant.processUserSpeechOrText(
            input = "Show vouchers report sorted by paper ref ascending",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingCurrencies = currencies,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            isEnglish = true
        )
        assertTrue(enResult.isSuccess)
        val payloadEn = ChatReportAction.fromActionTypeString(enResult.actionType)?.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, payloadEn.kind)
        assertTrue(payloadEn.columns.contains(AppStrings.referenceColumnHeader(true)))
        assertEquals(3, payloadEn.rows.size)
        // PV-2 before RV-10 before '-' (blank)
        assertEquals("PV-2", payloadEn.rows[0].cells[2])
        assertEquals("RV-10", payloadEn.rows[1].cells[2])
        assertEquals("-", payloadEn.rows[2].cells[2])

        // 4. Arabic report with reference-only filter omits blank-ref expense
        val arRefOnly = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("تقرير السندات لها رقم مرجع فقط مرتب حسب رقم المرجع تنازلياً", nowMillis = ts),
            rawInput = "تقرير السندات لها رقم مرجع فقط مرتب حسب رقم المرجع تنازلياً",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = ts,
            isEnglish = false
        ).payload!!
        assertTrue(arRefOnly.columns.contains(AppStrings.referenceColumnHeader(false)))
        assertEquals(2, arRefOnly.totalRowCount)
        assertEquals("RV-10", arRefOnly.rows[0].cells[2])
        assertEquals("PV-2", arRefOnly.rows[1].cells[2])
    }

    @Test
    fun `excel and pdf exports include reference column sort naturally and honor bilingual ltr rtl`() {
        val t1 = TransactionRecord(id = 1, type = TransactionType.CUSTOMER_RECEIPT, amount = 500.0, referenceNumber = "DOC-10", description = "Rec 10", timestamp = 1760000000000L)
        val t2 = TransactionRecord(id = 2, type = TransactionType.CUSTOMER_RECEIPT, amount = 200.0, referenceNumber = "DOC-2", description = "Rec 2", timestamp = 1760000001000L)
        val t3 = TransactionRecord(id = 3, type = TransactionType.EXPENSE, amount = 50.0, referenceNumber = "", description = "No ref expense", timestamp = 1760000002000L)

        // English Excel export sorted by REFERENCE_ASC
        val enCsv = ExcelExportHelper.exportTransactionsToExcel(
            context = context,
            reportTitle = "Vouchers Register",
            transactions = listOf(t1, t2, t3),
            parties = emptyMap(),
            cashBoxes = emptyMap(),
            totalInflow = 700.0,
            totalOutflow = 50.0,
            netBalance = 650.0,
            currencySymbol = "SAR",
            sortOrder = ReportSortOrder.REFERENCE_ASC,
            isEnglish = true
        )
        assertNotNull(enCsv)
        val enCsvText = enCsv!!.readText(Charsets.UTF_8)
        assertTrue(enCsvText.contains("Paper Ref #"))
        assertTrue(enCsvText.contains("Vouchers Register"))
        // DOC-2 appears before DOC-10, and both appear before "No ref expense"
        val idxDoc2 = enCsvText.indexOf("DOC-2")
        val idxDoc10 = enCsvText.indexOf("DOC-10")
        val idxNoRef = enCsvText.indexOf("No ref expense")
        assertTrue(idxDoc2 in 1 until idxDoc10)
        assertTrue(idxDoc10 < idxNoRef)

        // English & Arabic PDF HTML checks
        val enHtml = PdfExportHelper.buildCustomReportHtml(
            reportTitle = "Voucher Statement",
            dateRangeText = "Nov 2026",
            accountsText = "All Accounts",
            typesText = "All Vouchers",
            transactions = listOf(t1, t2, t3),
            parties = emptyMap(),
            cashBoxes = emptyMap(),
            totalInflow = 700.0,
            totalOutflow = 50.0,
            netBalance = 650.0,
            currencySymbol = "SAR",
            sortOrder = ReportSortOrder.REFERENCE_DESC,
            isEnglish = true
        )
        assertTrue(enHtml.contains("""<html dir="ltr" lang="en">"""))
        assertTrue(enHtml.contains(AppStrings.referenceColumnHeader(true)))
        assertTrue(enHtml.indexOf("DOC-10") < enHtml.indexOf("DOC-2"))
        assertTrue(enHtml.indexOf("DOC-2") < enHtml.indexOf("No ref expense"))

        val arHtml = PdfExportHelper.buildCustomReportHtml(
            reportTitle = "سجل السندات",
            dateRangeText = "نوفمبر 2026",
            accountsText = "كافة الحسابات",
            typesText = "كافة السندات",
            transactions = listOf(t1, t2, t3),
            parties = emptyMap(),
            cashBoxes = emptyMap(),
            totalInflow = 700.0,
            totalOutflow = 50.0,
            netBalance = 650.0,
            currencySymbol = "ر.س",
            sortOrder = ReportSortOrder.REFERENCE_ASC,
            isEnglish = false
        )
        assertTrue(arHtml.contains("""<html dir="rtl" lang="ar">"""))
        assertTrue(arHtml.contains(AppStrings.referenceColumnHeader(false)))
    }

    @Test
    fun `language preferences and AppStrings map arabic and english accurately`() {
        val prefs = LanguagePreferences(context)
        prefs.setLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, prefs.language.value)
        assertTrue(LanguagePreferences.isEnglishActive(AppLanguage.ENGLISH, context))

        prefs.setLanguage(AppLanguage.ARABIC)
        assertEquals(AppLanguage.ARABIC, prefs.language.value)
        assertFalse(LanguagePreferences.isEnglishActive(AppLanguage.ARABIC, context))

        assertEquals("Ref #", AppStrings.referenceColumnHeader(true))
        assertEquals("المرجع", AppStrings.referenceColumnHeader(false))
        assertEquals("Customer Receipt Voucher", TransactionType.CUSTOMER_RECEIPT.displayTitle(true))
        assertEquals("قبض من عميل", TransactionType.CUSTOMER_RECEIPT.displayTitle(false))
        assertEquals("Paper Ref (A→Z / 1→9)", ReportSortOrder.REFERENCE_ASC.displayTitle(true))
        assertEquals("Vouchers & Receipts Register", ChatReportKind.VOUCHERS_REPORT.displayTitle(true))
    }
}
