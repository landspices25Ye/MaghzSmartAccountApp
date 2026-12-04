package com.example.ui.components.landing

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.IbmPlexArabicFontFamily

internal object LandingPalette {
    val DeepObsidian = Color(0xFF080D18)
    val DeepEmerald = Color(0xFF0C192E)
    val EmeraldSurface = Color(0xFF102442)
    val GlassCardBg = Color(0xD40E1A30)
    val GlassCardSoft = Color(0x16FFFFFF)
    val GlassBorder = Color(0x2E94A3B8)
    val EmeraldGlow = Color(0xFF10B981)
    val EmeraldBright = Color(0xFF34D399)
    val GoldAccent = Color(0xFF38BDF8)
    val GoldBright = Color(0xFFFBBF24)
    val GoldSoft = Color(0x26F59E0B)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)
}

@Composable
fun LandingTopNavigationBar(
    isModalOverlay: Boolean,
    onJumpToDemo: () -> Unit,
    onJumpToFeatures: () -> Unit,
    onJumpToSecurity: () -> Unit,
    onJumpToFaq: () -> Unit,
    onJumpToReleases: () -> Unit = {},
    onPrimaryCta: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    Surface(
        color = LandingPalette.DeepObsidian.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, LandingPalette.GlassBorder.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.5.dp,
                                Brush.linearGradient(
                                    listOf(LandingPalette.GoldBright, LandingPalette.EmeraldBright)
                                ),
                                RoundedCornerShape(12.dp)
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.mohaseb_ai_icon_1796328725491),
                            contentDescription = AppStrings.tr(isEnglish, "شعار محاسب AI", "Mohaseb AI Logo"),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = AppStrings.tr(isEnglish, "محاسب AI", "Mohaseb AI"),
                                fontFamily = CairoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = LandingPalette.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = null,
                                tint = LandingPalette.EmeraldBright,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = "Mohaseb AI • v${BuildConfig.VERSION_NAME}",
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 10.sp,
                            color = LandingPalette.GoldBright
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onPrimaryCta,
                        shape = RoundedCornerShape(24.dp),
                        color = LandingPalette.EmeraldGlow,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("landing_topbar_cta_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isModalOverlay) {
                                    AppStrings.tr(isEnglish, "العودة للتطبيق", "Back to App")
                                } else {
                                    AppStrings.tr(isEnglish, "ابدأ مجاناً", "Start Free")
                                },
                                fontFamily = CairoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = LandingPalette.DeepObsidian
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (isModalOverlay) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = LandingPalette.DeepObsidian,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick section anchor pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionJumpChip(AppStrings.tr(isEnglish, "⚡ المحاكاة الحية", "⚡ Live Demo"), onJumpToDemo, "landing_nav_demo")
                SectionJumpChip(AppStrings.tr(isEnglish, "✨ المزايا الذكية", "✨ Features"), onJumpToFeatures, "landing_nav_features")
                SectionJumpChip(AppStrings.tr(isEnglish, "🛡️ الأمان والخصوصية", "🛡️ Security"), onJumpToSecurity, "landing_nav_security")
                SectionJumpChip(AppStrings.tr(isEnglish, "❓ الأسئلة الشائعة", "❓ FAQ"), onJumpToFaq, "landing_nav_faq")
                SectionJumpChip(
                    AppStrings.tr(isEnglish, "🚀 الإصدارات v${BuildConfig.VERSION_NAME}", "🚀 Releases v${BuildConfig.VERSION_NAME}"),
                    onJumpToReleases,
                    "landing_nav_releases"
                )
            }
        }
    }
}

