package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.security.BiometricPreferences
import com.example.ui.MainAppScreen
import com.example.ui.Screen
import com.example.ui.landing.LandingDestination
import com.example.ui.landing.LandingPreferences
import com.example.ui.screens.BiometricLockScreen
import com.example.ui.screens.LandingScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.AccountingViewModel

private enum class AppRootStage {
    SPLASH,
    LANDING,
    BIOMETRIC,
    MAIN
}

class MainActivity : FragmentActivity() {

    private val viewModel: AccountingViewModel by viewModels()
    private lateinit var biometricPreferences: BiometricPreferences
    private lateinit var landingPreferences: LandingPreferences
    private val isUnlockedState = mutableStateOf(false)
    private var isAppInBackground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        biometricPreferences = BiometricPreferences(this)
        landingPreferences = LandingPreferences(this)

        // If biometric lock is disabled by user, set as unlocked
        if (!biometricPreferences.isBiometricEnabled) {
            isUnlockedState.value = true
        }

        enableEdgeToEdge()
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
            val context = androidx.compose.ui.platform.LocalContext.current
            val isEnglish = com.example.localization.LanguagePreferences.isEnglishActive(appLanguage, context)
            val layoutDirection = if (isEnglish) androidx.compose.ui.unit.LayoutDirection.Ltr else androidx.compose.ui.unit.LayoutDirection.Rtl
            val systemInDark = isSystemInDarkTheme()
            val isDarkTheme = when (themeMode) {
                com.example.ui.theme.AppThemeMode.DARK -> true
                com.example.ui.theme.AppThemeMode.LIGHT -> false
                com.example.ui.theme.AppThemeMode.SYSTEM -> systemInDark
            }

            androidx.compose.runtime.CompositionLocalProvider(
                com.example.localization.LocalAppLanguage provides appLanguage,
                com.example.localization.LocalIsEnglish provides isEnglish,
                androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection
            ) {
                MyApplicationTheme(darkTheme = isDarkTheme) {
                    var isSplashActive by remember { mutableStateOf(true) }
                    var isLandingActive by remember {
                        mutableStateOf(landingPreferences.shouldShowOnLaunch)
                    }
                    var pendingDestination by remember {
                        mutableStateOf(LandingDestination.DASHBOARD)
                    }
                    val isUnlocked by remember { isUnlockedState }

                    val currentStage = when {
                        isSplashActive -> AppRootStage.SPLASH
                        isLandingActive -> AppRootStage.LANDING
                        biometricPreferences.isBiometricEnabled && !isUnlocked -> AppRootStage.BIOMETRIC
                        else -> AppRootStage.MAIN
                    }

                    Crossfade(
                        targetState = currentStage,
                        animationSpec = tween(durationMillis = 450),
                        label = "root_stage_crossfade"
                    ) { stage ->
                        when (stage) {
                            AppRootStage.SPLASH -> {
                                SplashScreen(
                                    onSplashFinished = { isSplashActive = false }
                                )
                            }
                            AppRootStage.LANDING -> {
                                LandingScreen(
                                    isModalOverlay = false,
                                    initialSkipOnNextLaunch = !landingPreferences.shouldShowOnLaunch,
                                    onContinue = { destination, skipFuture ->
                                        if (skipFuture) {
                                            landingPreferences.shouldShowOnLaunch = false
                                        }
                                        pendingDestination = destination
                                        isLandingActive = false
                                    }
                                )
                            }
                            AppRootStage.BIOMETRIC -> {
                                BiometricLockScreen(
                                    onUnlocked = {
                                        isUnlockedState.value = true
                                    }
                                )
                            }
                            AppRootStage.MAIN -> {
                                MainAppScreen(
                                    viewModel = viewModel,
                                    initialScreen = when (pendingDestination) {
                                        LandingDestination.AI_CHAT -> Screen.AI_CHAT
                                        else -> Screen.DASHBOARD
                                    },
                                    openVoiceOnStart = pendingDestination == LandingDestination.VOICE_ENTRY
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        isAppInBackground = true
    }

    override fun onResume() {
        super.onResume()
        if (isAppInBackground) {
            isAppInBackground = false
            if (biometricPreferences.isBiometricEnabled && biometricPreferences.isLockOnBackgroundEnabled) {
                isUnlockedState.value = false
            }
        }
    }
}
