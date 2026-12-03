package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.localization.LocalIsEnglish
import com.example.ui.screens.AboutDeveloperConfig
import com.example.ui.screens.AboutUsScreen
import com.example.ui.screens.compareSemanticVersions
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AboutUsScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun arabicAboutUsScreenDisplaysDeveloperContactsVersionAndActions() {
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

        listNode.performScrollToKey("app_overview")
        composeRule.onNodeWithText("لمحة عن التطبيق").assertIsDisplayed()

        listNode.performScrollToKey("developer_profile")
        composeRule.onNodeWithText(AboutDeveloperConfig.DEVELOPER_NAME_AR).assertIsDisplayed()

        listNode.performScrollToKey("contact_and_links")
        composeRule.onNodeWithText(AboutDeveloperConfig.WHATSAPP_DISPLAY).assertIsDisplayed()
        composeRule.onNodeWithText(AboutDeveloperConfig.EMAIL).assertIsDisplayed()
        composeRule.onNodeWithText(AboutDeveloperConfig.GITHUB_DISPLAY).assertIsDisplayed()
        composeRule.onNodeWithText(AboutDeveloperConfig.WEBSITE_DISPLAY).assertIsDisplayed()

        listNode.performScrollToKey("version_update_download")
        composeRule.onNodeWithTag("about_check_updates_button").assertIsDisplayed()
        composeRule.onNodeWithTag("about_download_app_button").assertIsDisplayed()
        composeRule.onNodeWithTag("about_share_app_button").assertIsDisplayed()

        composeRule.onNodeWithTag("about_back_button").performClick()
        assertTrue(backPressed)
    }

    @Test
    fun englishAboutUsScreenRendersCleanly() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalIsEnglish provides true) {
                    AboutUsScreen(onBack = {})
                }
            }
        }

        val listNode = composeRule.onNodeWithTag("about_us_scroll_list")
        composeRule.onNodeWithText("About Us & Developer").assertIsDisplayed()

        listNode.performScrollToKey("developer_profile")
        composeRule.onNodeWithText(AboutDeveloperConfig.DEVELOPER_NAME_EN).assertIsDisplayed()

        listNode.performScrollToKey("version_update_download")
        composeRule.onNodeWithText("Version, Updates & Download").assertIsDisplayed()
    }

    @Test
    fun semanticVersionComparisonWorksForUpdates() {
        assertTrue(compareSemanticVersions("1.1.0", "1.0") > 0)
        assertTrue(compareSemanticVersions("2.0", "1.9.9") > 0)
        assertEquals(0, compareSemanticVersions("1.0.0", "1.0"))
        assertTrue(compareSemanticVersions("0.9", "1.0") < 0)
    }
}
