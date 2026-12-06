package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AccountingAssistant
import com.example.ai.CommandPreprocessor
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.model.CashBox
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.domain.BatchInternalVerifier
import com.example.domain.ConflictSeverity
import com.example.domain.PreAiLineInput
import com.example.domain.VerificationStatus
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchDeepSchemaMappingTest {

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

    @Test
    fun `add party maps phone and balance cleanly while saving unmapped fields into notes`() = runBlocking {
        repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val assistant = AccountingAssistant()

        val result = assistant.processUserSpeechOrText(
            input = "أضف العميل شركة الأفق للتجارة برقم 771234567 برصيد 2500 العنوان: صنعاء شارع الزبيري الرقم الضريبي: 30012345 البريد: info@ofoq.com ملاحظة: تعامل ممتاز",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList()
        )

        assertTrue(result.isSuccess)
        val party = repository.getAllPartiesList().firstOrNull { it.name.contains("شركة الأفق للتجارة") }
        assertNotNull(party)
        assertEquals(PartyType.CUSTOMER, party!!.type)
        assertEquals("771234567", party.phone)
        assertEquals(2500.0, party.balance, 0.01)
        assertTrue(party.notes.contains("صنعاء شارع الزبيري"))
        assertTrue(party.notes.contains("30012345"))
        assertTrue(party.notes.contains("info@ofoq.com"))
        assertTrue(party.notes.contains("تعامل ممتاز"))
    }

    @Test
    fun `add product maps sku minAlert category prices and saves unmapped attributes to note`() = runBlocking {
        repository.addWarehouse(Warehouse(name = "المخزن الرئيسي", isDefault = true))
        val assistant = AccountingAssistant()

        val result = assistant.processUserSpeechOrText(
            input = "أضف صنف زيت نباتي كود SKU-9981 تصنيف زيوت وحدة جالون بسعر شراء 3500 بسعر بيع 4200 بكمية 20 حد التنبيه 4 الضمان: سنة واحدة ملاحظة: حفظ في مكان بارد",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingWarehouses = repository.getAllWarehousesList()
        )

        assertTrue(result.isSuccess)
        val product = repository.getAllProductsList().firstOrNull { it.name.contains("زيت نباتي") }
        assertNotNull(product)
        assertEquals("SKU-9981", product!!.sku)
        assertEquals("زيوت", product.category)
        assertEquals("جالون", product.unit)
        assertEquals(3500.0, product.costPrice, 0.01)
        assertEquals(4200.0, product.sellingPrice, 0.01)
        assertEquals(20.0, product.quantity, 0.01)
        assertEquals(4.0, product.minAlertQuantity, 0.01)
        assertTrue(product.note.contains("سنة واحدة"))
        assertTrue(product.note.contains("حفظ في مكان بارد"))
    }

    @Test
    fun `add warehouse maps location and manager while saving contact phone and note into Warehouse note`() = runBlocking {
        val assistant = AccountingAssistant()

        val result = assistant.processUserSpeechOrText(
            input = "أضف مخزن فرع عدن الموقع: المنطقة الحرة عدن المدير: سالم باحكيم هاتف 770998877 ملاحظة: مستودع مبرد",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingWarehouses = repository.getAllWarehousesList()
        )

        assertTrue(result.isSuccess)
        val wh = repository.getAllWarehousesList().firstOrNull { it.name.contains("فرع عدن") }
        assertNotNull(wh)
        assertEquals("المنطقة الحرة عدن", wh!!.location)
        assertEquals("سالم باحكيم", wh.managerName)
        assertTrue(wh.note.contains("770998877"))
        assertTrue(wh.note.contains("مستودع مبرد"))
    }

    @Test
    fun `add expense category maps monthlyBudget and preserves note`() = runBlocking {
        val assistant = AccountingAssistant()

        val result = assistant.processUserSpeechOrText(
            input = "أضف بند مصروف صيانة مولدات بميزانية 150000 ملاحظة: فحص دوري شهري",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingCategories = repository.getAllExpenseCategoriesList()
        )

        assertTrue(result.isSuccess)
        val cat = repository.getAllExpenseCategoriesList().firstOrNull { it.name.contains("صيانة مولدات") }
        assertNotNull(cat)
        assertEquals(150000.0, cat!!.monthlyBudget, 0.01)
        assertTrue(cat.note.contains("فحص دوري شهري"))
    }

    @Test
    fun `multi column tabular batch distinguishes phone from balance and stores extra columns in notes`() = runBlocking {
        repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 5000.0, isDefault = true))
        val preprocessor = CommandPreprocessor()
        val prompt = """
            ضيف العملاء التاليين:
            الاسم | الرصيد | التاريخ | الهاتف | العنوان
            أحمد منصور | 1200 | 10-8-2026 | 773344556 | حي حدة
            مؤسسة النور | 0 | 11-8-2026 | 774455667 | شارع تعز - عميل جملة
        """.trimIndent()

        val preprocessed = preprocessor.processPrompt(userPrompt = prompt)
        assertEquals(2, preprocessed.atomizedCommands.size)

        val firstIntent = preprocessed.atomizedCommands[0].parsedIntent!!
        assertEquals("أحمد منصور", firstIntent.partyName)
        assertEquals(1200.0, firstIntent.initialBalance, 0.01)
        assertEquals("773344556", firstIntent.partyPhone)
        assertTrue(firstIntent.extraNotes.orEmpty().contains("حي حدة"))

        val secondIntent = preprocessed.atomizedCommands[1].parsedIntent!!
        assertEquals("مؤسسة النور", secondIntent.partyName)
        assertEquals(0.0, secondIntent.initialBalance, 0.01)
        assertEquals("774455667", secondIntent.partyPhone)
        assertTrue(secondIntent.extraNotes.orEmpty().contains("شارع تعز"))
    }

    @Test
    fun `missing required fields are strictly blocked and never fabricated or zeroed`() = runBlocking {
        val whId = repository.addWarehouse(Warehouse(name = "المخزن الرئيسي", isDefault = true))
        val boxId = repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 5000.0, isDefault = true))
        val prodId = repository.addProduct(Product(name = "قهوة عربية", sellingPrice = 80.0, quantity = 10.0), warehouseId = whId)

        val lines = listOf(
            "أضف عميل جديد",
            "أضف مخزن جديد",
            "بعت 3 قهوة عربية بسعر 80 بالآجل",
            "حول 4 قهوة عربية من المخزن الرئيسي",
            "جرد صنف قهوة عربية",
            "سند قبض من العميل خالد",
            "حول 500 من الصندوق الرئيسي"
        )

        val preInputs = lines.mapIndexed { idx, line ->
            PreAiLineInput(
                lineIndex = idx + 1,
                rawText = line,
                preParsedIntent = LocalAccountingNLP.parse(
                    input = line,
                    availableProducts = listOf("قهوة عربية"),
                    availableWarehouses = listOf("المخزن الرئيسي"),
                    availableCashBoxes = listOf("الصندوق الرئيسي")
                )
            )
        }

        val report = BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = preInputs,
            existingProducts = listOf("قهوة عربية"),
            existingWarehouses = listOf("المخزن الرئيسي"),
            existingCashBoxes = listOf("الصندوق الرئيسي")
        )

        assertEquals(VerificationStatus.BLOCKED, report.status)
        assertEquals(lines.size, report.blockedCount)
        lines.indices.forEach { idx ->
            val findings = report.perCommandFindings[idx + 1].orEmpty()
            assertTrue("Line #${idx + 1} must be CRITICAL", findings.any { it.severity == ConflictSeverity.CRITICAL })
        }

        // Also ensure execution layer rejects placeholder creation and never zeroes stock/balances
        val assistant = AccountingAssistant()
        for (cmd in lines) {
            val res = assistant.processUserSpeechOrText(
                input = cmd,
                repository = repository,
                existingParties = repository.getAllPartiesList(),
                existingBoxes = repository.getAllCashBoxesList(),
                existingProducts = repository.getAllProductsList(),
                existingWarehouses = repository.getAllWarehousesList(),
                existingWarehouseStocks = repository.getAllWarehouseStocksList()
            )
            assertFalse("Command '$cmd' must fail execution", res.isSuccess)
        }

        assertNull(repository.getAllPartiesList().firstOrNull { it.name.contains("عميل جديد") })
        assertNull(repository.getAllWarehousesList().firstOrNull { it.name.contains("مخزن جديد") })
        assertEquals(10.0, repository.getProductById(prodId)!!.quantity, 0.01)
        assertEquals(5000.0, repository.getCashBoxById(boxId)!!.balance, 0.01)
    }

    @Test
    fun `commands with valid schema defaults succeed and track defaulted fields transparently`() = runBlocking {
        val whId = repository.addWarehouse(Warehouse(name = "المخزن الرئيسي", isDefault = true))
        repository.addCashBox(CashBox(name = "الصندوق الرئيسي", balance = 1000.0, isDefault = true))
        val prodId = repository.addProduct(Product(name = "شاي عدني", sellingPrice = 50.0, quantity = 12.0), warehouseId = whId)

        val parsedCashSale = LocalAccountingNLP.parse(
            input = "بعت 2 شاي عدني بسعر 50 ملاحظة: تسليم فوري بالمحل",
            availableProducts = listOf("شاي عدني")
        )

        assertTrue(parsedCashSale.missingRequiredFields.isEmpty())
        assertTrue(parsedCashSale.defaultedFields.any { it.contains("المخزن") })
        assertTrue(parsedCashSale.defaultedFields.any { it.contains("الدفع") })
        assertTrue(parsedCashSale.defaultedFields.any { it.contains("الصندوق") })
        assertTrue(parsedCashSale.defaultedFields.any { it.contains("التاريخ") })
        assertTrue(parsedCashSale.extraNotes.orEmpty().contains("تسليم فوري بالمحل"))

        val assistant = AccountingAssistant()
        val res = assistant.processUserSpeechOrText(
            input = "بعت 2 شاي عدني بسعر 50 ملاحظة: تسليم فوري بالمحل",
            repository = repository,
            existingParties = repository.getAllPartiesList(),
            existingBoxes = repository.getAllCashBoxesList(),
            existingProducts = repository.getAllProductsList(),
            existingWarehouses = repository.getAllWarehousesList(),
            existingWarehouseStocks = repository.getAllWarehouseStocksList()
        )
        assertTrue(res.isSuccess)
        val invoice = repository.getAllInvoicesList().firstOrNull()
        assertNotNull(invoice)
        assertTrue(invoice!!.note.contains("تسليم فوري بالمحل"))
        assertEquals(10.0, repository.getProductById(prodId)!!.quantity, 0.01)
    }
}
