package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

data class CompanyProfile(
    val companyName: String = "",
    val tagline: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val taxNumber: String = "",
    val footerNote: String = "",
    val logoPath: String = "",
    val showLogoInReports: Boolean = true
) {
    val hasCustomInfo: Boolean
        get() = companyName.isNotBlank() ||
            tagline.isNotBlank() ||
            phone.isNotBlank() ||
            email.isNotBlank() ||
            address.isNotBlank() ||
            taxNumber.isNotBlank() ||
            footerNote.isNotBlank() ||
            logoPath.isNotBlank()
}

class CompanyProfilePreferences(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _profileFlow = MutableStateFlow(loadProfile())
    val profileFlow: StateFlow<CompanyProfile> = _profileFlow.asStateFlow()

    fun getProfile(): CompanyProfile = loadProfile()

    private fun loadProfile(): CompanyProfile {
        val rawLogoPath = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        val validLogoPath = if (rawLogoPath.isNotBlank() && File(rawLogoPath).exists()) rawLogoPath else ""
        return CompanyProfile(
            companyName = prefs.getString(KEY_COMPANY_NAME, "").orEmpty(),
            tagline = prefs.getString(KEY_TAGLINE, "").orEmpty(),
            phone = prefs.getString(KEY_PHONE, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            address = prefs.getString(KEY_ADDRESS, "").orEmpty(),
            taxNumber = prefs.getString(KEY_TAX_NUMBER, "").orEmpty(),
            footerNote = prefs.getString(KEY_FOOTER_NOTE, "").orEmpty(),
            logoPath = validLogoPath,
            showLogoInReports = prefs.getBoolean(KEY_SHOW_LOGO_IN_REPORTS, true)
        )
    }

    fun saveProfile(profile: CompanyProfile) {
        prefs.edit()
            .putString(KEY_COMPANY_NAME, profile.companyName.trim())
            .putString(KEY_TAGLINE, profile.tagline.trim())
            .putString(KEY_PHONE, profile.phone.trim())
            .putString(KEY_EMAIL, profile.email.trim())
            .putString(KEY_ADDRESS, profile.address.trim())
            .putString(KEY_TAX_NUMBER, profile.taxNumber.trim())
            .putString(KEY_FOOTER_NOTE, profile.footerNote.trim())
            .putString(KEY_LOGO_PATH, profile.logoPath)
            .putBoolean(KEY_SHOW_LOGO_IN_REPORTS, profile.showLogoInReports)
            .apply()
        _profileFlow.value = loadProfile()
    }

    fun saveLogoFromUri(uri: Uri): String? {
        return try {
            val inputStream = appContext.contentResolver.openInputStream(uri) ?: return null
            val originalBitmap = inputStream.use { BitmapFactory.decodeStream(it) } ?: return null

            val maxDim = 360
            val width = originalBitmap.width
            val height = originalBitmap.height
            val scaledBitmap = if (width > maxDim || height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
                val targetW = (width * ratio).toInt().coerceAtLeast(1)
                val targetH = (height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true)
            } else {
                originalBitmap
            }

            // Clean up previous logo files in filesDir
            appContext.filesDir.listFiles { file ->
                file.name.startsWith("company_logo_") && file.name.endsWith(".png")
            }?.forEach { it.delete() }

            val targetFile = File(appContext.filesDir, "company_logo_${System.currentTimeMillis()}.png")
            FileOutputStream(targetFile).use { fos ->
                scaledBitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }

            if (scaledBitmap !== originalBitmap) {
                scaledBitmap.recycle()
            }
            originalBitmap.recycle()

            prefs.edit().putString(KEY_LOGO_PATH, targetFile.absolutePath).apply()
            _profileFlow.value = loadProfile()
            targetFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun removeLogo() {
        val currentPath = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        if (currentPath.isNotBlank()) {
            runCatching { File(currentPath).delete() }
        }
        prefs.edit().remove(KEY_LOGO_PATH).apply()
        _profileFlow.value = loadProfile()
    }

    fun getLogoDataUri(): String? {
        val profile = loadProfile()
        if (!profile.showLogoInReports || profile.logoPath.isBlank()) return null
        val file = File(profile.logoPath)
        if (!file.exists()) return null
        return try {
            val bytes = file.readBytes()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/png;base64,$encoded"
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "smart_accountant_company_profile"
        private const val KEY_COMPANY_NAME = "company_name"
        private const val KEY_TAGLINE = "company_tagline"
        private const val KEY_PHONE = "company_phone"
        private const val KEY_EMAIL = "company_email"
        private const val KEY_ADDRESS = "company_address"
        private const val KEY_TAX_NUMBER = "company_tax_number"
        private const val KEY_FOOTER_NOTE = "company_footer_note"
        private const val KEY_LOGO_PATH = "company_logo_path"
        private const val KEY_SHOW_LOGO_IN_REPORTS = "show_logo_in_reports"
    }
}
