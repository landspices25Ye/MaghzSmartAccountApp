package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AboutDeveloperConfig {
    const val DEVELOPER_NAME_AR = "م/ أحمد المغز"
    const val DEVELOPER_NAME_EN = "Eng. Ahmed Al-Maghz"
    const val DEVELOPER_HANDLE = "MaghzERP"
    const val WHATSAPP_RAW = "967777781844"
    const val WHATSAPP_DISPLAY = "+967 777 781 844"
    const val WHATSAPP_URL = "https://wa.me/967777781844"
    const val EMAIL = "MaghzERP@gmail.com"
    const val GITHUB_DISPLAY = "github.com/MaghzERP"
    const val GITHUB_URL = "https://github.com/MaghzERP"
    const val WEBSITE_DISPLAY = "maghzerp.github.io"
    const val WEBSITE_URL = "https://maghzerp.github.io"
    const val RELEASES_URL = "https://github.com/MaghzERP/SmartAccountant/releases"
    const val LATEST_RELEASE_DOWNLOAD_URL = "https://github.com/MaghzERP/SmartAccountant/releases/latest"
    const val GITHUB_LATEST_API_URL = "https://api.github.com/repos/MaghzERP/SmartAccountant/releases/latest"
}

private sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(
        val latestVersion: String,
        val releaseNotes: String?,
        val downloadUrl: String
    ) : UpdateCheckState

    data class ChannelNotice(val message: String, val releasesUrl: String) : UpdateCheckState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutUsScreen(
    onBack: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var updateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }

    val versionName = BuildConfig.VERSION_NAME
    val versionCode = BuildConfig.VERSION_CODE

    BackHandler(onBack = onBack)

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("about_us_screen_root"),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                TopAppBar(
                    windowInsets = WindowInsets.statusBars,
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("about_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (isEnglish) "Back" else "رجوع"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = if (isEnglish) "About Us & Developer" else "من نحن والمطور",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isEnglish) "Smart Accountant • v$versionName" else "محاسبي الذكي • الإصدار $versionName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { shareAppInvite(context, isEnglish, versionName) },
                            modifier = Modifier.testTag("about_topbar_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = if (isEnglish) "Share App" else "مشاركة التطبيق",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .testTag("about_us_scroll_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Hero App Identity Banner
                    item(key = "hero_identity") {
                        AboutHeroAppCard(
                            isEnglish = isEnglish,
                            versionName = versionName,
                            versionCode = versionCode
                        )
                    }

                    // 2. About the App Overview + Core Capabilities
                    item(key = "app_overview") {
                        AboutAppOverviewCard(isEnglish = isEnglish)
                    }

                    // 3. Developer Profile Card
                    item(key = "developer_profile") {
                        DeveloperProfileCard(isEnglish = isEnglish)
                    }

                    // 4. Direct Contact & Developer Links (WhatsApp, Email, GitHub, Page)
                    item(key = "contact_and_links") {
                        DeveloperLinksCard(
                            isEnglish = isEnglish,
                            onOpenWhatsApp = {
                                openExternalUrl(
                                    context = context,
                                    url = AboutDeveloperConfig.WHATSAPP_URL,
                                    isEnglish = isEnglish
                                )
                            },
                            onCopyWhatsApp = {
                                copyToClipboard(
                                    context = context,
                                    label = "WhatsApp",
                                    text = AboutDeveloperConfig.WHATSAPP_RAW,
                                    toastMsg = if (isEnglish) "WhatsApp number copied" else "تم نسخ رقم الواتساب"
                                )
                            },
                            onSendEmail = {
                                openEmailIntent(context = context, isEnglish = isEnglish)
                            },
                            onCopyEmail = {
                                copyToClipboard(
                                    context = context,
                                    label = "Email",
                                    text = AboutDeveloperConfig.EMAIL,
                                    toastMsg = if (isEnglish) "Email address copied" else "تم نسخ البريد الإلكتروني"
                                )
                            },
                            onOpenGitHub = {
                                openExternalUrl(
                                    context = context,
                                    url = AboutDeveloperConfig.GITHUB_URL,
                                    isEnglish = isEnglish
                                )
                            },
                            onCopyGitHub = {
                                copyToClipboard(
                                    context = context,
                                    label = "GitHub",
                                    text = AboutDeveloperConfig.GITHUB_URL,
                                    toastMsg = if (isEnglish) "GitHub link copied" else "تم نسخ رابط GitHub"
                                )
                            },
                            onOpenWebsite = {
                                openExternalUrl(
                                    context = context,
                                    url = AboutDeveloperConfig.WEBSITE_URL,
                                    isEnglish = isEnglish
                                )
                            },
                            onCopyWebsite = {
                                copyToClipboard(
                                    context = context,
                                    label = "Website",
                                    text = AboutDeveloperConfig.WEBSITE_URL,
                                    toastMsg = if (isEnglish) "Page link copied" else "تم نسخ رابط الصفحة"
                                )
                            }
                        )
                    }

                    // 5. Version, Update Check & Download Section
                    item(key = "version_update_download") {
                        VersionUpdateDownloadCard(
                            isEnglish = isEnglish,
                            versionName = versionName,
                            versionCode = versionCode,
                            updateState = updateState,
                            onCheckForUpdates = {
                                if (updateState !is UpdateCheckState.Checking) {
                                    updateState = UpdateCheckState.Checking
                                    coroutineScope.launch {
                                        updateState = checkLatestRelease(
                                            currentVersion = versionName,
                                            isEnglish = isEnglish
                                        )
                                    }
                                }
                            },
                            onOpenDownloadPage = { targetUrl ->
                                openExternalUrl(
                                    context = context,
                                    url = targetUrl,
                                    isEnglish = isEnglish
                                )
                            },
                            onShareApp = {
                                shareAppInvite(context, isEnglish, versionName)
                            }
                        )
                    }

                    // 6. Release Highlights & Technical/Security Transparency
                    item(key = "release_notes_and_privacy") {
                        ReleaseAndPrivacyCard(isEnglish = isEnglish, versionName = versionName)
                    }

                    // 7. Legal & Copyright Footer
                    item(key = "footer") {
                        AboutFooterSection(isEnglish = isEnglish, versionName = versionName)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutHeroAppCard(
    isEnglish: Boolean,
    versionName: String,
    versionCode: Int
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_hero_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.95f),
                                secondary.copy(alpha = 0.88f)
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.accounting_app_icon_1790544297373),
                            contentDescription = if (isEnglish) "Smart Accountant App Logo" else "شعار تطبيق محاسبي الذكي",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(20.dp))
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isEnglish) "Smart Accountant" else "محاسبي الذكي",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Text(
                            text = if (isEnglish) {
                                "AI-Powered Financial, Inventory & Double-Entry Accounting Suite"
                            } else {
                                "منظومة المحاسبة الذكية وإدارة المبيعات والمخازن بالذكاء الاصطناعي"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AboutStatusBadge(
                    icon = Icons.Default.Verified,
                    text = if (isEnglish) "v$versionName (Build $versionCode)" else "الإصدار $versionName (بناء $versionCode)",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                AboutStatusBadge(
                    icon = Icons.Default.CheckCircle,
                    text = if (isEnglish) "Official Release" else "إصدار مستقر",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun AboutStatusBadge(
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

@Composable
private fun AboutAppOverviewCard(isEnglish: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_overview_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitleRow(
                icon = Icons.Default.Info,
                title = if (isEnglish) "About the Application" else "لمحة عن التطبيق",
                tint = MaterialTheme.colorScheme.primary
            )

            Text(
                text = if (isEnglish) {
                    "Smart Accountant is a comprehensive financial management and ERP-grade accounting application tailored for businesses, traders, and independent professionals. It unifies strict double-entry bookkeeping, multi-currency cash boxes, customer & supplier ledgers, sales & purchase invoicing, and multi-warehouse stock control with a bilingual Arabic/English AI Accountant and real-time voice dictation."
                } else {
                    "تطبيق محاسبي الذكي هو نظام مالي ومحاسبي متكامل يجمع بين دقة المحاسبة الاحترافية (القيد المزدوج) وسهولة الاستخدام اليومي للشركات والمتاجر والمحاسبين. يتيح إدارة الصناديق والعملات، حسابات العملاء والموردين، فواتير المبيعات والمشتريات، وحركة المخازن والمستودعات، مع مساعد ذكاء اصطناعي يفهم العربية والإنجليزية وإدخال صوتي فوري وتقارير تحليلية متقدمة."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 22.sp
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            val primaryTint = MaterialTheme.colorScheme.primary
            val tertiaryTint = MaterialTheme.colorScheme.tertiary
            val highlights = remember(isEnglish, primaryTint, tertiaryTint) {
                if (isEnglish) {
                    listOf(
                        Triple(Icons.Default.AutoAwesome, "AI Accountant & NLP", primaryTint),
                        Triple(Icons.Default.Mic, "Live Voice Dictation", MoneyGold),
                        Triple(Icons.Default.AccountBalance, "Double-Entry & Audits", MoneyDebtBlue),
                        Triple(Icons.Default.Inventory2, "Warehouses & Invoices", MoneyIncomeGreen),
                        Triple(Icons.Default.Backup, "Encrypted Drive Backup", InfoCyan),
                        Triple(Icons.Default.Security, "Biometric & Offline-First", tertiaryTint)
                    )
                } else {
                    listOf(
                        Triple(Icons.Default.AutoAwesome, "مساعد محاسبي بالذكاء الاصطناعي", primaryTint),
                        Triple(Icons.Default.Mic, "إدخال صوتي لحظي باللهجة المحاسبية", MoneyGold),
                        Triple(Icons.Default.AccountBalance, "قيد مزدوج وتدقيق مالي تلقائي", MoneyDebtBlue),
                        Triple(Icons.Default.Inventory2, "فواتير ومستودعات وجرد الأصناف", MoneyIncomeGreen),
                        Triple(Icons.Default.Backup, "نسخ احتياطي مشفّر محلي وسحابي", InfoCyan),
                        Triple(Icons.Default.Security, "عمل بدون إنترنت وقفل بالبصمة", tertiaryTint)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                highlights.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (icon, label, tint) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = tint.copy(alpha = 0.14f),
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeveloperProfileCard(isEnglish: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_developer_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitleRow(
                icon = Icons.Default.Person,
                title = if (isEnglish) "Designed & Developed By" else "تصميم وتطوير",
                tint = MaterialTheme.colorScheme.primary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.size(62.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "AM",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isEnglish) {
                            AboutDeveloperConfig.DEVELOPER_NAME_EN
                        } else {
                            AboutDeveloperConfig.DEVELOPER_NAME_AR
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isEnglish) {
                            "Software & Smart ERP Systems Engineer (${AboutDeveloperConfig.DEVELOPER_HANDLE})"
                        } else {
                            "مهندس برمجيات وأنظمة المحاسبة وتخطيط الموارد (${AboutDeveloperConfig.DEVELOPER_HANDLE})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = if (isEnglish) {
                    "Specialized in building intelligent financial and ERP mobile systems combining strict accounting standards, clean offline-first architecture, and practical Arabic AI workflows."
                } else {
                    "متخصص في تطوير الأنظمة المحاسبية والمالية وحلول إدارة الأعمال (ERP) عبر تطبيقات حديثة تجمع بين المعايير المحاسبية الدقيقة، الأداء السريع دون اتصال، وتقنيات الذكاء الاصطناعي لخدمة المستخدم العربي."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun DeveloperLinksCard(
    isEnglish: Boolean,
    onOpenWhatsApp: () -> Unit,
    onCopyWhatsApp: () -> Unit,
    onSendEmail: () -> Unit,
    onCopyEmail: () -> Unit,
    onOpenGitHub: () -> Unit,
    onCopyGitHub: () -> Unit,
    onOpenWebsite: () -> Unit,
    onCopyWebsite: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_links_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitleRow(
                icon = Icons.Default.Public,
                title = if (isEnglish) "Developer Contact & Official Links" else "التواصل والروابط الرسمية",
                tint = MaterialTheme.colorScheme.secondary
            )

            AboutLinkActionRow(
                icon = Icons.Default.Phone,
                iconTint = MoneyIncomeGreen,
                title = if (isEnglish) "Developer WhatsApp" else "واتساب المطور",
                subtitle = AboutDeveloperConfig.WHATSAPP_DISPLAY,
                rowTestTag = "about_whatsapp_row",
                copyTestTag = "about_whatsapp_copy",
                onOpen = onOpenWhatsApp,
                onCopy = onCopyWhatsApp,
                isEnglish = isEnglish
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            AboutLinkActionRow(
                icon = Icons.Default.Email,
                iconTint = MoneyDebtBlue,
                title = if (isEnglish) "Email" else "البريد الإلكتروني",
                subtitle = AboutDeveloperConfig.EMAIL,
                rowTestTag = "about_email_row",
                copyTestTag = "about_email_copy",
                onOpen = onSendEmail,
                onCopy = onCopyEmail,
                isEnglish = isEnglish
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            AboutLinkActionRow(
                icon = Icons.Default.Code,
                iconTint = MaterialTheme.colorScheme.primary,
                title = if (isEnglish) "GitHub Repository Profile" else "حساب GitHub",
                subtitle = AboutDeveloperConfig.GITHUB_DISPLAY,
                rowTestTag = "about_github_row",
                copyTestTag = "about_github_copy",
                onOpen = onOpenGitHub,
                onCopy = onCopyGitHub,
                isEnglish = isEnglish
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            AboutLinkActionRow(
                icon = Icons.Default.Language,
                iconTint = InfoCyan,
                title = if (isEnglish) "Official Page" else "الصفحة الرسمية",
                subtitle = AboutDeveloperConfig.WEBSITE_DISPLAY,
                rowTestTag = "about_website_row",
                copyTestTag = "about_website_copy",
                onOpen = onOpenWebsite,
                onCopy = onCopyWebsite,
                isEnglish = isEnglish
            )
        }
    }
}

@Composable
private fun AboutLinkActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    rowTestTag: String,
    copyTestTag: String,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    isEnglish: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .testTag(rowTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconTint.copy(alpha = 0.13f),
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag(copyTestTag)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = if (isEnglish) "Copy $title" else "نسخ $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = if (isEnglish) "Open $title" else "فتح $title",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun VersionUpdateDownloadCard(
    isEnglish: Boolean,
    versionName: String,
    versionCode: Int,
    updateState: UpdateCheckState,
    onCheckForUpdates: () -> Unit,
    onOpenDownloadPage: (String) -> Unit,
    onShareApp: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_version_update_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionTitleRow(
                icon = Icons.Default.SystemUpdate,
                title = if (isEnglish) "Version, Updates & Download" else "الإصدار والتحديث والتنزيل",
                tint = MaterialTheme.colorScheme.primary
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isEnglish) "Installed Version" else "الإصدار المثبت حالياً",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isEnglish) "v$versionName (Build $versionCode)" else "الإصدار $versionName (رقم البناء $versionCode)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Android ${Build.VERSION.RELEASE} • ${BuildConfig.APPLICATION_ID}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "v$versionName",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = updateState !is UpdateCheckState.Idle) {
                when (updateState) {
                    is UpdateCheckState.Checking -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.4.dp
                                )
                                Text(
                                    text = if (isEnglish) "Checking GitHub releases for updates..." else "جاري التحقق من توفر تحديثات جديدة...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    is UpdateCheckState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isEnglish) {
                                        "You are running the latest release (v${updateState.currentVersion})."
                                    } else {
                                        "أنت تستخدم أحدث إصدار متاح بالفعل (${updateState.currentVersion})."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    is UpdateCheckState.UpdateAvailable -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NewReleases,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                    Text(
                                        text = if (isEnglish) {
                                            "New Version Available: ${updateState.latestVersion}"
                                        } else {
                                            "يتوفر إصدار جديد: ${updateState.latestVersion}"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                if (!updateState.releaseNotes.isNullOrBlank()) {
                                    Text(
                                        text = updateState.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { onOpenDownloadPage(updateState.downloadUrl) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isEnglish) "Download Update Now" else "تنزيل التحديث الآن")
                                }
                            }
                        }
                    }

                    is UpdateCheckState.ChannelNotice -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = updateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { onOpenDownloadPage(updateState.releasesUrl) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isEnglish) "Open Releases Page" else "فتح صفحة الإصدارات والتحديثات")
                                }
                            }
                        }
                    }

                    UpdateCheckState.Idle -> Unit
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCheckForUpdates,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("about_check_updates_button"),
                    shape = RoundedCornerShape(14.dp),
                    enabled = updateState !is UpdateCheckState.Checking
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnglish) "Check Updates" else "تحديث التطبيق",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = { onOpenDownloadPage(AboutDeveloperConfig.LATEST_RELEASE_DOWNLOAD_URL) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("about_download_app_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnglish) "Download App" else "تنزيل النسخة",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onShareApp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("about_share_app_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isEnglish) "Share App & Download Link" else "مشاركة التطبيق ورابط التنزيل")
            }
        }
    }
}

@Composable
private fun ReleaseAndPrivacyCard(
    isEnglish: Boolean,
    versionName: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_release_notes_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitleRow(
                icon = Icons.Default.NewReleases,
                title = if (isEnglish) "Release Notes & Data Security" else "مزايا الإصدار وأمان البيانات",
                tint = MoneyGold
            )

            val notes = if (isEnglish) {
                listOf(
                    "v$versionName: Smart Arabic/English accounting taxonomy, strict voucher vs. invoice separation, and opening balance support.",
                    "Real-time Speech-to-Text engine mapping dictated Arabic accounting commands immediately.",
                    "100% local Room database storage with AES-encrypted backups and optional Google Drive sync."
                )
            } else {
                listOf(
                    "الإصدار $versionName: تصنيف محاسبي ذكي ثنائي اللغة، فصل دقيق بين السندات والفواتير، واعتماد الأرصدة الافتتاحية.",
                    "محرك إدخال صوتي فوري يحول الحديث المحاسبي العربي إلى قيود وسندات وفواتير لحظياً.",
                    "بياناتك محفوظة محلياً بأمان مع تشفير كامل للنسخ الاحتياطي وإمكانية المزامنة مع Google Drive."
                )
            }

            notes.forEach { note ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutFooterSection(
    isEnglish: Boolean,
    versionName: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = if (isEnglish) {
                "Smart Accountant v$versionName • Developed by ${AboutDeveloperConfig.DEVELOPER_NAME_EN}"
            } else {
                "محاسبي الذكي الإصدار $versionName • تطوير ${AboutDeveloperConfig.DEVELOPER_NAME_AR}"
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Text(
            text = "© 2026 ${AboutDeveloperConfig.DEVELOPER_HANDLE} • ${AboutDeveloperConfig.EMAIL}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SectionTitleRow(
    icon: ImageVector,
    title: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private suspend fun checkLatestRelease(
    currentVersion: String,
    isEnglish: Boolean
): UpdateCheckState = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    val request = Request.Builder()
        .url(AboutDeveloperConfig.GITHUB_LATEST_API_URL)
        .header("Accept", "application/vnd.github+json")
        .build()

    try {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return@withContext UpdateCheckState.ChannelNotice(
                    message = if (isEnglish) {
                        "No published update package was found on the release channel yet. You can check the releases page directly."
                    } else {
                        "لم يتم نشر حزمة تحديث جديدة على قناة الإصدارات بعد، يمكنك متابعة صفحة الإصدارات مباشرة."
                    },
                    releasesUrl = AboutDeveloperConfig.RELEASES_URL
                )
            }

            val body = response.body?.string().orEmpty()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            val releaseNotes = json.optString("body").trim().takeIf { it.isNotBlank() }
            val htmlUrl = json.optString("html_url").ifBlank { AboutDeveloperConfig.RELEASES_URL }

            val assets = json.optJSONArray("assets")
            var apkUrl = htmlUrl
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val download = asset.optString("browser_download_url")
                    if (download.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = download
                        break
                    }
                }
            }

            if (tagName.isNotBlank() && compareSemanticVersions(tagName, currentVersion) > 0) {
                UpdateCheckState.UpdateAvailable(
                    latestVersion = tagName,
                    releaseNotes = releaseNotes,
                    downloadUrl = apkUrl
                )
            } else {
                UpdateCheckState.UpToDate(currentVersion)
            }
        }
    } catch (_: Exception) {
        UpdateCheckState.ChannelNotice(
            message = if (isEnglish) {
                "Could not connect to the update server right now. Check your internet connection or open the releases page."
            } else {
                "تعذر الاتصال بخادم التحديثات حالياً. تأكد من الاتصال بالإنترنت أو افتح صفحة الإصدارات والتنزيل."
            },
            releasesUrl = AboutDeveloperConfig.RELEASES_URL
        )
    }
}

internal fun compareSemanticVersions(remote: String, local: String): Int {
    val remoteParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val localParts = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val maxLen = maxOf(remoteParts.size, localParts.size)
    for (i in 0 until maxLen) {
        val r = remoteParts.getOrElse(i) { 0 }
        val l = localParts.getOrElse(i) { 0 }
        if (r != l) return r.compareTo(l)
    }
    return 0
}

private fun openExternalUrl(context: Context, url: String, isEnglish: Boolean) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(
            context,
            if (isEnglish) "No app found to open this link" else "لا يوجد تطبيق متاح لفتح هذا الرابط",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun openEmailIntent(context: Context, isEnglish: Boolean) {
    val subject = Uri.encode(
        if (isEnglish) "Smart Accountant Support / Inquiry" else "تواصل بخصوص تطبيق محاسبي الذكي"
    )
    val uri = Uri.parse("mailto:${AboutDeveloperConfig.EMAIL}?subject=$subject")
    try {
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        copyToClipboard(
            context = context,
            label = "Email",
            text = AboutDeveloperConfig.EMAIL,
            toastMsg = if (isEnglish) "No email app found; email copied instead" else "لا يوجد تطبيق بريد؛ تم نسخ البريد الإلكتروني"
        )
    }
}

private fun shareAppInvite(context: Context, isEnglish: Boolean, versionName: String) {
    val text = if (isEnglish) {
        "Smart Accountant (v$versionName) — AI Accounting, Invoices & Inventory Management.\n" +
            "Developer: ${AboutDeveloperConfig.DEVELOPER_NAME_EN}\n" +
            "Download & Releases: ${AboutDeveloperConfig.LATEST_RELEASE_DOWNLOAD_URL}\n" +
            "GitHub: ${AboutDeveloperConfig.GITHUB_URL}"
    } else {
        "تطبيق محاسبي الذكي (الإصدار $versionName) — منظومة المحاسبة الذكية وإدارة المبيعات والمخازن.\n" +
            "تطوير: ${AboutDeveloperConfig.DEVELOPER_NAME_AR}\n" +
            "رابط التنزيل والتحديثات: ${AboutDeveloperConfig.LATEST_RELEASE_DOWNLOAD_URL}\n" +
            "GitHub: ${AboutDeveloperConfig.GITHUB_URL}"
    }
    try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, if (isEnglish) "Smart Accountant App" else "تطبيق محاسبي الذكي")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            if (isEnglish) "Share Smart Accountant" else "مشاركة تطبيق محاسبي الذكي"
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (_: Exception) {
        copyToClipboard(
            context = context,
            label = "Share Link",
            text = AboutDeveloperConfig.LATEST_RELEASE_DOWNLOAD_URL,
            toastMsg = if (isEnglish) "Download link copied" else "تم نسخ رابط التنزيل"
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String, toastMsg: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}
