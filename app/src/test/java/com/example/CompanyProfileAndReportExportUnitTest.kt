package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.ChatReportBreakdownItem
import com.example.ai.ChatReportKind
import com.example.ai.ChatReportKpi
import com.example.ai.ChatReportPayload
import com.example.ai.ChatReportTableRow
import com.example.ai.ReportMetricTone
import com.example.data.local.CompanyProfile
import com.example.data.local.CompanyProfilePreferences
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanyProfileAndReportExportUnitTest {

    private lateinit var context: Context
    private lateinit var prefs: CompanyProfilePreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("smart_accountant_company_profile", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        prefs = CompanyProfilePreferences(context)
    }

    @Test
    fun `company profile preferences save load and remove logo cleanly`() {
        val logoFile = File(context.filesDir, "company_logo_test.png").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        val input = CompanyProfile(
            companyName = "شركة النخبة للتجارة",
            tagline = "تجارة الأجهزة والبرمجيات",
            phone = "0501234567",
            email = "info@nokhba.sa",
            address = "الرياض - العليا",
            taxNumber = "300123456700003",
            footerNote = "شكراً لتعاملكم معنا",
            logoPath = logoFile.absolutePath,
            showLogoInReports = true
        )

        prefs.saveProfile(input)
        val loaded = prefs.getProfile()

        assertEquals("شركة النخبة للتجارة", loaded.companyName)
        assertEquals("تجارة الأجهزة والبرمجيات", loaded.tagline)
        assertEquals("0501234567", loaded.phone)
        assertEquals("info@nokhba.sa", loaded.email)
        assertEquals("الرياض - العليا", loaded.address)
        assertEquals("300123456700003", loaded.taxNumber)
        assertEquals("شكراً لتعاملكم معنا", loaded.footerNote)
        assertTrue(loaded.showLogoInReports)
        assertNotNull(prefs.getLogoDataUri())
        assertTrue(prefs.getLogoDataUri()!!.startsWith("data:image/png;base64,"))

        prefs.removeLogo()
        assertEquals("", prefs.getProfile().logoPath)
        assertNull(prefs.getLogoDataUri())
        assertFalse(logoFile.exists())
    }

    @Test
    fun `structured chat report html orders transactions sequentially before breakdown and applies branding`() {
        val rows = (1..25).map { idx ->
            ChatReportTableRow(
                transactionId = idx.toLong(),
                cells = listOf("$idx", "2026-11-$idx", "مبيعات", "عميل $idx", "${idx * 100} ر.س"),
                tone = ReportMetricTone.INCOME
            )
        }
        val payload = ChatReportPayload(
            kind = ChatReportKind.SALES_PURCHASES_DETAILED,
            title = "تقرير المبيعات التفصيلي",
            subtitle = "كشف كافة الحركات",
            dateRangeLabel = "هذا الشهر",
            kpis = listOf(
                ChatReportKpi("إجمالي المبيعات", "32,500 ر.س", tone = ReportMetricTone.INCOME)
            ),
            highlights = listOf("ارتفاع المبيعات بنسبة 15%"),
            columns = listOf("#", "التاريخ", "النوع", "الطرف", "المبلغ"),
            rows = rows,
            totalsRow = listOf("الإجمالي", "", "", "", "32,500 ر.س"),
            totalRowCount = rows.size,
            breakdownTitle = "التوزيع حسب العميل",
            breakdown = listOf(
                ChatReportBreakdownItem(
                    label = "عميل رئيسي",
                    amountFormatted = "10,000 ر.س",
                    amountValue = 10000.0,
                    count = 5,
                    sharePercent = 40.0
                )
            )
        )

        val profile = CompanyProfile(
            companyName = "مؤسسة الأفق التجارية",
            tagline = "حلول متكاملة",
            phone = "0559988776",
            taxNumber = "310000999900003",
            footerNote = "جميع الحقوق محفوظة لمؤسسة الأفق"
        )
        val fakeLogoUri = "data:image/png;base64,AAAA"

        val html = PdfExportHelper.buildStructuredChatReportHtml(
            payload = payload,
            companyProfile = profile,
            logoDataUri = fakeLogoUri
        )

        // Portrait A4 pagination & natural table flow rules
        assertTrue(html.contains("@page { size: A4 portrait; margin: 10mm; }"))
        assertTrue(html.contains("table.data-table tfoot { display: table-row-group; }"))
        assertTrue(html.contains("page-break-inside: auto;"))

        // Company branding applied
        assertTrue(html.contains("مؤسسة الأفق التجارية"))
        assertTrue(html.contains("حلول متكاملة"))
        assertTrue(html.contains("0559988776"))
        assertTrue(html.contains("310000999900003"))
        assertTrue(html.contains("جميع الحقوق محفوظة لمؤسسة الأفق"))
        assertTrue(html.contains(fakeLogoUri))

        // Sequential layout: detailed table precedes breakdown and highlights
        val tableIdx = html.indexOf("الجدول التفصيلي (25 سجل)")
        val breakdownIdx = html.indexOf("التوزيع حسب العميل")
        val highlightsIdx = html.indexOf("مؤشرات وتنبيهات التقرير")
        assertTrue(tableIdx > 0)
        assertTrue(breakdownIdx > tableIdx)
        assertTrue(highlightsIdx > breakdownIdx)
    }

    @Test
    fun `excel export includes company profile header and footer`() {
        prefs.saveProfile(
            CompanyProfile(
                companyName = "شركة الرواد الحديثة",
                tagline = "مواد البناء",
                phone = "0114445555",
                taxNumber = "300999888700003",
                footerNote = "تقرير معتمد من الإدارة المالية"
            )
        )

        val payload = ChatReportPayload(
            kind = ChatReportKind.EXPENSE_ANALYSIS,
            title = "تحليل المصروفات",
            subtitle = "تقرير دوري",
            dateRangeLabel = "نوفمبر 2026",
            columns = listOf("#", "البند", "المبلغ"),
            rows = listOf(
                ChatReportTableRow(cells = listOf("1", "إيجار", "5000")),
                ChatReportTableRow(cells = listOf("2", "كهرباء", "800"))
            ),
            totalsRow = listOf("الإجمالي", "", "5800"),
            totalRowCount = 2
        )

        val csvFile = ExcelExportHelper.exportStructuredChatReportToExcel(context, payload)
        assertNotNull(csvFile)
        assertTrue(csvFile!!.exists())

        val content = csvFile.readText(Charsets.UTF_8)
        assertTrue(content.contains("شركة الرواد الحديثة - تحليل المصروفات"))
        assertTrue(content.contains("مواد البناء"))
        assertTrue(content.contains("0114445555"))
        assertTrue(content.contains("300999888700003"))
        assertTrue(content.contains("تقرير معتمد من الإدارة المالية"))
        assertTrue(content.contains("إيجار"))
        assertTrue(content.contains("كهرباء"))
    }

    @Test
    fun `generated quick logo saves valid png and invalid uri returns null safely`() {
        val generatedPath = prefs.saveGeneratedLogo(
            companyName = "شركة الأفق الذهبي",
            primaryColorArgb = android.graphics.Color.rgb(21, 101, 192),
            styleIndex = 1
        )
        assertNotNull(generatedPath)
        val file = File(generatedPath!!)
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
        assertTrue(prefs.getLogoDataUri()!!.startsWith("data:image/png;base64,"))

        val invalidResult = prefs.saveLogoFromUri(android.net.Uri.fromFile(File(context.filesDir, "does_not_exist_12345.png")))
        assertNull(invalidResult)
    }
}
