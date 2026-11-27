package com.example.localization

import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppLanguage(val tag: String, val labelAr: String, val labelEn: String) {
    SYSTEM("system", "حسب لغة الجهاز", "System Default"),
    ARABIC("ar", "العربية", "Arabic (العربية)"),
    ENGLISH("en", "English (الإنجليزية)", "English")
}

class LanguagePreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _language = MutableStateFlow(resolveInitialLanguage())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private fun resolveInitialLanguage(): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val lm = appContext.getSystemService(LocaleManager::class.java)
                val appLocales = lm?.applicationLocales
                if (appLocales != null && !appLocales.isEmpty) {
                    val primary = appLocales[0]?.language?.lowercase().orEmpty()
                    if (primary.startsWith("en")) return AppLanguage.ENGLISH
                    if (primary.startsWith("ar")) return AppLanguage.ARABIC
                }
            } catch (_: Exception) {
            }
        }
        val savedName = prefs.getString(KEY_LANGUAGE, AppLanguage.ARABIC.name)
        return try {
            AppLanguage.valueOf(savedName ?: AppLanguage.ARABIC.name)
        } catch (_: Exception) {
            AppLanguage.ARABIC
        }
    }

    fun setLanguage(lang: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, lang.name).apply()
        _language.value = lang
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val lm = appContext.getSystemService(LocaleManager::class.java)
                lm?.applicationLocales = when (lang) {
                    AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                    AppLanguage.ARABIC -> LocaleList.forLanguageTags("ar")
                    AppLanguage.ENGLISH -> LocaleList.forLanguageTags("en")
                }
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "smart_accountant_language_prefs"
        private const val KEY_LANGUAGE = "key_app_language"

        fun isEnglishActive(lang: AppLanguage, context: Context? = null): Boolean {
            return when (lang) {
                AppLanguage.ENGLISH -> true
                AppLanguage.ARABIC -> false
                AppLanguage.SYSTEM -> {
                    val sysLang = if (context != null) {
                        context.resources.configuration.locales[0]?.language
                    } else {
                        Locale.getDefault().language
                    }
                    !sysLang.isNullOrBlank() && !sysLang.lowercase().startsWith("ar")
                }
            }
        }

        fun resolveLocale(lang: AppLanguage, context: Context): Locale {
            return when (lang) {
                AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
                AppLanguage.ENGLISH -> Locale.ENGLISH
                AppLanguage.SYSTEM -> {
                    val sys = context.resources.configuration.locales[0] ?: Locale.getDefault()
                    if (sys.language.lowercase().startsWith("ar")) Locale.forLanguageTag("ar") else Locale.ENGLISH
                }
            }
        }

        fun localizedContext(baseContext: Context, lang: AppLanguage): Context {
            val locale = resolveLocale(lang, baseContext)
            Locale.setDefault(locale)
            val config = Configuration(baseContext.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            return baseContext.createConfigurationContext(config)
        }
    }
}
