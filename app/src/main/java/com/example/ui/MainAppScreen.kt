package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.Party
import com.example.localization.LocalAppLanguage
import com.example.localization.LocalIsEnglish
import com.example.localization.displayNavLabel
import com.example.localization.displayTitle
import com.example.ui.components.AiMemoryDialog
import com.example.ui.components.AiSettingsDialog
import com.example.ui.components.BatchCommandsDialog
import com.example.ui.components.BiometricSettingsDialog
import com.example.ui.components.BudgetsDialog
import com.example.ui.components.CompanyProfileDialog
import com.example.ui.components.CurrenciesDialog
import com.example.ui.components.DatabaseBackupDialog
import com.example.ui.components.ExpenseCategoriesDialog
import com.example.ui.components.LanguageSettingsDialog
import com.example.ui.components.MicrophonePermissionDialog
import com.example.ui.components.PermissionPreferences
import com.example.ui.components.ReminderSettingsDialog
import com.example.ui.components.RoomDriveSyncStatusBar
import com.example.ui.components.ThemeSettingsDialog
import com.example.ui.components.VoiceTransactionDialog
import com.example.ui.components.batch.InternalVerificationConflictDialog
import com.example.ui.components.hasMicrophonePermission
import com.example.ui.landing.LandingDestination
import com.example.ui.screens.AboutUsScreen
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinanceHubScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.LandingScreen
import com.example.ui.screens.SalesPurchasesScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import com.example.ui.viewmodel.ConflictAlertSource

