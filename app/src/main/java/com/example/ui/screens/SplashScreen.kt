package com.example.ui.screens

import com.example.BuildConfig
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.BrandAiCyan
import com.example.ui.theme.BrandDeepEmerald
import com.example.ui.theme.BrandMidnightNavy
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onSplashFinished: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val scale = remember { Animatable(0.72f) }
    val alpha = remember { Animatable(0f) }
    var progress by remember { mutableFloatStateOf(0.12f) }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_breath")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emblem_breath"
    )

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient_glow"
    )

    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
        )
        alpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 550, easing = LinearEasing)
        )

        delay(280)
        progress = 0.48f
        delay(380)
        progress = 0.86f
        delay(380)
        progress = 1.0f
        delay(320)
        onSplashFinished()
    }

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "progress_anim"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF050B16),
                        BrandMidnightNavy,
                        Color(0xFF0A2233),
                        Color(0xFF061B1D)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                onSplashFinished()
            }
            .testTag("splash_screen_container")
    ) {
        // Ambient radial aurora glow behind emblem
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(300.dp)
                .scale(pulseScale)
                .alpha(glowAlpha)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandAiCyan.copy(alpha = 0.28f),
                            MoneyIncomeGreen.copy(alpha = 0.25f),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 28.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(alpha.value),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = BrandAiCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = AppStrings.tr(isEnglish, "مدعوم بالذكاء الاصطناعي", "AI-Powered Finance"),
                            fontSize = 11.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                TextButton(
                    onClick = onSplashFinished,
                    modifier = Modifier.testTag("splash_skip_button")
                ) {
                    Text(
                        text = AppStrings.tr(isEnglish, "تخطي ›", "Skip ›"),
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Centerpiece emblem & branding
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .scale(scale.value * pulseScale)
                    .alpha(alpha.value)
            ) {
                Box(
                    modifier = Modifier
                        .size(142.dp)
                        .shadow(28.dp, RoundedCornerShape(36.dp), spotColor = BrandAiCyan)
                        .clip(RoundedCornerShape(36.dp))
                        .border(
                            width = 2.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(BrandAiCyan, MoneyIncomeGreen, MoneyGold)
                            ),
                            shape = RoundedCornerShape(36.dp)
                        )
                        .background(BrandMidnightNavy),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.mohaseb_ai_icon_1796328725491),
                        contentDescription = AppStrings.tr(isEnglish, "شعار محاسب AI", "Mohaseb AI Logo"),
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(34.dp)),
                        contentScale = ContentScale.Crop
                    )
                }

                Spacer(modifier = Modifier.height(26.dp))

                Text(
                    text = AppStrings.tr(isEnglish, "محاسب AI", "Mohaseb AI"),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.5.sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isEnglish) "SMART FINANCIAL & LEDGER OS" else "MOHASEB AI • SMART FINANCIAL OS",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandAiCyan,
                    letterSpacing = 1.4.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "منظومة المحاسبة الذكية لإدارة الصناديق والمخزون\nوالفواتير والتقارير الفورية بالصوت والذكاء الاصطناعي",
                        "Intelligent cash boxes, inventory, invoices\n& instant analytics powered by Voice & AI"
                    ),
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.84f),
                    textAlign = TextAlign.Center,
                    lineHeight = 21.sp
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SplashPill(icon = Icons.Default.Mic, text = AppStrings.tr(isEnglish, "إدخال صوتي", "Voice AI"))
                    SplashPill(icon = Icons.AutoMirrored.Filled.TrendingUp, text = AppStrings.tr(isEnglish, "تدفق ذكي", "Cash Flow"))
                    SplashPill(icon = Icons.Default.Security, text = AppStrings.tr(isEnglish, "محلي وآمن", "Private Vault"))
                }
            }

            // Bottom progress & version
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(alpha.value),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MoneyIncomeGreen,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (animatedProgress < 0.6f) {
                        AppStrings.tr(isEnglish, "جاري تهيئة محاسب AI وقاعدة البيانات...", "Initializing Mohaseb AI & ledger...")
                    } else {
                        AppStrings.tr(isEnglish, "جاهز للاستخدام الفوري ✓", "Ready to launch ✓")
                    },
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "محاسب AI • الإصدار ${BuildConfig.VERSION_NAME} • دقة محاسبية بمعايير عالمية",
                        "Mohaseb AI • Version ${BuildConfig.VERSION_NAME} • Modern Financial Suite"
                    ),
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.48f)
                )
            }
        }
    }
}

@Composable
private fun SplashPill(
    icon: ImageVector,
    text: String
) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BrandAiCyan,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.92f)
            )
        }
    }
}
