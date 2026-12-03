package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ai.AiPreferencesManager
import com.example.ai.LocalAccountingNLP
import com.example.data.local.AppDatabase
import com.example.data.local.CompanyProfilePreferences
import com.example.data.repository.AccountingRepository
import com.example.localization.LocalIsEnglish
import com.example.security.BiometricPreferences
import com.example.ui.components.MicrophonePermissionDialog
import com.example.ui.components.PermissionPreferences
import com.example.ui.components.hasMicrophonePermission
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppDefaultsAndPermissionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        listOf(
            "smart_accountant_company_profile",
            "smart_accountant_biometric_prefs",
            "smart_accountant_ai_prefs",
            "smart_accountant_permission_prefs"
        ).forEach { prefName ->
            context.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().clear().commit()
        }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun defaultCurrencyIsYemeniRialInRepositoryAndNlp() = runTest {
        val repository = AccountingRepository(db)
        val defaultCurrency = repository.ensureDefaultCurrencies()
        assertEquals("YER", defaultCurrency.code)
        assertEquals("ريال يمني", defaultCurrency.name)
        assertEquals("ر.ي", defaultCurrency.symbol)
        assertTrue(defaultCurrency.isDefault)

        val parsed = LocalAccountingNLP.parse("صرفت 500 ريال بنزين")
        assertEquals("ر.ي", parsed.currency)
    }

    @Test
    fun defaultAiModelIsGemini35FlashLite() {
        assertEquals("gemini-3.5-flash-lite", AiPreferencesManager.DEFAULT_MODEL)
        val aiPrefs = AiPreferencesManager(context)
        assertEquals("gemini-3.5-flash-lite", aiPrefs.selectedModel.value)
        assertEquals("gemini-3.5-flash-lite", aiPrefs.getEffectiveModel())
    }

    @Test
    fun securitySettingsAreDisabledByDefault() {
        val bioPrefs = BiometricPreferences(context)
        assertFalse(bioPrefs.isBiometricEnabled)
        assertFalse(bioPrefs.isLockOnBackgroundEnabled)
    }

    @Test
    fun companyDefaultsToAlMaghzTradingWithBundledLogo() {
        val companyPrefs = CompanyProfilePreferences(context)
        val profile = companyPrefs.getProfile()

        assertEquals("شركة المغز للتجارة", profile.companyName)
        assertTrue(profile.showLogoInReports)
        assertTrue(companyPrefs.isUsingDefaultBundledLogo())

        val logoUri = companyPrefs.getLogoDataUri()
        assertNotNull(logoUri)
        assertTrue(logoUri!!.startsWith("data:image/png;base64,"))

        companyPrefs.removeLogo()
        assertFalse(companyPrefs.isUsingDefaultBundledLogo())
        assertNull(companyPrefs.getLogoDataUri())

        companyPrefs.restoreDefaultLogo()
        assertTrue(companyPrefs.isUsingDefaultBundledLogo())
        assertNotNull(companyPrefs.getLogoDataUri())
    }

    @Test
    fun microphonePermissionDetectionAndArabicDialogWorkCleanly() {
        val app = context as Application
        val shadowApp = Shadows.shadowOf(app)

        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertFalse(hasMicrophonePermission(context))

        var dismissed = false
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalIsEnglish provides false) {
                    MicrophonePermissionDialog(
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("microphone_permission_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("إذن استخدام الميكروفون").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_permission_allow_button").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_permission_later_button").assertIsDisplayed()

        composeRule.onNodeWithTag("mic_permission_later_button").performClick()
        assertTrue(dismissed)

        shadowApp.grantPermissions(Manifest.permission.RECORD_AUDIO)
        assertTrue(hasMicrophonePermission(context))

        val permPrefs = PermissionPreferences(context)
        assertFalse(permPrefs.hasPromptedMicOnLaunch)
        permPrefs.hasPromptedMicOnLaunch = true
        assertTrue(permPrefs.hasPromptedMicOnLaunch)
    }
}
