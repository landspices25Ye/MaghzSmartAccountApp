package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.ArabicDateParser
import com.example.ai.CommandPreprocessor
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.PartyType
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchCommandsEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DateAndAntiTruncationUnitTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository
    private lateinit var context: Context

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

    private fun assertCalendarDate(timestamp: Long, expectedYear: Int, expectedMonth1Based: Int, expectedDay: Int) {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        assertEquals("Year mismatch", expectedYear, cal.get(Calendar.YEAR))
        assertEquals("Month mismatch", expectedMonth1Based, cal.get(Calendar.MONTH) + 1)
        assertEquals("Day mismatch", expectedDay, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `splitBatchText never strips leading dates while removing list bullets and numbering`() {
        val input = """
            1. قبضت 500 من العميل أحمد
            2) صرفت 120 بنزين
            3- سددت للمورد سالم 300
            27-8-2026 قبضت 450 من العميل خالد
            1-9-2026 اشتريت 5 قهوة بسعر 50
            2026-08-27 صرفت 80 ضيافة
            1.5 كيلو قهوة عربية
        """.trimIndent()

        val lines = BatchCommandsEngine.splitBatchText(input)
        assertEquals(7, lines.size)
        assertEquals("قبضت 500 من العميل أحمد", lines[0])
        assertEquals("صرفت 120 بنزين", lines[1])
        assertEquals("سددت للمورد سالم 300", lines[2])
        assertEquals("27-8-2026 قبضت 450 من العميل خالد", lines[3])
        assertEquals("1-9-2026 اشتريت 5 قهوة بسعر 50", lines[4])
        assertEquals("2026-08-27 صرفت 80 ضيافة", lines[5])
        assertEquals("1.5 كيلو قهوة عربية", lines[6])
    }

    @Test
    fun `tabular customer import preserves full names with embedded digits and applies exact opening balance dates`() = runBlocking {
        val assistant = AccountingAssistant()
        val prompt = """
            ضيف العملاء التاليين مع أرصدتهم وتاريخ الرصيد كما في الجدول التالي:
            اسم العميل   الرصيد   تاريخ الرصيد
            العميل 1    56644    27-8-2026
            العميل 2    2300     27-8-2026
            شركة النور التجارية الحديثة رقم 4   15400   15/09/2026
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val preprocessed = preprocessor.processPrompt(userPrompt = prompt)
        assertEquals(3, preprocessed.atomizedCommands.size)

        val c1Intent = preprocessed.atomizedCommands[0].parsedIntent!!
        assertEquals("العميل 1", c1Intent.partyName)
        assertEquals(56644.0, c1Intent.initialBalance, 0.01)
        assertEquals("27-08-2026", c1Intent.transactionDateLabel)
        assertNotNull(c1Intent.transactionDateMillis)
        assertCalendarDate(c1Intent.transactionDateMillis!!, 2026, 8, 27)

        val c3Intent = preprocessed.atomizedCommands[2].parsedIntent!!
        assertEquals("شركة النور التجارية الحديثة رقم 4", c3Intent.partyName)
        assertEquals(15400.0, c3Intent.initialBalance, 0.01)
        assertEquals("15-09-2026", c3Intent.transactionDateLabel)
        assertCalendarDate(c3Intent.transactionDateMillis!!, 2026, 9, 15)

        val result = assistant.processUserSpeechOrText(
            input = prompt,
            repository = repository,
            existingParties = emptyList(),
            existingBoxes = listOf(repository.ensureDefaultCashBox())
        )
        assertTrue(result.isSuccess)

        val parties = repository.getAllPartiesList()
        val p1 = parties.firstOrNull { it.name == "العميل 1" }
        val p2 = parties.firstOrNull { it.name == "العميل 2" }
        val p3 = parties.firstOrNull { it.name == "شركة النور التجارية الحديثة رقم 4" }

        assertNotNull("Customer 'العميل 1' must be preserved verbatim", p1)
        assertNotNull("Customer 'العميل 2' must be preserved verbatim", p2)
        assertNotNull("Customer multi-word name with embedded digit must be preserved", p3)

        assertEquals(56644.0, p1!!.balance, 0.01)
        assertEquals(2300.0, p2!!.balance, 0.01)
        assertEquals(15400.0, p3!!.balance, 0.01)

        assertCalendarDate(p1.createdAt, 2026, 8, 27)
        assertCalendarDate(p3.createdAt, 2026, 9, 15)

        val txs = repository.getAllTransactionsList()
        val p1Tx = txs.first { it.partyId == p1.id }
        val p3Tx = txs.first { it.partyId == p3.id }
        assertCalendarDate(p1Tx.timestamp, 2026, 8, 27)
        assertCalendarDate(p3Tx.timestamp, 2026, 9, 15)

        val entries = repository.getAllJournalEntries()
        val p1Jv = entries.first { it.sourceTransactionId == p1Tx.id }
        assertCalendarDate(p1Jv.timestamp, 2026, 8, 27)
    }

    @Test
    fun `opening balance for cash box and dated operations across all types persist exact timestamps and fallback to device time`() = runBlocking {
        val assistant = AccountingAssistant()
        val defaultBox = repository.ensureDefaultCashBox()
        repository.ensureDefaultWarehouse()

        // 1. Add CashBox with opening balance and date
        val boxRes = assistant.processUserSpeechOrText(
            input = "أضف صندوق العهدة الفرعي برصيد 10000 بتاريخ 01-01-2026",
            repository = repository,
            existingParties = emptyList(),
            existingBoxes = listOf(defaultBox)
        )
        assertTrue(boxRes.isSuccess)
        val boxes = repository.getAllCashBoxesList()
        val custodyBox = boxes.firstOrNull { it.name.contains("العهدة الفرعي") }
        assertNotNull(custodyBox)
        assertEquals(10000.0, custodyBox!!.balance, 0.01)
        assertCalendarDate(custodyBox.createdAt, 2026, 1, 1)
        val custodyOpeningTx = repository.getAllTransactionsList().first { it.cashBoxId == custodyBox.id }
        assertCalendarDate(custodyOpeningTx.timestamp, 2026, 1, 1)

        // 2. Purchase invoice with explicit date
        val purchaseRes = assistant.processUserSpeechOrText(
            input = "اشتريت 10 قهوة عربية مختصة بسعر 50 من المورد شركة البن الوطنية المتحدة بتاريخ 10-03-2026",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = boxes
        )
        assertTrue(purchaseRes.isSuccess)
        val purchaseInvoice = repository.getAllInvoicesList().first { it.type == com.example.data.model.InvoiceType.PURCHASE }
        assertCalendarDate(purchaseInvoice.timestamp, 2026, 3, 10)
        assertCalendarDate(purchaseRes.executedTransaction!!.timestamp, 2026, 3, 10)

        // 3. Sale invoice with Arabic month name
        val saleRes = assistant.processUserSpeechOrText(
            input = "بعت 3 قهوة عربية مختصة للعميل مؤسسة الرواد التجارية بسعر 90 بتاريخ 15 أغسطس 2026",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = boxes
        )
        assertTrue(saleRes.isSuccess)
        val saleInvoice = repository.getAllInvoicesList().first { it.type == com.example.data.model.InvoiceType.SALE }
        assertCalendarDate(saleInvoice.timestamp, 2026, 8, 15)
        val saleMovement = repository.getAllMovementsList().first { it.invoiceId == saleInvoice.id }
        assertCalendarDate(saleMovement.timestamp, 2026, 8, 15)

        // 4. Undated expense must default to current device time window
        val beforeDevice = System.currentTimeMillis() - 2000L
        val undatedRes = assistant.processUserSpeechOrText(
            input = "صرفت 75 ريال مصروف صيانة كهرباء المحل",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = boxes
        )
        val afterDevice = System.currentTimeMillis() + 2000L
        assertTrue(undatedRes.isSuccess)
        val undatedTx = undatedRes.executedTransaction!!
        assertTrue("Undated tx must use current device time", undatedTx.timestamp in beforeDevice..afterDevice)

        // 5. Relative date ("أمس")
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayRes = assistant.processUserSpeechOrText(
            input = "قبضت 200 من العميل مؤسسة الرواد التجارية أمس",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = boxes
        )
        assertTrue(yesterdayRes.isSuccess)
        assertCalendarDate(
            yesterdayRes.executedTransaction!!.timestamp,
            yesterdayCal.get(Calendar.YEAR),
            yesterdayCal.get(Calendar.MONTH) + 1,
            yesterdayCal.get(Calendar.DAY_OF_MONTH)
        )
    }

    @Test
    fun `block date directive propagates across lines and batch output is never truncated at 110 chars`() = runBlocking {
        val assistant = AccountingAssistant()
        val defaultBox = repository.ensureDefaultCashBox()

        val longPrompt = """
            تاريخ العمليات 10-08-2026:
            صرفت 150 ريال مصروف صيانة وقطع غيار شاحنات التوزيع الإقليمية في الفرع الشمالي
            قبضت 900 ريال من العميل شركة المستقبل للتوريدات والخدمات اللوجستية المتكاملة دفعة من الحساب
        """.trimIndent()

        val preprocessor = CommandPreprocessor()
        val preprocessed = preprocessor.processPrompt(userPrompt = longPrompt)
        assertEquals(2, preprocessed.atomizedCommands.size)
        preprocessed.atomizedCommands.forEach { cmd ->
            assertEquals("10-08-2026", cmd.parsedIntent?.transactionDateLabel)
            assertCalendarDate(cmd.parsedIntent!!.transactionDateMillis!!, 2026, 8, 10)
        }

        val batchResult = assistant.processUserSpeechOrText(
            input = longPrompt,
            repository = repository,
            existingParties = emptyList(),
            existingBoxes = listOf(defaultBox)
        )
        assertTrue(batchResult.isSuccess)
        // Verify full command text and full party name are preserved in output without 110-char truncation
        assertTrue(batchResult.reply.contains("شركة المستقبل للتوريدات والخدمات اللوجستية المتكاملة"))
        assertTrue(batchResult.reply.contains("10-08-2026"))
        assertFalse(batchResult.reply.contains("..."))

        val txs = repository.getAllTransactionsList()
        assertEquals(2, txs.size)
        txs.forEach { tx ->
            assertCalendarDate(tx.timestamp, 2026, 8, 10)
        }
    }

    @Test
    fun `local NLP returns null transactionDateMillis when user omits date and avoids confusing date digits with amounts`() {
        val undated = LocalAccountingNLP.parse("صرفت 250 ريال ضيافة للمكتب")
        assertNull(undated.transactionDateMillis)
        assertNull(undated.transactionDateLabel)
        assertEquals(250.0, undated.amount, 0.01)

        val dated = LocalAccountingNLP.parse("27-8-2026 صرفت 250 ريال ضيافة للمكتب")
        assertNotNull(dated.transactionDateMillis)
        assertEquals("27-08-2026", dated.transactionDateLabel)
        assertEquals(250.0, dated.amount, 0.01)

        val tabRow = ArabicDateParser.parseTabularEntityRow("العميل 1    56644    27-8-2026", "عميل")
        assertNotNull(tabRow)
        assertEquals("العميل 1", tabRow!!.entityName)
        assertEquals(56644.0, tabRow.balance, 0.01)
        assertEquals("27-08-2026", tabRow.dateLabel)
    }
}
