package com.example.ui.components.landing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.ui.platform.LocalUriHandler
import com.example.BuildConfig
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.landing.LandingContentRepository
import com.example.ui.screens.AboutDeveloperConfig
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.IbmPlexArabicFontFamily

@Composable
fun LandingSecuritySpotlightSection() {
    val isEnglish = LocalIsEnglish.current
    val securityFeatures = LandingContentRepository.securityFeatures(isEnglish)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("landing_security_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "أمان وخصوصية بمستوى البنوك", "Bank-Grade Security & Privacy"),
            title = AppStrings.tr(
                isEnglish,
                "بياناتك المالية لك وحدك.. محمية ومشفّرة بالكامل",
                "Your financial data belongs only to you.. fully encrypted"
            ),
            subtitle = AppStrings.tr(
                isEnglish,
                "لا نبيع بياناتك ولا نرفع دفاترك دون إذنك. خصوصيتك جزء أصيل من بنية التطبيق.",
                "We never sell your data or upload your ledgers without consent. Privacy is built in."
            )
        )

        // Vault Visual Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LandingPalette.DeepObsidian,
            border = BorderStroke(1.2.dp, LandingPalette.GoldBright.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.landing_vault_security_1795718230469),
                        contentDescription = AppStrings.tr(isEnglish, "درع الأمان والتشفير", "Security and Encryption Shield"),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x1103140E), Color(0xEE03140E))
                                )
                            )
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LandingPalette.DeepObsidian.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, LandingPalette.EmeraldBright.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = LandingPalette.EmeraldBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "تشفير AES-256 + قفل بيومتري",
                                    "AES-256 Encryption + Biometric Lock"
                                ),
                                fontFamily = CairoFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = LandingPalette.TextPrimary
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    securityFeatures.forEach { sec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(LandingPalette.GoldSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = sec.icon,
                                    contentDescription = null,
                                    tint = LandingPalette.GoldBright,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sec.title,
                                    fontFamily = CairoFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LandingPalette.TextPrimary
                                )
                                Text(
                                    text = sec.subtitle,
                                    fontFamily = IbmPlexArabicFontFamily,
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp,
                                    color = LandingPalette.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LandingQuickStartStepsSection() {
    val isEnglish = LocalIsEnglish.current
    val steps = LandingContentRepository.quickStartSteps(isEnglish)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "انطلاقة سريعة", "Quick Start"),
            title = AppStrings.tr(
                isEnglish,
                "ابدأ خلال دقيقة واحدة في 3 خطوات",
                "Get started in under a minute in 3 steps"
            )
        )

        steps.forEach { step ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = LandingPalette.GlassCardBg,
                border = BorderStroke(1.dp, LandingPalette.GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(LandingPalette.EmeraldGlow, LandingPalette.GoldBright)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = step.stepNumber,
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = LandingPalette.DeepObsidian
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.title,
                            fontFamily = CairoFontFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = LandingPalette.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = step.description,
                            fontFamily = IbmPlexArabicFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = LandingPalette.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LandingFaqSection() {
    val isEnglish = LocalIsEnglish.current
    val faqItems = LandingContentRepository.faqItems(isEnglish)
    var expandedId by remember { mutableStateOf<String?>(faqItems.first().id) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("landing_faq_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(isEnglish, "إجابات واضحة", "Clear Answers"),
            title = AppStrings.tr(isEnglish, "الأسئلة الشائعة", "Frequently Asked Questions")
        )

        faqItems.forEach { item ->
            val isExpanded = expandedId == item.id
            Surface(
                onClick = { expandedId = if (isExpanded) null else item.id },
                shape = RoundedCornerShape(18.dp),
                color = if (isExpanded) LandingPalette.EmeraldSurface else LandingPalette.GlassCardBg,
                border = BorderStroke(
                    1.dp,
                    if (isExpanded) LandingPalette.EmeraldBright.copy(alpha = 0.5f) else LandingPalette.GlassBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("landing_faq_${item.id}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.question,
                            fontFamily = CairoFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = LandingPalette.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) {
                                AppStrings.tr(isEnglish, "إغلاق الإجابة", "Collapse answer")
                            } else {
                                AppStrings.tr(isEnglish, "عرض الإجابة", "Expand answer")
                            },
                            tint = LandingPalette.GoldBright
                        )
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.answer,
                                fontFamily = IbmPlexArabicFontFamily,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = LandingPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LandingReleasesSection() {
    val isEnglish = LocalIsEnglish.current
    val uriHandler = LocalUriHandler.current
    val releases = LandingContentRepository.releaseHistory(isEnglish)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("landing_releases_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LandingSectionHeader(
            eyebrow = AppStrings.tr(
                isEnglish,
                "🚀 الإصدارات والتحديثات الرسمية",
                "🚀 Official Releases & Updates"
            ),
            title = AppStrings.tr(
                isEnglish,
                "محاسب AI — الإصدار v${BuildConfig.VERSION_NAME}",
                "Mohaseb AI — Release v${BuildConfig.VERSION_NAME}"
            ),
            subtitle = AppStrings.tr(
                isEnglish,
                "تاريخ البناء: ${BuildConfig.BUILD_DATE} • بناء وتوقيع آلي لحزم APK و AAB عبر GitHub Actions",
                "Build Date: ${BuildConfig.BUILD_DATE} • Automated APK & AAB builds via GitHub Actions"
            )
        )

        releases.forEach { release ->
            val displayTag = if (release.isCurrent) "v${BuildConfig.VERSION_NAME}" else release.versionTag
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (release.isCurrent) LandingPalette.EmeraldSurface else LandingPalette.GlassCardBg,
                border = BorderStroke(
                    1.dp,
                    if (release.isCurrent) LandingPalette.EmeraldBright.copy(alpha = 0.55f) else LandingPalette.GlassBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (release.isCurrent) LandingPalette.EmeraldGlow else LandingPalette.GoldSoft
                            ) {
                                Text(
                                    text = displayTag,
                                    fontFamily = CairoFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (release.isCurrent) LandingPalette.DeepObsidian else LandingPalette.GoldBright,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                            if (release.isCurrent) {
                                Text(
                                    text = AppStrings.tr(isEnglish, "الإصدار الحالي المثبت", "Current Installed"),
                                    fontFamily = CairoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LandingPalette.GoldBright
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.NewReleases,
                            contentDescription = null,
                            tint = if (release.isCurrent) LandingPalette.EmeraldBright else LandingPalette.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Text(
                        text = release.title,
                        fontFamily = CairoFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = LandingPalette.TextPrimary
                    )

                    Text(
                        text = release.summary,
                        fontFamily = IbmPlexArabicFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = LandingPalette.TextSecondary
                    )
                }
            }
        }

        Surface(
            onClick = { uriHandler.openUri(AboutDeveloperConfig.RELEASES_URL) },
            shape = RoundedCornerShape(16.dp),
            color = LandingPalette.GlassCardSoft,
            border = BorderStroke(1.dp, LandingPalette.GoldBright.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("landing_releases_github_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = LandingPalette.GoldBright,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "فتح صفحة الإصدارات والتحديثات على GitHub",
                        "Open Releases & Downloads on GitHub"
                    ),
                    fontFamily = CairoFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = LandingPalette.GoldBright
                )
            }
        }
    }
}

@Composable
fun LandingFinalCtaFooterSection(
    isModalOverlay: Boolean,
    skipOnNextLaunch: Boolean,
    onSkipOnNextLaunchChanged: (Boolean) -> Unit,
    onStartApp: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .windowInsetsPadding(WindowInsets.navigationBars),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = LandingPalette.EmeraldSurface,
            border = BorderStroke(
                1.5.dp,
                Brush.linearGradient(
                    listOf(LandingPalette.GoldBright, LandingPalette.EmeraldBright)
                )
            ),
            shadowElevation = 16.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                LandingPalette.EmeraldGlow.copy(alpha = 0.16f),
                                LandingPalette.DeepObsidian.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = LandingPalette.GoldBright,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "جاهز للتحكم الكامل بأموالك وأرباحك؟",
                            "Ready to Take Full Control of Your Finances?"
                        ),
                        fontFamily = CairoFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = LandingPalette.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "ابدأ الآن مع محاسب AI — صناديقك، فواتيرك، مخزونك، وتقاريرك الاحترافية في جيبك.",
                            "Start now with Mohaseb AI — your cash boxes, invoices, stock, and pro reports in your pocket."
                        ),
                        fontFamily = IbmPlexArabicFontFamily,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                        color = LandingPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = onStartApp,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LandingPalette.EmeraldGlow,
                            contentColor = LandingPalette.DeepObsidian
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .shadow(14.dp, RoundedCornerShape(16.dp), spotColor = LandingPalette.EmeraldGlow)
                            .testTag("landing_final_cta_button")
                    ) {
                        Text(
                            text = if (isModalOverlay) {
                                AppStrings.tr(isEnglish, "العودة إلى لوحة التحكم", "Back to Dashboard")
                            } else {
                                AppStrings.tr(isEnglish, "ابدأ رحلتك المالية الآن", "Start Your Financial Journey")
                            },
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        if (!isModalOverlay) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LandingPalette.GlassCardSoft,
                border = BorderStroke(1.dp, LandingPalette.GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "عدم عرض صفحة الهبوط تلقائياً عند التشغيل لاحقاً",
                            "Don't show this welcome page automatically next time"
                        ),
                        fontFamily = IbmPlexArabicFontFamily,
                        fontSize = 12.sp,
                        color = LandingPalette.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = skipOnNextLaunch,
                        onCheckedChange = onSkipOnNextLaunchChanged,
                        modifier = Modifier.testTag("landing_skip_future_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LandingPalette.DeepObsidian,
                            checkedTrackColor = LandingPalette.EmeraldBright,
                            uncheckedThumbColor = LandingPalette.TextSecondary,
                            uncheckedTrackColor = LandingPalette.DeepObsidian
                        )
                    )
                }
            }
        }

        Text(
            text = AppStrings.tr(
                isEnglish,
                "محاسب AI • الإصدار v${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_DATE}) • تطوير م/ أحمد المغز",
                "Mohaseb AI • v${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_DATE}) • By Eng. Ahmed Al-Maghz"
            ),
            fontFamily = IbmPlexArabicFontFamily,
            fontSize = 11.sp,
            color = LandingPalette.TextMuted,
            textAlign = TextAlign.Center
        )
    }
}
