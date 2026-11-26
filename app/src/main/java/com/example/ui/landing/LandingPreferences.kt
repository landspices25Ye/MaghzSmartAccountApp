package com.example.ui.landing

import android.content.Context
import android.content.SharedPreferences

class LandingPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("smart_accountant_landing_prefs", Context.MODE_PRIVATE)

    var shouldShowOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_SHOW_LANDING_ON_LAUNCH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_LANDING_ON_LAUNCH, value).apply()
        }

    companion object {
        private const val KEY_SHOW_LANDING_ON_LAUNCH = "key_show_landing_on_launch"
    }
}
