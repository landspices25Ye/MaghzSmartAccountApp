package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransactionEditAndReportsUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        context.getDatabasePath("smart_accountant.db").delete()
        database = AppDatabase.getInstance(context)
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun updateTransaction_amountCashBoxDateAndDescription_revertsAndReappliesBalancesAndJournal() = runBlocking {
        val mainBoxId = database.cashBoxDao().insert(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val bankBoxId = database.cashBoxDao().insert(CashBox(name = "حساب البنك", balance = 2000.0, isDefault = false))

        val oldTime = 1760000000000L
        val newTime = 1760086400000L

        val txId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 200.0,
                cashBoxId = mainBoxId,
                description = "بنزين قديم",
                category = "وقود ومواصلات",
                timestamp = oldTime
            )
        )

        val originalTx = database.transactionDao().getTransactionById(txId)!!
        assertEquals(800.0, database.cashBoxDao().getCashBoxById(mainBoxId)!!.balance, 0.001)

        // Update expense: increase amount to 350, move cashBox to bankBoxId, update timestamp and description
        val result = repository.updateTransaction(
            oldTransaction = originalTx,
            updatedTransaction = originalTx.copy(
                amount = 350.0,
                cashBoxId = bankBoxId,
                description = "وقود سيارة التوصيل (معدل)",
                timestamp = newTime
            )
        )

        assertTrue(result.isSuccess)
        // Main box restored to 1000.0, Bank box deducted by 350.0 -> 1650.0
        assertEquals(1000.0, database.cashBoxDao().getCashBoxById(mainBoxId)!!.balance, 0.001)
        assertEquals(1650.0, database.cashBoxDao().getCashBoxById(bankBoxId)!!.balance, 0.001)

        val updated = database.transactionDao().getTransactionById(txId)!!
        assertEquals(350.0, updated.amount, 0.001)
        assertEquals(bankBoxId, updated.cashBoxId)
        assertEquals("وقود سيارة التوصيل (معدل)", updated.description)
        assertEquals(newTime, updated.timestamp)

        // Verify double-entry journal entry updated and balanced
        val entries = repository.getJournalEntriesWithLines().filter { it.entry.sourceTransactionId == txId }
        assertEquals(1, entries.size)
        val entry = entries.first()
        assertTrue(entry.isBalanced)
        assertEquals(350.0, entry.totalDebit, 0.001)
        assertEquals(350.0, entry.totalCredit, 0.001)
        assertEquals(newTime, entry.entry.timestamp)
    }

    @Test
    fun updateTransaction_switchingTypeBetweenExpenseReceiptAndTransfer_preservesAccountingIntegrity() = runBlocking {
        val box1Id = database.cashBoxDao().insert(CashBox(name = "الخزينة 1", balance = 5000.0, isDefault = true))
        val box2Id = database.cashBoxDao().insert(CashBox(name = "الخزينة 2", balance = 1000.0, isDefault = false))
        val customerId = database.partyDao().insert(Party(name = "شركة الأفق", type = PartyType.CUSTOMER, balance = 1500.0))

        // 1. Start as EXPENSE of 500 from box1 -> box1 = 4500
        val txId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 500.0,
                cashBoxId = box1Id,
                description = "عملية بالخطأ كمصروف"
            )
        )
        val initialTx = database.transactionDao().getTransactionById(txId)!!
        assertEquals(4500.0, database.cashBoxDao().getCashBoxById(box1Id)!!.balance, 0.001)

        // 2. Edit to CUSTOMER_RECEIPT of 600 into box1 from customerId -> box1 = 5000 + 600 = 5600, customer = 1500 - 600 = 900
        val step2 = repository.updateTransaction(
            initialTx,
            initialTx.copy(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 600.0,
                cashBoxId = box1Id,
                partyId = customerId,
                description = "تصحيح: قبض دفعة من شركة الأفق"
            )
        )
        assertTrue(step2.isSuccess)
        assertEquals(5600.0, database.cashBoxDao().getCashBoxById(box1Id)!!.balance, 0.001)
        assertEquals(900.0, database.partyDao().getPartyById(customerId)!!.balance, 0.001)

        // 3. Edit to TRANSFER of 1000 from box1 to box2 -> customer restored to 1500, box1 = 5000 - 1000 = 4000, box2 = 1000 + 1000 = 2000
        val txAfterStep2 = step2.getOrThrow()
        val step3 = repository.updateTransaction(
            txAfterStep2,
            txAfterStep2.copy(
                type = TransactionType.TRANSFER,
                amount = 1000.0,
                cashBoxId = box1Id,
                targetCashBoxId = box2Id,
                partyId = null,
                description = "تحويل بين الخزائن"
            )
        )
        assertTrue(step3.isSuccess)
        assertEquals(4000.0, database.cashBoxDao().getCashBoxById(box1Id)!!.balance, 0.001)
        assertEquals(2000.0, database.cashBoxDao().getCashBoxById(box2Id)!!.balance, 0.001)
        assertEquals(1500.0, database.partyDao().getPartyById(customerId)!!.balance, 0.001)
    }

    @Test
    fun updateTransaction_invoiceLinkedMetadataOnly_syncsInvoiceAndJournalWithoutCorruptingStock() = runBlocking {
        val boxId = database.cashBoxDao().insert(CashBox(name = "الصندوق", balance = 0.0, isDefault = true))
        val productId = database.productDao().insert(
            Product(name = "هيل فاخر", unit = "كجم", sellingPrice = 100.0, costPrice = 60.0, quantity = 10.0)
        )
        val wh = repository.ensureDefaultWarehouse()
        database.warehouseStockDao().upsert(
            com.example.data.model.WarehouseStock(warehouseId = wh.id, productId = productId, quantity = 10.0)
        )

        val invoiceWithLines = repository.recordSaleInvoice(
            lines = listOf(InvoiceLineDraft(productId = productId, productName = "هيل فاخر", unit = "كجم", quantity = 2.0, unitPrice = 100.0)),
            warehouseId = wh.id,
            cashBoxId = boxId,
            isCash = true,
            note = "ملاحظة قديمة"
        )

        val txId = invoiceWithLines.invoice.transactionId!!
        val originalTx = database.transactionDao().getTransactionById(txId)!!
        val updatedTime = 1761000000000L

        val result = repository.updateTransaction(
            originalTx,
            originalTx.copy(
                amount = 9999.0, // Should be ignored for invoice-linked tx to keep stock/invoice integral
                description = "فاتورة مبيعات معدلة الوصف",
                timestamp = updatedTime
            )
        )
        assertTrue(result.isSuccess)

        val afterTx = database.transactionDao().getTransactionById(txId)!!
        assertEquals(200.0, afterTx.amount, 0.001)
        assertEquals("فاتورة مبيعات معدلة الوصف", afterTx.description)
        assertEquals(updatedTime, afterTx.timestamp)

        val afterInvoice = database.invoiceDao().getInvoiceWithLinesById(invoiceWithLines.invoice.id)!!.invoice
        assertEquals("فاتورة مبيعات معدلة الوصف", afterInvoice.note)
        assertEquals(updatedTime, afterInvoice.timestamp)

        val linkedJournal = database.journalEntryDao().getEntryBySourceTransaction(txId)
        assertNotNull(linkedJournal)
        assertEquals("فاتورة مبيعات معدلة الوصف", linkedJournal!!.description)
        assertEquals(updatedTime, linkedJournal.timestamp)
    }

    @Test
    fun updateTransaction_rejectsInvalidAmountOrSameBoxTransfer_leavingDataUntouched() = runBlocking {
        val boxId = database.cashBoxDao().insert(CashBox(name = "الصندوق", balance = 500.0, isDefault = true))
        val txId = repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.INCOME,
                amount = 100.0,
                cashBoxId = boxId,
                description = "إيراد صحيح"
            )
        )
        val tx = database.transactionDao().getTransactionById(txId)!!
        assertEquals(600.0, database.cashBoxDao().getCashBoxById(boxId)!!.balance, 0.001)

        val invalidZero = repository.updateTransaction(tx, tx.copy(amount = 0.0))
        assertTrue(invalidZero.isFailure)

        val invalidSameTransfer = repository.updateTransaction(
            tx,
            tx.copy(type = TransactionType.TRANSFER, cashBoxId = boxId, targetCashBoxId = boxId)
        )
        assertTrue(invalidSameTransfer.isFailure)

        assertEquals(600.0, database.cashBoxDao().getCashBoxById(boxId)!!.balance, 0.001)
        assertEquals(100.0, database.transactionDao().getTransactionById(txId)!!.amount, 0.001)
    }
}
