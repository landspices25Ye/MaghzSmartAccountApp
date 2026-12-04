package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import com.example.ui.landing.LandingDestination
import com.example.ui.screens.LandingScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LandingScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `landing screen renders hero and primary cta triggers callback`() {
        var capturedDestination: LandingDestination? = null
        var capturedSkip: Boolean? = null

        composeRule.setContent {
            MyApplicationTheme {
                LandingScreen(
                    isModalOverlay = false,
                    onContinue = { destination, skipFuture ->
                        capturedDestination = destination
                        capturedSkip = skipFuture
                    }
                )
            }
        }

        composeRule.onNodeWithTag("landing_screen_root").assertIsDisplayed()
        composeRule.onNodeWithTag("landing_hero_primary_cta").assertIsDisplayed().performClick()

        assertEquals(LandingDestination.DASHBOARD, capturedDestination)
        assertEquals(false, capturedSkip)
    }

    @Test
    fun `interactive demo chips switch scenario and topbar cta works`() {
        composeRule.setContent {
            MyApplicationTheme {
                LandingScreen(
                    isModalOverlay = false,
                    onContinue = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("landing_scroll_container")
            .performScrollToIndex(2)

        composeRule.onNodeWithTag("landing_demo_chip_expense_rent")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText("سند صرف مصروفات")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("landing_topbar_cta_button").assertIsDisplayed()
    }

    @Test
    fun `voice shortcut navigates to voice destination`() {
        var capturedDestination: LandingDestination? = null

        composeRule.setContent {
            MyApplicationTheme {
                LandingScreen(
                    isModalOverlay = false,
                    onContinue = { destination, _ ->
                        capturedDestination = destination
                    }
                )
            }
        }

        composeRule.onNodeWithTag("landing_hero_voice_shortcut")
            .performScrollTo()
            .performClick()

        assertTrue(capturedDestination == LandingDestination.VOICE_ENTRY)
    }

    @Test
    fun `landing screen displays mohaseb ai brand and releases section`() {
        composeRule.setContent {
            MyApplicationTheme {
                LandingScreen(
                    isModalOverlay = false,
                    onContinue = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("محاسب AI").assertIsDisplayed()
        composeRule.onNodeWithTag("landing_nav_releases").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("landing_scroll_container")
            .performScrollToIndex(8)

        composeRule.onNodeWithTag("landing_releases_section").assertIsDisplayed()
        composeRule.onNodeWithTag("landing_releases_github_button")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
