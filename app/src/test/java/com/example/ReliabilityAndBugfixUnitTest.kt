package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.GeminiAccountingService
import com.example.data.local.AppDatabase
import com.example.data.model.AccountCategory
import com.example.data.model.CashBox
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
import com.example.domain.DoubleEntryEngine
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReliabilityAndBugfixUnitTest {

    private lateinit var context: Context
    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        application = context.applicationContext as Application
        context.getDatabasePath("smart_accountant.db").delete()
        database = AppDatabase.getInstance(context)
        database.openHelper.writableDatabase
        Thread.sleep(150)
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        Thread.sleep(50)
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun addCashBox_withPositiveOpeningBalance_setsSingleOpeningBalanceWithoutDoubleCounting() = runBlocking {
        repository.ensureDefaultCurrencies()
        val viewModel = AccountingViewModel(application)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.addCashBox(
            name = "خزنة عدن",
            initialBalance = 5000.0,
            note = "رصيد افتتاحي"
        )
        // Drain ViewModel coroutines and Room executor
        Thread.sleep(250)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(250)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val box = repository.getAllCashBoxesList().firstOrNull { it.name == "خزنة عدن" }
        assertNotNull(box)
        assertEquals(5000.0, box!!.balance, 0.001)

        val openingTx = repository.getTransactionsForCashBox(box.id)
        assertEquals(1, openingTx.size)
        assertEquals(TransactionType.INCOME, openingTx.first().type)
        assertEquals(5000.0, openingTx.first().amount, 0.001)
        assertEquals("ر.ي", openingTx.first().currency)
    }

    @Test
    fun deleteInvoice_thenCreateNextInvoice_generatesUniqueNonCollidingNumbers() = runBlocking {
        repository.ensureDefaultCurrencies()
        val warehouse = repository.ensureDefaultWarehouse()
        val cashBox = repository.ensureDefaultCashBox()
        val productId = repository.addProduct(
            Product(
                name = "بن يافعي",
                unit = "كيلو",
                costPrice = 100.0,
                sellingPrice = 150.0,
                quantity = 50.0
            ),
            warehouseId = warehouse.id
        )

        val inv1 = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(productId, "بن يافعي", "كيلو", 2.0, 150.0)),
            warehouseId = warehouse.id,
            cashBoxId = cashBox.id,
            isCash = true
        )
        val inv2 = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(productId, "بن يافعي", "كيلو", 3.0, 150.0)),
            warehouseId = warehouse.id,
            cashBoxId = cashBox.id,
            isCash = true
        )
        assertEquals("SL-1001", inv1.invoice.invoiceNumber)
        assertEquals("SL-1002", inv2.invoice.invoiceNumber)

        // Delete the first invoice and verify the next generated sale invoice advances monotonically to SL-1003
        repository.deleteInvoice(inv1.invoice.id)
        val inv3 = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(productId, "بن يافعي", "كيلو", 1.0, 150.0)),
            warehouseId = warehouse.id,
            cashBoxId = cashBox.id,
            isCash = true
        )
        assertEquals("SL-1003", inv3.invoice.invoiceNumber)
    }

    @Test
    fun reconcileCashBox_surplusAndDeficit_generateAccurateJournalsAndRevertCleanlyOnDelete() = runBlocking {
        repository.ensureDefaultCurrencies()
        val boxId = repository.addCashBox(CashBox(name = "صندوق الفحص", balance = 1000.0, isDefault = true))

        // 1. Surplus reconciliation: 1000 -> 1250 (+250 surplus)
        val surplusTx = repository.reconcileCashBox(boxId, actualPhysicalBalance = 1250.0, note = "جرد صباحي")
        assertNotNull(surplusTx)
        assertEquals(250.0, surplusTx!!.amount, 0.001)
        assertEquals("ر.ي", surplusTx.currency)
        assertEquals(1250.0, repository.getCashBoxById(boxId)!!.balance, 0.001)

        val surplusEntry = repository.getJournalEntriesWithLines().first { it.entry.sourceTransactionId == surplusTx.id }
        assertTrue(surplusEntry.isBalanced)
        val surplusCashLine = surplusEntry.lines.first { it.accountCategory == AccountCategory.ASSET }
        val surplusEquityLine = surplusEntry.lines.first { it.accountCategory == AccountCategory.EQUITY }
        assertEquals(250.0, surplusCashLine.debit, 0.001)
        assertEquals(0.0, surplusCashLine.credit, 0.001)
        assertEquals(250.0, surplusEquityLine.credit, 0.001)

        // Delete surplus settlement -> balance returns cleanly from 1250 to 1000
        repository.deleteTransaction(surplusTx)
        assertEquals(1000.0, repository.getCashBoxById(boxId)!!.balance, 0.001)

        // 2. Deficit reconciliation: 1000 -> 800 (-200 deficit)
        val deficitTx = repository.reconcileCashBox(boxId, actualPhysicalBalance = 800.0, note = "جرد مسائي")
        assertNotNull(deficitTx)
        assertEquals(200.0, deficitTx!!.amount, 0.001)
        assertEquals(800.0, repository.getCashBoxById(boxId)!!.balance, 0.001)

        val deficitEntry = repository.getJournalEntriesWithLines().first { it.entry.sourceTransactionId == deficitTx.id }
        assertTrue(deficitEntry.isBalanced)
        val deficitCashLine = deficitEntry.lines.first { it.accountCategory == AccountCategory.ASSET }
        val deficitEquityLine = deficitEntry.lines.first { it.accountCategory == AccountCategory.EQUITY }
        assertEquals(0.0, deficitCashLine.debit, 0.001)
        assertEquals(200.0, deficitCashLine.credit, 0.001)
        assertEquals(200.0, deficitEquityLine.debit, 0.001)

        // Delete deficit settlement -> balance returns cleanly from 800 back to 1000
        repository.deleteTransaction(deficitTx)
        assertEquals(1000.0, repository.getCashBoxById(boxId)!!.balance, 0.001)
    }

    @Test
    fun deleteDefaultCashBox_promotesRemainingBoxAsDefault() = runBlocking {
        database.cashBoxDao().deleteAll()
        val defaultId = repository.addCashBox(CashBox(name = "الرئيسي", balance = 0.0, isDefault = true))
        val secondaryId = repository.addCashBox(CashBox(name = "الاحتياطي", balance = 100.0, isDefault = false))

        val defaultBox = repository.getCashBoxById(defaultId)!!
        repository.deleteCashBox(defaultBox)

        val remaining = repository.getCashBoxById(secondaryId)
        assertNotNull(remaining)
        assertTrue(remaining!!.isDefault)
    }

    @Test
    fun geminiSanitizeJsonAndThreadSafeJournalFormatting_remainConsistent() = runBlocking {
        val service = GeminiAccountingService()
        val wrapped = """
            تم تحليل النص:
            ```json
            {"directivesSummary": "ملخص سليم", "commands": ["صرفت 50 بنزين"]}
            ```
        """.trimIndent()
        val sanitized = service.sanitizeJsonString(wrapped)
        val obj = JSONObject(sanitized)
        assertEquals("ملخص سليم", obj.getString("directivesSummary"))
        assertEquals("صرفت 50 بنزين", obj.getJSONArray("commands").getString(0))

        // Stress DoubleEntryEngine entry number formatting concurrently
        val results = (1..24).map { idx ->
            async(Dispatchers.Default) {
                val tx = TransactionRecord(
                    id = idx.toLong(),
                    type = TransactionType.EXPENSE,
                    amount = 10.0 * idx,
                    currency = "ر.ي",
                    timestamp = 1760000000000L + idx * 1000L
                )
                DoubleEntryEngine.createJournalEntryForTransaction(tx).first.entryNumber
            }
        }.awaitAll()

        assertEquals(24, results.distinct().size)
        assertTrue(results.all { it.startsWith("JV-") })
    }

    @Test
    fun saleCommand_withProductContainingSubwordAakher_doesNotHijackIntoReport() {
        val intent = com.example.ai.LocalAccountingNLP.parse(
            input = "بعت 3 كرتون شاي فاخر للعميل خالد بسعر 65 نقداً",
            availableProducts = listOf("شاي فاخر", "بن يافعي"),
            availableParties = listOf("خالد", "شركة الشاي"),
            defaultCurrencySymbol = "ر.ي"
        )
        assertEquals("SALE_INVOICE", intent.action)
        assertEquals(1, intent.productItems.size)
        assertEquals("شاي فاخر", intent.productItems.first().productName)
        assertEquals("خالد", intent.partyName)
    }
}
