package com.example

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.localization.LocalIsEnglish
import com.example.ui.screens.AboutDeveloperConfig
import com.example.ui.screens.AboutUsScreen
import com.example.ui.screens.compareSemanticVersions
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AboutUsScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun arabicAboutUsScreenDisplaysDeveloperContactsVersionDateAndActions() {
        var backPressed = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalIsEnglish provides false) {
                    AboutUsScreen(onBack = { backPressed = true })
                }
            }
        }

        val listNode = composeRule.onNodeWithTag("about_us_scroll_list")
        composeRule.onNodeWithTag("about_us_screen_root").assertIsDisplayed()
        composeRule.onNodeWithText("من نحن والمطور").assertIsDisplayed()
        composeRule.onAllNodesWithText("تاريخ الإصدار: ${BuildConfig.BUILD_DATE}")
            .onFirst()
            .assertIsDisplayed()

        listNode.performScrollToKey("app_overview")
        composeRule.onNodeWithText("لمحة عن التطبيق").assertIsDisplayed()

        listNode.performScrollToKey("developer_profile")
        composeRule.onNodeWithText(AboutDeveloperConfig.DEVELOPER_NAME_AR).assertIsDisplayed()

        listNode.performScrollToKey("contact_and_links")
        composeRule.onNodeWithTag("about_whatsapp_message_button").assertIsDisplayed()
        composeRule.onNodeWithTag("about_email_message_button").assertIsDisplayed()
        composeRule.onNodeWithTag("about_compose_message_button").assertIsDisplayed()
        composeRule.onNodeWithTag("about_whatsapp_row").performScrollTo()
        composeRule.onNodeWithText(AboutDeveloperConfig.WHATSAPP_DISPLAY).assertIsDisplayed()
        composeRule.onNodeWithTag("about_email_row").performScrollTo()
        composeRule.onNodeWithText(AboutDeveloperConfig.EMAIL).assertIsDisplayed()
        composeRule.onNodeWithTag("about_github_row").performScrollTo()
        composeRule.onNodeWithText(AboutDeveloperConfig.GITHUB_DISPLAY).assertIsDisplayed()
        composeRule.onNodeWithTag("about_website_row").performScrollTo()
        composeRule.onNodeWithText(AboutDeveloperConfig.WEBSITE_DISPLAY).assertIsDisplayed()

        listNode.performScrollToKey("version_update_download")
        composeRule.onNodeWithText(
            "الإصدار ${BuildConfig.VERSION_NAME} (رقم البناء ${BuildConfig.VERSION_CODE})"
        ).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("تاريخ الإصدار: ${BuildConfig.BUILD_DATE}")
            .onFirst()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("about_check_updates_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_download_app_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_share_app_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("about_back_button").performClick()
        assertTrue(backPressed)
    }

    @Test
    fun englishAboutUsScreenDisplaysVersionAndDateAndTriggersWhatsAppAndEmailIntents() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)

        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalIsEnglish provides true) {
                    AboutUsScreen(onBack = {})
                }
            }
        }

        val listNode = composeRule.onNodeWithTag("about_us_scroll_list")
        composeRule.onNodeWithText("About Us & Developer").assertIsDisplayed()
        composeRule.onNodeWithText("Date: ${BuildConfig.BUILD_DATE}").assertIsDisplayed()

        listNode.performScrollToKey("developer_profile")
        composeRule.onNodeWithText(AboutDeveloperConfig.DEVELOPER_NAME_EN).assertIsDisplayed()

        listNode.performScrollToKey("contact_and_links")
        composeRule.onNodeWithTag("about_whatsapp_message_button").performClick()
        composeRule.waitForIdle()

        val whatsappIntent = shadowApp.nextStartedActivity
        assertNotNull(whatsappIntent)
        assertEquals(Intent.ACTION_VIEW, whatsappIntent.action)
        val whatsappData = whatsappIntent.dataString.orEmpty()
        assertTrue(whatsappData.contains("whatsapp://send"))
        assertTrue(whatsappData.contains(AboutDeveloperConfig.WHATSAPP_RAW))
        assertTrue(whatsappData.contains(BuildConfig.VERSION_NAME))
        assertTrue(whatsappData.contains(BuildConfig.BUILD_DATE))

        composeRule.onNodeWithTag("about_email_message_button").performClick()
        composeRule.waitForIdle()

        val emailIntent = shadowApp.nextStartedActivity
        assertNotNull(emailIntent)
        assertEquals(Intent.ACTION_SENDTO, emailIntent.action)
        assertEquals("mailto:", emailIntent.dataString)
        val recipients = emailIntent.getStringArrayExtra(Intent.EXTRA_EMAIL)
        assertEquals(AboutDeveloperConfig.EMAIL, recipients?.firstOrNull())
        val subject = emailIntent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val body = emailIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(subject.contains(BuildConfig.VERSION_NAME))
        assertTrue(body.contains(BuildConfig.BUILD_DATE))

        // Open custom message dialog and send via Email
        composeRule.onNodeWithTag("about_compose_message_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_compose_message_input").performTextInput("Need custom invoice report")
        composeRule.onNodeWithTag("about_dialog_send_email").performClick()
        composeRule.waitForIdle()

        val customEmailIntent = shadowApp.nextStartedActivity
        assertNotNull(customEmailIntent)
        val customBody = customEmailIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(customBody.contains("Need custom invoice report"))

        listNode.performScrollToKey("version_update_download")
        composeRule.onNodeWithText("Version, Updates & Download").assertIsDisplayed()
        composeRule.onNodeWithText("Release Date: ${BuildConfig.BUILD_DATE}").assertIsDisplayed()
    }

    @Test
    fun semanticVersionComparisonWorksForUpdates() {
        assertTrue(compareSemanticVersions("1.1.0", "1.0") > 0)
        assertTrue(compareSemanticVersions("2.0", "1.9.9") > 0)
        assertEquals(0, compareSemanticVersions("1.0.0", "1.0"))
        assertTrue(compareSemanticVersions("0.9", "1.0") < 0)
    }

    @Test
    fun buildConfigHasValidSemVerAndMinimumVersionCode() {
        val semVerPattern = Regex("""^\d+\.\d+\.\d+(?:[-+].+)?$""")
        assertTrue(
            "Expected semantic version name, got '${BuildConfig.VERSION_NAME}'",
            semVerPattern.matches(BuildConfig.VERSION_NAME)
        )
        assertTrue(
            "Expected VERSION_CODE >= 4, got ${BuildConfig.VERSION_CODE}",
            BuildConfig.VERSION_CODE >= 4
        )
        assertTrue(BuildConfig.BUILD_DATE.isNotBlank())
    }
}
