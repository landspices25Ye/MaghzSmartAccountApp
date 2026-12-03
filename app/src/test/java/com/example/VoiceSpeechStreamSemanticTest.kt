package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AndroidSpeechStreamManager
import com.example.ai.LocalAccountingNLP
import com.example.ai.SemanticOperationType
import com.example.ai.VoiceAccountingContext
import com.example.ai.VoiceRecognitionStatus
import com.example.ai.VoiceStreamSemanticProcessor
import com.example.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceSpeechStreamSemanticTest {

    @Test
    fun `partial dictated Arabic accounting terms map immediately to internal semantic operation types`() {
        val receipt = VoiceStreamSemanticProcessor.analyzeStream("سند قبض")
        assertEquals(SemanticOperationType.CUSTOMER_RECEIPT, receipt.primaryOperation)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, receipt.primaryOperation.linkedTransactionType)

        val interestYield = VoiceStreamSemanticProcessor.analyzeStream("فائدة")
        assertEquals(SemanticOperationType.INCOME_INTEREST_OR_REVENUE, interestYield.primaryOperation)
        assertEquals(TransactionType.INCOME, interestYield.primaryOperation.linkedTransactionType)

        val interestExpense = VoiceStreamSemanticProcessor.analyzeStream("دفعت فائدة قرض")
        assertEquals(SemanticOperationType.EXPENSE_OR_BILL, interestExpense.primaryOperation)
        assertEquals(TransactionType.EXPENSE, interestExpense.primaryOperation.linkedTransactionType)

        val invoice = VoiceStreamSemanticProcessor.analyzeStream("فاتورة")
        assertEquals(SemanticOperationType.SALE_INVOICE, invoice.primaryOperation)
        assertEquals(TransactionType.PRODUCT_SALE, invoice.primaryOperation.linkedTransactionType)

        val purchaseInvoice = VoiceStreamSemanticProcessor.analyzeStream("فاتورة مشتريات")
        assertEquals(SemanticOperationType.PURCHASE_INVOICE, purchaseInvoice.primaryOperation)
        assertEquals(TransactionType.PRODUCT_PURCHASE, purchaseInvoice.primaryOperation.linkedTransactionType)

        val utilityBill = VoiceStreamSemanticProcessor.analyzeStream("فاتورة كهرباء")
        assertEquals(SemanticOperationType.EXPENSE_OR_BILL, utilityBill.primaryOperation)
        assertEquals(TransactionType.EXPENSE, utilityBill.primaryOperation.linkedTransactionType)

        val openingBal = VoiceStreamSemanticProcessor.analyzeStream("رصيد افتتاحي")
        assertEquals(SemanticOperationType.CUSTOMER_OPENING_BALANCE, openingBal.primaryOperation)
        assertEquals(TransactionType.CUSTOMER_NEW_DEBIT, openingBal.primaryOperation.linkedTransactionType)
    }

    @Test
    fun `progressive speech stream resolves spoken numbers, party names, and full operation readiness`() {
        val parties = listOf("خالد", "شركة النور")
        val products = listOf("قهوة عربية", "هيل")

        // Frame 1: initial dictated phrase
        val frame1 = VoiceStreamSemanticProcessor.analyzeStream(
            rawTranscript = "سند قبض",
            availableParties = parties,
            availableProducts = products
        )
        assertEquals(SemanticOperationType.CUSTOMER_RECEIPT, frame1.primaryOperation)
        assertFalse(frame1.isReadyToExecute)

        // Frame 2: spoken Arabic number word streamed before digits
        val frame2 = VoiceStreamSemanticProcessor.analyzeStream(
            rawTranscript = "سند قبض خمسمائة من العميل خالد",
            availableParties = parties,
            availableProducts = products
        )
        assertEquals(SemanticOperationType.CUSTOMER_RECEIPT, frame2.primaryOperation)
        assertEquals(500.0, frame2.extractedAmount ?: 0.0, 0.001)
        assertEquals("خالد", frame2.extractedParty)
        assertTrue(frame2.isReadyToExecute)
        assertEquals(TransactionType.CUSTOMER_RECEIPT, frame2.previewIntent.transactionType)

        // Frame 3: invoice dictation stream with item and party
        val invFrame = VoiceStreamSemanticProcessor.analyzeStream(
            rawTranscript = "فاتورة مبيعات 5 قهوة عربية للعميل شركة النور",
            availableParties = parties,
            availableProducts = products
        )
        assertEquals(SemanticOperationType.SALE_INVOICE, invFrame.primaryOperation)
        assertEquals("قهوة عربية", invFrame.extractedProduct)
        assertEquals("شركة النور", invFrame.extractedParty)
        assertTrue(invFrame.isReadyToExecute)
    }

    @Test
    fun `nlp parses dictated interest income and interest expense phrases accurately`() {
        val bankInterest = LocalAccountingNLP.parse("فائدة بنكية 350")
        assertEquals("TRANSACTION", bankInterest.action)
        assertEquals(TransactionType.INCOME, bankInterest.transactionType)
        assertEquals(350.0, bankInterest.amount, 0.001)

        val simpleInterest = LocalAccountingNLP.parse("فائدة 400")
        assertEquals("TRANSACTION", simpleInterest.action)
        assertEquals(TransactionType.INCOME, simpleInterest.transactionType)
        assertEquals(400.0, simpleInterest.amount, 0.001)

        val loanInterest = LocalAccountingNLP.parse("دفعت فائدة قرض 200")
        assertEquals("TRANSACTION", loanInterest.action)
        assertEquals(TransactionType.EXPENSE, loanInterest.transactionType)
        assertEquals(200.0, loanInterest.amount, 0.001)

        val enIncome = LocalAccountingNLP.parse("bank interest 150")
        assertEquals("TRANSACTION", enIncome.action)
        assertEquals(TransactionType.INCOME, enIncome.transactionType)
        assertEquals(150.0, enIncome.amount, 0.001)

        val enExpense = LocalAccountingNLP.parse("paid loan interest 90")
        assertEquals("TRANSACTION", enExpense.action)
        assertEquals(TransactionType.EXPENSE, enExpense.transactionType)
        assertEquals(90.0, enExpense.amount, 0.001)
    }

    @Test
    fun `speech stream manager updates state flow cleanly on text updates and context changes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = AndroidSpeechStreamManager(context, initialLanguageTag = "ar-SA")

        manager.updateAccountingContext(
            VoiceAccountingContext(
                parties = listOf("أحمد", "مؤسسة الأمل"),
                cashBoxes = listOf("الصندوق الرئيسي"),
                products = listOf("قهوة عربية"),
                warehouses = listOf("المخزن الرئيسي")
            )
        )

        manager.updateTextManually("سند قبض 750 من أحمد")
        val receiptState = manager.streamState.value
        assertEquals(VoiceRecognitionStatus.FINALIZED, receiptState.status)
        assertEquals(SemanticOperationType.CUSTOMER_RECEIPT, receiptState.detectedOperation)
        assertEquals(750.0, receiptState.extractedAmount ?: 0.0, 0.001)
        assertEquals("أحمد", receiptState.extractedParty)

        manager.updateTextManually("فائدة 250")
        val interestState = manager.streamState.value
        assertEquals(SemanticOperationType.INCOME_INTEREST_OR_REVENUE, interestState.detectedOperation)
        assertEquals(250.0, interestState.extractedAmount ?: 0.0, 0.001)

        manager.setLanguageTag("en-US")
        assertEquals("en-US", manager.streamState.value.languageTag)

        manager.clearTranscript()
        assertEquals(VoiceRecognitionStatus.IDLE, manager.streamState.value.status)
        assertEquals("", manager.streamState.value.combinedTranscript)

        manager.destroy()
    }
}
