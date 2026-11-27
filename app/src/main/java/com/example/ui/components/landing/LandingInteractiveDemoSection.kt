package com.example.ui.components.landing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.landing.LandingContentRepository
import com.example.ui.landing.LandingDemoScenario
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.IbmPlexArabicFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LandingImpactMetricsSection() {
    val isEnglish = LocalIsEnglish.current
    val metrics = LandingContentRepository.impactMetrics(isEnglish)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = LandingPalette.GlassCardBg,
            border = BorderStroke(1.dp, LandingPalette.GlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                maxItemsInEachRow = 2
            ) {
                metrics.forEach { metric ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = metric.value,
                            fontFamily = CairoFontFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = LandingPalette.GoldBright
                        )
                        Text(
                            text = metric.label,
                            fontFamily = CairoFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = LandingPalette.TextPrimary
                        )
                        Text(
                            text = metric.accentLabel,
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 11.sp,
                            color = LandingPalette.EmeraldBright
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LandingInteractiveDemoSection(
    onTryInAppClick: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val scenarios = LandingContentRepository.demoScenarios(isEnglish)
    var selectedScenarioId by remember { mutableStateOf(scenarios.first().id) }
    val selectedScenario = scenarios.firstOrNull { it.id == selectedScenarioId } ?: scenarios.first()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("landing_interactive_demo_section")
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "جرّب السحر بنفسك الآن", "Try the Live Demo"),
            title = AppStrings.tr(
                isEnglish,
                "شاهد كيف يتحول كلامك إلى قيد محاسبي متوازن",
                "See how plain speech becomes a balanced journal entry"
            ),
            subtitle = AppStrings.tr(
                isEnglish,
                "اختر أي جملة يومية بالأسفل وشاهد التحليل التلقائي للمساعد الذكي في لحظتها:",
                "Pick any daily command below to see the AI assistant analyze and post it instantly:"
            )
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Scenario selector chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            scenarios.forEach { scenario ->
                val isSelected = selectedScenario.id == scenario.id
                Surface(
                    onClick = { selectedScenarioId = scenario.id },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) LandingPalette.EmeraldGlow else LandingPalette.GlassCardSoft,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) LandingPalette.EmeraldBright else LandingPalette.GlassBorder
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("landing_demo_chip_${scenario.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = if (isSelected) LandingPalette.DeepObsidian else LandingPalette.GoldBright,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = scenario.chipLabel,
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = if (isSelected) LandingPalette.DeepObsidian else LandingPalette.TextPrimary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live Simulator Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LandingPalette.EmeraldSurface,
            border = BorderStroke(
                1.2.dp,
                Brush.linearGradient(
                    listOf(
                        LandingPalette.EmeraldBright.copy(alpha = 0.55f),
                        LandingPalette.GoldBright.copy(alpha = 0.4f)
                    )
                )
            ),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = selectedScenario,
                transitionSpec = {
                    fadeIn(tween(240)) togetherWith fadeOut(tween(180))
                },
                label = "demo_scenario_switch"
            ) { scenario ->
                LiveScenarioCardContent(
                    scenario = scenario,
                    isEnglish = isEnglish,
                    onTryInAppClick = onTryInAppClick
                )
            }
        }
    }
}

@Composable
private fun LiveScenarioCardContent(
    scenario: LandingDemoScenario,
    isEnglish: Boolean,
    onTryInAppClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // User spoken input bubble
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = LandingPalette.DeepObsidian.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, LandingPalette.GlassBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(LandingPalette.GoldSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = LandingPalette.GoldBright,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = AppStrings.tr(isEnglish, "أمرك الصوتي أو النصي:", "Your voice or text command:"),
                        fontFamily = IbmPlexArabicFontFamily,
                        fontSize = 11.sp,
                        color = LandingPalette.TextMuted
                    )
                    Text(
                        text = AppStrings.tr(isEnglish, "«${scenario.voiceCommand}»", "\"${scenario.voiceCommand}\""),
                        fontFamily = CairoFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = LandingPalette.TextPrimary
                    )
                }
            }
        }

        // AI Parsed Result Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = LandingPalette.EmeraldBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = scenario.operationType,
                    fontFamily = CairoFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = LandingPalette.EmeraldBright
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (scenario.isPositive) Color(0x2610B981) else Color(0x26F59E0B)
            ) {
                Text(
                    text = scenario.amountDisplay,
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = if (scenario.isPositive) LandingPalette.EmeraldBright else LandingPalette.GoldBright,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = scenario.partyOrCategory,
                fontFamily = IbmPlexArabicFontFamily,
                fontSize = 12.5.sp,
                color = LandingPalette.TextPrimary
            )
            Text(
                text = scenario.cashBoxOrWarehouse,
                fontFamily = IbmPlexArabicFontFamily,
                fontSize = 12.sp,
                color = LandingPalette.TextSecondary
            )
        }

        HorizontalDivider(color = LandingPalette.GlassBorder)

        // Double-Entry Preview Box
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = LandingPalette.DeepObsidian.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, LandingPalette.EmeraldBright.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Balance,
                        contentDescription = null,
                        tint = LandingPalette.GoldBright,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = AppStrings.tr(isEnglish, "القيد المزدوج المتوازن (تلقائياً)", "Balanced Double-Entry (Automatic)"),
                        fontFamily = CairoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = LandingPalette.GoldBright
                    )
                }
                Text(
                    text = "• ${scenario.debitLine}",
                    fontFamily = IbmPlexArabicFontFamily,
                    fontSize = 12.sp,
                    color = LandingPalette.EmeraldBright
                )
                Text(
                    text = "• ${scenario.creditLine}",
                    fontFamily = IbmPlexArabicFontFamily,
                    fontSize = 12.sp,
                    color = LandingPalette.TextSecondary
                )
            }
        }

        // Instant Impact Banner
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = LandingPalette.EmeraldBright,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = scenario.instantImpact,
                fontFamily = IbmPlexArabicFontFamily,
                fontSize = 12.sp,
                color = LandingPalette.TextSecondary
            )
        }

        Button(
            onClick = onTryInAppClick,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = LandingPalette.GoldBright,
                contentColor = LandingPalette.DeepObsidian
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("landing_demo_open_ai_button")
        ) {
            Text(
                text = AppStrings.tr(
                    isEnglish,
                    "جرّب هذا المساعد الذكي داخل التطبيق الآن",
                    "Try This AI Assistant In-App Now"
                ),
                fontFamily = CairoFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.5.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
fun LandingSectionHeader(
    eyebrow: String,
    title: String,
    subtitle: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = eyebrow,
            fontFamily = CairoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = LandingPalette.GoldBright
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            fontFamily = CairoFontFamily,
            fontSize = 22.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            color = LandingPalette.TextPrimary
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontFamily = IbmPlexArabicFontFamily,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                color = LandingPalette.TextSecondary
            )
        }
    }
}