@Composable
private fun SectionJumpChip(
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = LandingPalette.GlassCardSoft,
        border = BorderStroke(1.dp, LandingPalette.GlassBorder),
        modifier = Modifier.testTag(tag)
    ) {
        Text(
            text = label,
            fontFamily = IbmPlexArabicFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = LandingPalette.TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LandingHeroSection(
    onStartApp: () -> Unit,
    onTryVoiceClick: () -> Unit,
    onScrollToDemo: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val infiniteTransition = rememberInfiniteTransition(label = "hero_motion")
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_float"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_glow"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Announcement Eyebrow Pill
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LandingPalette.GoldSoft,
            border = BorderStroke(1.dp, LandingPalette.GoldBright.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = LandingPalette.GoldBright,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "الإصدار الحالي v${BuildConfig.VERSION_NAME} • مدعوم بـ Gemini AI",
                        "Release v${BuildConfig.VERSION_NAME} • Powered by Gemini AI"
                    ),
                    fontFamily = CairoFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = LandingPalette.GoldBright
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Main Hero Display Headline
        Text(
            text = buildAnnotatedString {
                if (isEnglish) {
                    withStyle(SpanStyle(color = LandingPalette.TextPrimary)) {
                        append("Manage Your Finances, Sales & Stock ")
                    }
                    withStyle(SpanStyle(color = LandingPalette.EmeraldBright)) {
                        append("By Voice")
                    }
                    withStyle(SpanStyle(color = LandingPalette.TextPrimary)) {
                        append("... ")
                    }
                    withStyle(SpanStyle(color = LandingPalette.GoldBright)) {
                        append("In Seconds!")
                    }
                } else {
                    withStyle(SpanStyle(color = LandingPalette.TextPrimary)) {
                        append("أدِر أموالك ومبيعاتك ومخزونك ")
                    }
                    withStyle(SpanStyle(color = LandingPalette.EmeraldBright)) {
                        append("بصوتك")
                    }
                    withStyle(SpanStyle(color = LandingPalette.TextPrimary)) {
                        append("... ")
                    }
                    withStyle(SpanStyle(color = LandingPalette.GoldBright)) {
                        append("في ثوانٍ!")
                    }
                }
            },
            fontFamily = CairoFontFamily,
            fontSize = 30.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Persuasive Value Proposition Subheadline
        Text(
            text = AppStrings.tr(
                isEnglish,
                "محاسبك الشخصي والتجاري الذي يفهم لغتك العربية، ينشئ القيود المزدوجة والفواتير تلقائياً، ويمنحك تقارير PDF و Excel احترافية بدون أي خبرة محاسبية.",
                "Your personal & business accountant that understands natural speech, creates balanced double-entry journals and invoices automatically, and exports pro PDF & Excel reports."
            ),
            fontFamily = IbmPlexArabicFontFamily,
            fontSize = 14.5.sp,
            lineHeight = 23.sp,
            color = LandingPalette.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Primary & Secondary CTAs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onStartApp,
                modifier = Modifier
                    .weight(1.15f)
                    .height(54.dp)
                    .shadow(16.dp, RoundedCornerShape(16.dp), spotColor = LandingPalette.EmeraldGlow)
                    .testTag("landing_hero_primary_cta"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LandingPalette.EmeraldGlow,
                    contentColor = LandingPalette.DeepObsidian
                ),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Text(
                    text = AppStrings.tr(isEnglish, "ابدأ الاستخدام مجاناً", "Start Free Now"),
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            OutlinedButton(
                onClick = onScrollToDemo,
                modifier = Modifier
                    .weight(0.95f)
                    .height(54.dp)
                    .testTag("landing_hero_demo_cta"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.2.dp, LandingPalette.GoldBright.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = LandingPalette.GlassCardSoft,
                    contentColor = LandingPalette.TextPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = LandingPalette.GoldBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = AppStrings.tr(isEnglish, "شاهد العرض الحي", "Live Demo"),
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Direct Voice Entry Quick Link
        Surface(
            onClick = onTryVoiceClick,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("landing_hero_voice_shortcut")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = null,
                    tint = LandingPalette.EmeraldBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "أو جرّب التسجيل الصوتي الفوري مباشرة الآن ›",
                        "Or try instant voice entry right now ›"
                    ),
                    fontFamily = IbmPlexArabicFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LandingPalette.EmeraldBright
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Product 3D Visual Showcase Card + Floating Live KPI Pills
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
        ) {
            // Outer Glow Frame
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(26.dp),
                        spotColor = LandingPalette.EmeraldGlow.copy(alpha = glowPulse)
                    ),
                shape = RoundedCornerShape(26.dp),
                color = LandingPalette.DeepObsidian,
                border = BorderStroke(
                    1.5.dp,
                    Brush.linearGradient(
                        listOf(
                            LandingPalette.EmeraldBright.copy(alpha = 0.65f),
                            LandingPalette.GoldBright.copy(alpha = 0.45f),
                            LandingPalette.EmeraldBright.copy(alpha = 0.2f)
                        )
                    )
                )
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.landing_hero_showcase_1795718230675),
                        contentDescription = AppStrings.tr(isEnglish, "عرض تطبيق محاسب AI", "Mohaseb AI App Preview"),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    // Subtle vignette overlay for text legibility
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x3303140E),
                                        Color.Transparent,
                                        Color(0xCC03140E)
                                    )
                                )
                            )
                    )
                }
            }

            // Floating Glass Badge Top-Start
            FloatingKpiBadge(
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                title = AppStrings.tr(isEnglish, "نمو الأرباح الصافية", "Net Profit Growth"),
                value = "+34.8%",
                accent = LandingPalette.EmeraldBright,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .offset(y = floatOffset.dp)
            )

            // Floating Glass Badge Bottom-End
            FloatingKpiBadge(
                icon = Icons.Default.Mic,
                title = AppStrings.tr(isEnglish, "تسجيل ذكي", "Smart Entry"),
                value = AppStrings.tr(isEnglish, "صوت ← قيد متوازن", "Voice → Balanced Entry"),
                accent = LandingPalette.GoldBright,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .offset(y = (-floatOffset).dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Micro-Trust Strip
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrustBadgeItem(AppStrings.tr(isEnglish, "يعمل بدون إنترنت", "Works Offline"))
            TrustBadgeItem(AppStrings.tr(isEnglish, "لا يتطلب خبرة محاسبية", "Zero Accounting Jargon"))
            TrustBadgeItem(AppStrings.tr(isEnglish, "نسخ احتياطي AES-256", "AES-256 Backups"))
        }
    }
}

@Composable
private fun FloatingKpiBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = LandingPalette.DeepObsidian.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    fontFamily = IbmPlexArabicFontFamily,
                    fontSize = 10.sp,
                    color = LandingPalette.TextSecondary
                )
                Text(
                    text = value,
                    fontFamily = CairoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun TrustBadgeItem(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = LandingPalette.EmeraldBright,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            fontFamily = IbmPlexArabicFontFamily,
            fontSize = 11.5.sp,
            color = LandingPalette.TextSecondary
        )
    }
}
