package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.localization.LocalIsEnglish
import com.example.ui.components.landing.LandingBentoFeaturesSection
import com.example.ui.components.landing.LandingComparisonSection
import com.example.ui.components.landing.LandingFaqSection
import com.example.ui.components.landing.LandingFinalCtaFooterSection
import com.example.ui.components.landing.LandingHeroSection
import com.example.ui.components.landing.LandingImpactMetricsSection
import com.example.ui.components.landing.LandingInteractiveDemoSection
import com.example.ui.components.landing.LandingPalette
import com.example.ui.components.landing.LandingQuickStartStepsSection
import com.example.ui.components.landing.LandingReleasesSection
import com.example.ui.components.landing.LandingSecuritySpotlightSection
import com.example.ui.components.landing.LandingTopNavigationBar
import com.example.ui.landing.LandingDestination
import kotlinx.coroutines.launch

@Composable
fun LandingScreen(
    isModalOverlay: Boolean = false,
    initialSkipOnNextLaunch: Boolean = false,
    onContinue: (destination: LandingDestination, skipFutureLaunches: Boolean) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var skipOnNextLaunch by remember { mutableStateOf(initialSkipOnNextLaunch) }

    BackHandler(enabled = isModalOverlay) {
        onContinue(LandingDestination.DASHBOARD, skipOnNextLaunch)
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            LandingPalette.DeepObsidian,
                            LandingPalette.DeepEmerald,
                            Color(0xFF091A2E),
                            LandingPalette.DeepObsidian
                        )
                    )
                )
                .testTag("landing_screen_root")
        ) {
            // Subtle Atmospheric Radial Glows
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            LandingPalette.EmeraldGlow.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.16f),
                        radius = size.width * 0.7f
                    ),
                    radius = size.width * 0.7f,
                    center = Offset(size.width * 0.85f, size.height * 0.16f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            LandingPalette.GoldAccent.copy(alpha = 0.11f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.45f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.15f, size.height * 0.45f)
                )
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Sticky Glassmorphic Header
                LandingTopNavigationBar(
                    isModalOverlay = isModalOverlay,
                    onJumpToDemo = {
                        coroutineScope.launch { listState.animateScrollToItem(2) }
                    },
                    onJumpToFeatures = {
                        coroutineScope.launch { listState.animateScrollToItem(3) }
                    },
                    onJumpToSecurity = {
                        coroutineScope.launch { listState.animateScrollToItem(5) }
                    },
                    onJumpToFaq = {
                        coroutineScope.launch { listState.animateScrollToItem(7) }
                    },
                    onJumpToReleases = {
                        coroutineScope.launch { listState.animateScrollToItem(8) }
                    },
                    onPrimaryCta = {
                        onContinue(LandingDestination.DASHBOARD, skipOnNextLaunch)
                    }
                )

                // Scrollable Marketing Showcase Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                            .testTag("landing_scroll_container")
                    ) {
                        // 0: Hero
                        item(key = "hero") {
                            LandingHeroSection(
                                onStartApp = {
                                    onContinue(LandingDestination.DASHBOARD, skipOnNextLaunch)
                                },
                                onTryVoiceClick = {
                                    onContinue(LandingDestination.VOICE_ENTRY, skipOnNextLaunch)
                                },
                                onScrollToDemo = {
                                    coroutineScope.launch { listState.animateScrollToItem(2) }
                                }
                            )
                        }

                        // 1: Impact Metrics
                        item(key = "metrics") {
                            LandingImpactMetricsSection()
                        }

                        // 2: Interactive Live Demo Sandbox
                        item(key = "demo") {
                            LandingInteractiveDemoSection(
                                onTryInAppClick = {
                                    onContinue(LandingDestination.AI_CHAT, skipOnNextLaunch)
                                }
                            )
                        }

                        // 3: Bento Grid Features
                        item(key = "bento") {
                            LandingBentoFeaturesSection()
                        }

                        // 4: Before vs After Comparison
                        item(key = "comparison") {
                            LandingComparisonSection()
                        }

                        // 5: Security & Privacy Vault
                        item(key = "security") {
                            LandingSecuritySpotlightSection()
                        }

                        // 6: 3-Step Quick Start
                        item(key = "steps") {
                            LandingQuickStartStepsSection()
                        }

                        // 7: FAQ Accordion
                        item(key = "faq") {
                            LandingFaqSection()
                        }

                        // 8: Releases & Version History
                        item(key = "releases") {
                            LandingReleasesSection()
                        }

                        // 9: Final CTA & Footer
                        item(key = "footer") {
                            LandingFinalCtaFooterSection(
                                isModalOverlay = isModalOverlay,
                                skipOnNextLaunch = skipOnNextLaunch,
                                onSkipOnNextLaunchChanged = { skip ->
                                    skipOnNextLaunch = skip
                                },
                                onStartApp = {
                                    onContinue(LandingDestination.DASHBOARD, skipOnNextLaunch)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
