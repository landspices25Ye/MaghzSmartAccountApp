package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.ChatReportEngine
import com.example.ai.ChatReportKind
import com.example.ai.ChatReportPayload
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandsEngine
import com.example.ui.viewmodel.ChatReportAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class VoucherAndQueryReportsUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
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
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `nlp routes voucher queries to VOUCHERS report without breaking transaction creation`() {
        val now = calAt(2026, 9, 15)

        val allVouchers = LocalAccountingNLP.parse("تقرير السندات", nowMillis = now)
        assertEquals("REPORT", allVouchers.action)
        assertEquals("VOUCHERS", allVouchers.reportType)
        assertTrue(allVouchers.targetTxTypes.isEmpty())

        val receiptVouchers = LocalAccountingNLP.parse("سندات القبض هذا الشهر", nowMillis = now)
        assertEquals("REPORT", receiptVouchers.action)
        assertEquals("VOUCHERS", receiptVouchers.reportType)
        assertTrue(receiptVouchers.targetTxTypes.contains(TransactionType.CUSTOMER_RECEIPT))
        assertTrue(receiptVouchers.targetTxTypes.contains(TransactionType.INCOME))

        val paymentVouchers = LocalAccountingNLP.parse("عرض سندات الصرف", nowMillis = now)
        assertEquals("REPORT", paymentVouchers.action)
        assertEquals("VOUCHERS", paymentVouchers.reportType)
        assertTrue(paymentVouchers.targetTxTypes.contains(TransactionType.SUPPLIER_PAYMENT))
        assertTrue(paymentVouchers.targetTxTypes.contains(TransactionType.EXPENSE))

        val transferVouchers = LocalAccountingNLP.parse("تقرير سندات التحويل", nowMillis = now)
        assertEquals("REPORT", transferVouchers.action)
        assertEquals("VOUCHERS", transferVouchers.reportType)
        assertEquals(listOf(TransactionType.TRANSFER), transferVouchers.targetTxTypes)

        val singleVoucher = LocalAccountingNLP.parse("تفاصيل سند رقم #12", nowMillis = now)
        assertEquals("REPORT", singleVoucher.action)
        assertEquals("VOUCHERS", singleVoucher.reportType)
        assertEquals(12L, singleVoucher.voucherNumberFilter)

        // Ensure transaction recording imperatives STILL parse as TRANSACTION
        val recordReceipt = LocalAccountingNLP.parse("قبضت 500 من خالد")
        assertEquals("TRANSACTION", recordReceipt.action)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, recordReceipt.transactionType)
        assertEquals(500.0, recordReceipt.amount, 0.001)

        val recordExplicitVoucher = LocalAccountingNLP.parse("سجل سند قبض 750 من العميل محمد")
        assertEquals("TRANSACTION", recordExplicitVoucher.action)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, recordExplicitVoucher.transactionType)
        assertEquals(750.0, recordExplicitVoucher.amount, 0.001)

        val recordExpense = LocalAccountingNLP.parse("صرفت 120 بنزين")
        assertEquals("TRANSACTION", recordExpense.action)
        assertEquals(TransactionType.EXPENSE, recordExpense.transactionType)

        // Ensure BatchCommandsEngine does NOT split single voucher report prompts
        assertEquals(1, BatchCommandsEngine.splitBatchText("تقرير السندات (قبض وصرف)").size)
        assertEquals(1, BatchCommandsEngine.splitBatchText("اعرض سندات القبض والصرف هذا الشهر").size)
    }

    @Test
    fun `voucher report builder filters by all, receipts, payments, transfers, specific id, and keyword`() = runBlocking {
        repository.ensureDefaultCurrencies()
        val mainBox = repository.ensureDefaultCashBox()
        val bankId = repository.addCashBox(CashBox(name = "حساب البنك", balance = 0.0))
        repository.ensureDefaultWarehouse()
        repository.addExpenseCategory(ExpenseCategory(name = "وقود ومواصلات", monthlyBudget = 1000.0))

        val custId = repository.addParty(Party(name = "شركة النور", type = PartyType.CUSTOMER))
        val suppId = repository.addParty(Party(name = "مؤسسة الأمل", type = PartyType.SUPPLIER))

        val ts = calAt(2026, 9, 10)
        val receiptId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 1500.0,
                cashBoxId = mainBox.id,
                partyId = custId,
                description = "سند قبض دفعة من شركة النور",
                timestamp = ts
            )
        )
        val expenseId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 300.0,
                cashBoxId = mainBox.id,
                category = "وقود ومواصلات",
                description = "تعبئة ديزل الشاحنة",
                timestamp = ts + 1000
            )
        )
        val paymentId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.SUPPLIER_PAYMENT,
                amount = 800.0,
                cashBoxId = mainBox.id,
                partyId = suppId,
                description = "سداد مستحقات مؤسسة الأمل",
                timestamp = ts + 2000
            )
        )
        val transferId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.TRANSFER,
                amount = 500.0,
                cashBoxId = mainBox.id,
                targetCashBoxId = bankId,
                description = "تحويل للبنك",
                timestamp = ts + 3000
            )
        )

        val assistant = AccountingAssistant()
        val parties = repository.getAllPartiesList()
        val boxes = repository.getAllCashBoxesList()
        val categories = repository.getAllExpenseCategoriesList()
        val currencies = repository.getAllCurrenciesList()
        val products = repository.getAllProductsList()
        val warehouses = repository.getAllWarehousesList()
        val stocks = repository.getAllWarehouseStocksList()

        // 1. All vouchers
        val allRes = assistant.processUserSpeechOrText(
            input = "تقرير السندات (قبض وصرف)",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingCurrencies = currencies,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks
        )
        assertTrue(allRes.isSuccess)
        assertTrue(allRes.actionType.startsWith(ChatReportPayload.ACTION_PREFIX))
        val allPayload = ChatReportAction.fromActionTypeString(allRes.actionType)?.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, allPayload.kind)
        assertEquals(4, allPayload.totalRowCount)
        assertEquals(1500.0, allPayload.totalIn, 0.001)
        assertEquals(1100.0, allPayload.totalOut, 0.001)
        assertEquals(400.0, allPayload.netBalance, 0.001)
        assertTrue(allPayload.visualSeries.isNotEmpty())

        // 2. Payments vouchers only
        val payRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("سندات الصرف", nowMillis = ts),
            rawInput = "سندات الصرف",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = ts
        )
        val payPayload = payRes.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, payPayload.kind)
        assertEquals(2, payPayload.totalRowCount)
        assertEquals(1100.0, payPayload.totalOut, 0.001)
        assertEquals(0.0, payPayload.totalIn, 0.001)

        // 3. Transfers only
        val trRes = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("سندات التحويل", nowMillis = ts),
            rawInput = "سندات التحويل",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = ts
        )
        val trPayload = trRes.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, trPayload.kind)
        assertEquals(1, trPayload.totalRowCount)
        assertEquals(transferId, trPayload.rows.first().transactionId)

        // 4. Specific voucher ID lookup
        val singleRes = assistant.processUserSpeechOrText(
            input = "أظهر سند رقم $expenseId",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingCurrencies = currencies,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks
        )
        val singlePayload = ChatReportAction.fromActionTypeString(singleRes.actionType)?.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, singlePayload.kind)
        assertEquals(1, singlePayload.totalRowCount)
        assertEquals(expenseId, singlePayload.rows.first().transactionId)
        assertEquals(300.0, singlePayload.totalOut, 0.001)

        // 5. General keyword inquiry across transactions
        val kwRes = assistant.processUserSpeechOrText(
            input = "ابحث عن ديزل",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingCurrencies = currencies,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks
        )
        assertTrue(kwRes.isSuccess)
        val kwPayload = ChatReportAction.fromActionTypeString(kwRes.actionType)?.payload
        assertNotNull(kwPayload)
        assertEquals(1, kwPayload!!.totalRowCount)
        assertEquals(expenseId, kwPayload.rows.first().transactionId)
        assertEquals("ديزل", kwPayload.searchKeyword)

        // 6. Verify receipt voucher by ID as well
        val recByParty = ChatReportEngine.executeReport(
            intent = LocalAccountingNLP.parse("سندات العميل شركة النور", availableParties = parties.map { it.name }, nowMillis = ts),
            rawInput = "سندات العميل شركة النور",
            repository = repository,
            existingParties = parties,
            existingBoxes = boxes,
            existingCategories = categories,
            existingProducts = products,
            existingWarehouses = warehouses,
            existingWarehouseStocks = stocks,
            defaultCurrencySymbol = "ر.س",
            nowMillis = ts
        )
        val recPayload = recByParty.payload!!
        assertEquals(ChatReportKind.VOUCHERS_REPORT, recPayload.kind)
        assertEquals(1, recPayload.totalRowCount)
        assertEquals(receiptId, recPayload.rows.first().transactionId)
        assertEquals(paymentId, payPayload.rows.first().transactionId)
    }
}