enum class Screen(val title: String, val navLabel: String, val icon: ImageVector) {
    DASHBOARD("محاسب AI", "الرئيسية", Icons.Default.Dashboard),
    SALES_PURCHASES("المبيعات والمشتريات", "المبيعات", Icons.Default.Receipt),
    WAREHOUSES("المخازن والمستودعات", "المخازن", Icons.Default.Warehouse),
    FINANCE("الحسابات والتقارير", "الحسابات", Icons.Default.AccountBalance),
    AI_CHAT("مساعد محاسب AI", "محاسب AI", Icons.Default.AutoAwesome)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(
    viewModel: AccountingViewModel,
    initialScreen: Screen = Screen.DASHBOARD,
    openVoiceOnStart: Boolean = false
) {
    var currentScreen by remember { mutableStateOf(initialScreen) }
    var salesPurchasesTab by remember { mutableIntStateOf(0) }
    var financeTab by remember { mutableIntStateOf(0) }
    var selectedPartyForStatement by remember { mutableStateOf<Party?>(null) }

    var showVoiceDialog by remember { mutableStateOf(openVoiceOnStart) }
    var showAiSettingsDialog by remember { mutableStateOf(false) }
    var showCurrenciesDialog by remember { mutableStateOf(false) }
    var showExpenseCategoriesDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showAiMemoryDialog by remember { mutableStateOf(false) }
    var showBiometricSettingsDialog by remember { mutableStateOf(false) }
    var showReminderSettingsDialog by remember { mutableStateOf(false) }
    var showBudgetsDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showCompanyProfileDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showLandingShowcase by remember { mutableStateOf(false) }
    var showAboutUsScreen by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showConflictBatchInspectorDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val permPrefs = remember(context) { PermissionPreferences(context) }
    var showMicPermissionDialog by remember { mutableStateOf(false) }
    var openVoiceAfterMicGrant by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasMicrophonePermission(context) && !permPrefs.hasPromptedMicOnLaunch) {
            permPrefs.hasPromptedMicOnLaunch = true
            openVoiceAfterMicGrant = false
            showMicPermissionDialog = true
        }
    }

    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isEnglish = com.example.localization.LanguagePreferences.isEnglishActive(appLanguage, context)
    val layoutDir = if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
    val currentThemeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val feedback by viewModel.operationFeedback.collectAsStateWithLifecycle()
    val conflictAlert by viewModel.conflictAlertDialog.collectAsStateWithLifecycle()
    val conflictToast by viewModel.conflictToastMessage.collectAsStateWithLifecycle()
    val openBatchInspectorSignal by viewModel.openBatchInspectorSignal.collectAsStateWithLifecycle()
    val driveSyncStatus by viewModel.driveSyncStatus.collectAsStateWithLifecycle()

    LaunchedEffect(feedback) {
        feedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(conflictToast) {
        conflictToast?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.clearConflictToast()
        }
    }

    LaunchedEffect(openBatchInspectorSignal) {
        if (openBatchInspectorSignal > 0) {
            showConflictBatchInspectorDialog = true
        }
    }

    BackHandler(enabled = currentScreen != Screen.DASHBOARD) {
        currentScreen = Screen.DASHBOARD
    }

    CompositionLocalProvider(
        LocalAppLanguage provides appLanguage,
        LocalIsEnglish provides isEnglish,
        LocalLayoutDirection provides layoutDir
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Screen.entries.forEach { screen ->
                            val navLabel = screen.displayNavLabel(isEnglish)
                            NavigationRailItem(
                                selected = currentScreen == screen,
                                onClick = {
                                    currentScreen = screen
                                    selectedPartyForStatement = null
                                },
                                icon = { Icon(screen.icon, contentDescription = navLabel) },
                                label = { Text(navLabel, maxLines = 1, fontSize = 11.sp) },
                                modifier = Modifier.testTag("nav_item_${screen.name.lowercase()}"),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            TopAppBar(
                                expandedHeight = 60.dp,
                                windowInsets = WindowInsets.statusBars,
                                title = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (currentScreen == Screen.DASHBOARD) {
                                            Surface(
                                                shape = RoundedCornerShape(11.dp),
                                                shadowElevation = 2.dp,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Image(
                                                    painter = painterResource(id = R.drawable.mohaseb_ai_icon_1796328725491),
                                                    contentDescription = currentScreen.displayTitle(isEnglish),
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        } else {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                                shape = RoundedCornerShape(11.dp),
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = currentScreen.icon,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = currentScreen.displayTitle(isEnglish),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            if (currentScreen == Screen.DASHBOARD) {
                                                Text(
                                                    text = if (isEnglish) "Smart Financial OS" else "النظام المالي الذكي",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                },
                                actions = {
                                    IconButton(
                                        onClick = {
                                            financeTab = 3
                                            currentScreen = Screen.FINANCE
                                        },
                                        modifier = Modifier.testTag("topbar_reports_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Assessment,
                                            contentDescription = if (isEnglish) "Reports" else "التقارير",
                                            tint = if (currentScreen == Screen.FINANCE && financeTab == 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val nextMode = when (currentThemeMode) {
                                                AppThemeMode.LIGHT -> AppThemeMode.DARK
                                                AppThemeMode.DARK -> AppThemeMode.SYSTEM
                                                AppThemeMode.SYSTEM -> AppThemeMode.LIGHT
                                            }
                                            viewModel.setThemeMode(nextMode)
                                        },
                                        modifier = Modifier.testTag("topbar_theme_quick_toggle")
                                    ) {
                                        val icon = when (currentThemeMode) {
                                            AppThemeMode.LIGHT -> Icons.Default.LightMode
                                            AppThemeMode.DARK -> Icons.Default.DarkMode
                                            AppThemeMode.SYSTEM -> Icons.Default.Palette
                                        }
                                        Icon(icon, contentDescription = if (isEnglish) "Toggle Theme" else "تغيير المظهر", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }

                                    IconButton(
                                        onClick = {
                                            if (hasMicrophonePermission(context)) {
                                                showVoiceDialog = true
                                            } else {
                                                openVoiceAfterMicGrant = true
                                                showMicPermissionDialog = true
                                            }
                                        },
                                        modifier = Modifier.testTag("topbar_voice_action_button")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Mic,
                                                contentDescription = if (isEnglish) "Voice Entry" else "تسجيل بالصوت",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { showTopMenu = true },
                                        modifier = Modifier.testTag("topbar_settings_menu_button")
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = if (isEnglish) "Settings Menu" else "قائمة الإعدادات", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }

                                    DropdownMenu(
                                        expanded = showTopMenu,
                                        onDismissRequest = { showTopMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🌐 App Language (عربي / EN)" else "🌐 لغة التطبيق (عربي / EN)") },
                                            onClick = { showTopMenu = false; showLanguageDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, tint = PrimaryGreen) },
                                            modifier = Modifier.testTag("menu_language_settings")
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🎨 App Theme (Light / Dark / System)" else "🎨 مظهر التطبيق (فاتح / داكن / نظام)") },
                                            onClick = { showTopMenu = false; showThemeDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "💰 Currencies & Default Currency" else "💰 إعدادات العملات والعملة الافتراضية") },
                                            onClick = { showTopMenu = false; showCurrenciesDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "📂 Expense Categories" else "📂 إعداد بنود المصروفات (التصنيفات)") },
                                            onClick = { showTopMenu = false; showExpenseCategoriesDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Category, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "📊 Monthly Budgets & Alerts" else "📊 الميزانيات التقديرية وتنبيهات الإنفاق") },
                                            onClick = { showTopMenu = false; showBudgetsDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Assessment, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "💾 Backup & Google Drive" else "💾 النسخ الاحتياطي و Google Drive") },
                                            onClick = { showTopMenu = false; showBackupDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "⏰ Reminders & Notifications" else "⏰ التذكيرات والإشعارات الدورية") },
                                            onClick = { showTopMenu = false; showReminderSettingsDialog = true },
                                            leadingIcon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🔐 Security & Biometric Lock" else "🔐 الأمان وقفل البصمة/الوجه") },
                                            onClick = { showTopMenu = false; showBiometricSettingsDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🧠 Mohaseb AI Memory" else "🧠 ذاكرة محاسب AI") },
                                            onClick = { showTopMenu = false; showAiMemoryDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Psychology, contentDescription = null, tint = PrimaryGreen) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🤖 AI Settings (Gemini)" else "🤖 إعدادات الذكاء الاصطناعي (Gemini)") },
                                            onClick = { showTopMenu = false; showAiSettingsDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "🏢 Company Profile & Logo (Reports)" else "🏢 بيانات الشركة والشعار (للتقارير)") },
                                            onClick = { showTopMenu = false; showCompanyProfileDialog = true },
                                            leadingIcon = { Icon(Icons.Default.Business, contentDescription = null, tint = PrimaryGreen) }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "✨ App Overview & Showcase" else "✨ صفحة الهبوط التعريفية بالتطبيق") },
                                            onClick = { showTopMenu = false; showLandingShowcase = true },
                                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = PrimaryGreen) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isEnglish) "ℹ️ About Us & Developer" else "ℹ️ من نحن والمطور") },
                                            onClick = { showTopMenu = false; showAboutUsScreen = true },
                                            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                            modifier = Modifier.testTag("menu_about_us")
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            RoomDriveSyncStatusBar(
                                snapshot = driveSyncStatus,
                                onClick = {
                                    viewModel.refreshDriveSyncStatus()
                                    showBackupDialog = true
                                }
                            )
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    Screen.entries.forEach { screen ->
                                        val navLabel = screen.displayNavLabel(isEnglish)
                                        NavigationBarItem(
                                            selected = currentScreen == screen,
                                            onClick = {
                                                currentScreen = screen
                                                selectedPartyForStatement = null
                                            },
                                            icon = { Icon(screen.icon, contentDescription = navLabel) },
                                            label = {
                                                Text(
                                                    text = navLabel,
                                                    maxLines = 1,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (currentScreen == screen) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            modifier = Modifier.testTag("nav_item_${screen.name.lowercase()}"),
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { paddingValues ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .consumeWindowInsets(paddingValues)
                            .imePadding()
                    ) {
                        Crossfade(
                            targetState = currentScreen,
                            animationSpec = tween(durationMillis = 160),
                            label = "main_screen_crossfade"
                        ) { screen ->
                            when (screen) {
                                Screen.DASHBOARD -> DashboardScreen(
                                    viewModel = viewModel,
                                    onNavigateToAi = { currentScreen = Screen.AI_CHAT },
                                    onNavigateToParties = {
                                        financeTab = 1
                                        currentScreen = Screen.FINANCE
                                    },
                                    onNavigateToCashBoxes = {
                                        financeTab = 2
                                        currentScreen = Screen.FINANCE
                                    },
                                    onNavigateToTransactions = {
                                        financeTab = 0
                                        currentScreen = Screen.FINANCE
                                    },
                                    onNavigateToSales = {
                                        salesPurchasesTab = 0
                                        currentScreen = Screen.SALES_PURCHASES
                                    },
                                    onNavigateToPurchases = {
                                        salesPurchasesTab = 1
                                        currentScreen = Screen.SALES_PURCHASES
                                    },
                                    onNavigateToWarehouses = {
                                        currentScreen = Screen.WAREHOUSES
                                    }
                                )
                                Screen.SALES_PURCHASES -> SalesPurchasesScreen(
                                    viewModel = viewModel,
                                    initialTab = salesPurchasesTab
                                )
                                Screen.WAREHOUSES -> InventoryScreen(viewModel = viewModel)
                                Screen.FINANCE -> FinanceHubScreen(
                                    viewModel = viewModel,
                                    initialTab = financeTab,
                                    preselectedParty = selectedPartyForStatement,
                                    onOpenStatement = { party ->
                                        selectedPartyForStatement = party
                                        financeTab = 3
                                    }
                                )
                                Screen.AI_CHAT -> AiChatScreen(viewModel = viewModel)
                            }
                        }

                        if (showVoiceDialog) {
                            VoiceTransactionDialog(viewModel = viewModel, onDismiss = { showVoiceDialog = false })
                        }
                        if (showMicPermissionDialog) {
                            MicrophonePermissionDialog(
                                onDismiss = {
                                    showMicPermissionDialog = false
                                    openVoiceAfterMicGrant = false
                                },
                                onPermissionGranted = {
                                    val shouldOpenVoice = openVoiceAfterMicGrant
                                    openVoiceAfterMicGrant = false
                                    if (shouldOpenVoice) {
                                        showVoiceDialog = true
                                    }
                                }
                            )
                        }
                        if (showCurrenciesDialog) {
                            CurrenciesDialog(viewModel = viewModel, onDismiss = { showCurrenciesDialog = false })
                        }
                        if (showExpenseCategoriesDialog) {
                            ExpenseCategoriesDialog(viewModel = viewModel, onDismiss = { showExpenseCategoriesDialog = false })
                        }
                        if (showAiSettingsDialog) {
                            AiSettingsDialog(viewModel = viewModel, onDismiss = { showAiSettingsDialog = false })
                        }
                        if (showBackupDialog) {
                            DatabaseBackupDialog(viewModel = viewModel, onDismiss = { showBackupDialog = false })
                        }
                        if (showAiMemoryDialog) {
                            AiMemoryDialog(viewModel = viewModel, onDismiss = { showAiMemoryDialog = false })
                        }
                        if (showBiometricSettingsDialog) {
                            BiometricSettingsDialog(onDismiss = { showBiometricSettingsDialog = false })
                        }
                        if (showReminderSettingsDialog) {
                            ReminderSettingsDialog(onDismiss = { showReminderSettingsDialog = false })
                        }
                        if (showBudgetsDialog) {
                            BudgetsDialog(viewModel = viewModel, onDismiss = { showBudgetsDialog = false })
                        }
                        if (showThemeDialog) {
                            ThemeSettingsDialog(viewModel = viewModel, onDismiss = { showThemeDialog = false })
                        }
                        if (showLanguageDialog) {
                            LanguageSettingsDialog(viewModel = viewModel, onDismiss = { showLanguageDialog = false })
                        }
                        if (showCompanyProfileDialog) {
                            CompanyProfileDialog(viewModel = viewModel, onDismiss = { showCompanyProfileDialog = false })
                        }
                        if (showConflictBatchInspectorDialog) {
                            BatchCommandsDialog(
                                viewModel = viewModel,
                                onDismiss = { showConflictBatchInspectorDialog = false }
                            )
                        }
                        conflictAlert?.takeIf { it.source == ConflictAlertSource.CHAT_OR_VOICE }?.let { alert ->
                            InternalVerificationConflictDialog(
                                event = alert,
                                onApplyAutoFix = { viewModel.applyConflictAutoFix() },
                                onInspectAndEdit = { viewModel.openConflictBatchInInspector() },
                                onExecuteValidOnly = { viewModel.executeValidFromConflictAlert() },
                                onBypassAndExecuteAll = { viewModel.bypassAndExecuteFromConflictAlert() },
                                onDismiss = { viewModel.dismissConflictAlertDialog() }
                            )
                        }
                    }
                }
            }

            if (showLandingShowcase) {
                LandingScreen(
                    isModalOverlay = true,
                    onContinue = { destination, _ ->
                        showLandingShowcase = false
                        when (destination) {
                            LandingDestination.AI_CHAT -> currentScreen = Screen.AI_CHAT
                            LandingDestination.VOICE_ENTRY -> {
                                if (hasMicrophonePermission(context)) {
                                    showVoiceDialog = true
                                } else {
                                    openVoiceAfterMicGrant = true
                                    showMicPermissionDialog = true
                                }
                            }
                            LandingDestination.DASHBOARD -> Unit
                        }
                    }
                )
            }

            if (showAboutUsScreen) {
                AboutUsScreen(
                    onBack = { showAboutUsScreen = false }
                )
            }
        }
    }
}
