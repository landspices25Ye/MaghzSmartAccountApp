package com.example.ui.components.landing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.landing.LandingBentoFeature
import com.example.ui.landing.LandingContentRepository
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.IbmPlexArabicFontFamily

@Composable
fun LandingBentoFeaturesSection() {
    val isEnglish = LocalIsEnglish.current
    val features = LandingContentRepository.bentoFeatures(isEnglish)
    val wideFeature = features.firstOrNull { it.isWide }
    val gridFeatures = features.filterNot { it.isWide }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("landing_bento_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "قدرات متكاملة في تطبيق واحد", "Complete Capabilities in One App"),
            title = AppStrings.tr(
                isEnglish,
                "كل ما تحتاجه لإدارة مالك وتجارتك باحترافية",
                "Everything you need to run your finances & trade professionally"
            ),
            subtitle = AppStrings.tr(
                isEnglish,
                "صُمم بأحدث تقنيات الذكاء الاصطناعي ومعايير المحاسبة الدقيقة ليمنحك سرعة فائقة ووضوحاً مالياً شاملاً.",
                "Built with modern AI and strict accounting standards for unmatched speed and financial clarity."
            )
        )

        // Wide Spotlight Bento Card (AI + Voice)
        wideFeature?.let { feature ->
            WideBentoSpotlightCard(feature = feature)
        }

        // Responsive 2-column Bento Grid for remaining cards
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useTwoColumns = maxWidth >= 520.dp
            if (useTwoColumns) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    gridFeatures.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { item ->
                                BentoFeatureCard(
                                    feature = item,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    gridFeatures.forEach { item ->
                        BentoFeatureCard(
                            feature = item,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WideBentoSpotlightCard(feature: LandingBentoFeature) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = LandingPalette.EmeraldSurface,
        border = BorderStroke(1.2.dp, LandingPalette.EmeraldBright.copy(alpha = 0.45f)),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Artwork Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.landing_voice_ai_1795718231798),
                    contentDescription = feature.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x2203140E),
                                    Color(0xEE0C3224)
                                )
                            )
                        )
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = LandingPalette.DeepObsidian.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, LandingPalette.GoldBright.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                ) {
                    Text(
                        text = feature.badge,
                        fontFamily = CairoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = LandingPalette.GoldBright,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LandingPalette.EmeraldGlow.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = feature.icon,
                            contentDescription = null,
                            tint = LandingPalette.EmeraldBright,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = feature.title,
                        fontFamily = CairoFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = LandingPalette.TextPrimary
                    )
                }

                Text(
                    text = feature.description,
                    fontFamily = IbmPlexArabicFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                    color = LandingPalette.TextSecondary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    feature.highlights.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = LandingPalette.DeepObsidian.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, LandingPalette.EmeraldBright.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "✓ $tag",
                                fontFamily = CairoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LandingPalette.EmeraldBright,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BentoFeatureCard(
    feature: LandingBentoFeature,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = LandingPalette.GlassCardBg,
        border = BorderStroke(1.dp, LandingPalette.GlassBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LandingPalette.EmeraldGlow.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = feature.icon,
                        contentDescription = null,
                        tint = LandingPalette.EmeraldBright,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LandingPalette.GoldSoft
                ) {
                    Text(
                        text = feature.badge,
                        fontFamily = CairoFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = LandingPalette.GoldBright,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = feature.title,
                fontFamily = CairoFontFamily,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = LandingPalette.TextPrimary
            )

            Text(
                text = feature.description,
                fontFamily = IbmPlexArabicFontFamily,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = LandingPalette.TextSecondary
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                feature.highlights.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LandingPalette.GlassCardSoft,
                        border = BorderStroke(1.dp, LandingPalette.GlassBorder)
                    ) {
                        Text(
                            text = tag,
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 11.sp,
                            color = LandingPalette.EmeraldBright,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LandingComparisonSection() {
    val isEnglish = LocalIsEnglish.current
    val painPoints = LandingContentRepository.traditionalPainPoints(isEnglish)
    val wins = LandingContentRepository.smartAccountantWins(isEnglish)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "لماذا محاسبي الذكي؟", "Why Smart Accountant?"),
            title = AppStrings.tr(
                isEnglish,
                "الفرق بين الدفاتر التقليدية والمحاسبة الذكية",
                "Traditional Ledgers vs. Smart Accounting"
            ),
            subtitle = AppStrings.tr(
                isEnglish,
                "تخلّص من الفوضى اليدوية والأخطاء المتكررة وانتقل لنظام مالي يعمل لأجلك.",
                "Leave manual clutter and recurring mistakes behind for a financial OS that works for you."
            )
        )

        // Traditional Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0x1AEF4444),
            border = BorderStroke(1.dp, Color(0x44F87171)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "قبل: الدفاتر الورقية والجداول المعقدة",
                        "Before: Paper Books & Cluttered Spreadsheets"
                    ),
                    fontFamily = CairoFontFamily,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFCA5A5)
                )
                painPoints.forEach { pain ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Cancel,
                            contentDescription = null,
                            tint = Color(0xFFF87171),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = pain,
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = LandingPalette.TextSecondary
                        )
                    }
                }
            }
        }

        // Smart Accountant Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0x1F10B981),
            border = BorderStroke(1.2.dp, LandingPalette.EmeraldBright.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "بعد: تجربة محاسبي الذكي",
                        "After: The Smart Accountant Experience"
                    ),
                    fontFamily = CairoFontFamily,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = LandingPalette.EmeraldBright
                )
                wins.forEach { win ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = LandingPalette.EmeraldBright,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = win,
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = LandingPalette.TextPrimary
                        )
                    }
                }
            }
        }
    }
}
