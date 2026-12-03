package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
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
            companyName = prefs.getString(KEY_COMPANY_NAME, null) ?: DEFAULT_COMPANY_NAME,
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
            val decoded = decodeSampledBitmapFromUri(uri, MAX_LOGO_DIM_PX) ?: return null
            saveBitmapAsLogo(decoded)
        } catch (t: Throwable) {
            t.printStackTrace()
            null
        }
    }

    fun saveGeneratedLogo(companyName: String, primaryColorArgb: Int, styleIndex: Int = 0): String? {
        return try {
            val size = 360
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val darker = darkenColor(primaryColorArgb, 0.72f)
            val lighter = lightenColor(primaryColorArgb, 0.16f)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    lighter, darker, Shader.TileMode.CLAMP
                )
            }
            val rect = RectF(12f, 12f, size - 12f, size - 12f)
            val cornerRadius = when (styleIndex % 3) {
                1 -> size / 2f
                2 -> 42f
                else -> 84f
            }
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, bgPaint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6f
                color = Color.argb(95, 255, 255, 255)
            }
            canvas.drawRoundRect(
                RectF(24f, 24f, size - 24f, size - 24f),
                (cornerRadius - 10f).coerceAtLeast(16f),
                (cornerRadius - 10f).coerceAtLeast(16f),
                borderPaint
            )

            val initials = extractCompanyMonogram(companyName)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (initials.length <= 1) 156f else 118f
            }
            val textY = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(initials, size / 2f, textY, textPaint)

            saveBitmapAsLogo(bitmap)
        } catch (t: Throwable) {
            t.printStackTrace()
            null
        }
    }

    private fun decodeSampledBitmapFromUri(uri: Uri, targetMaxDim: Int): Bitmap? {
        // Pass 1: Read bounds only to avoid OutOfMemoryError on large camera photos
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (boundsOptions.outWidth > 0 && boundsOptions.outHeight > 0) {
                inSampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, targetMaxDim)
            }
        }

        val sampled = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        }.getOrNull()

        if (sampled != null) return sampled

        // Pass 2: ImageDecoder fallback for HEIC/AVIF/modern formats on API 28+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w > targetMaxDim || h > targetMaxDim) {
                        val sample = calculateInSampleSize(w, h, targetMaxDim)
                        decoder.setTargetSampleSize(sample)
                    }
                }
            }.getOrNull()
        }
        return null
    }

    private fun saveBitmapAsLogo(originalBitmap: Bitmap): String? {
        val width = originalBitmap.width
        val height = originalBitmap.height
        if (width <= 0 || height <= 0) {
            originalBitmap.recycle()
            return null
        }

        val scaledBitmap = if (width > MAX_LOGO_DIM_PX || height > MAX_LOGO_DIM_PX) {
            val ratio = minOf(MAX_LOGO_DIM_PX.toFloat() / width, MAX_LOGO_DIM_PX.toFloat() / height)
            val targetW = (width * ratio).toInt().coerceAtLeast(1)
            val targetH = (height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true)
        } else {
            originalBitmap
        }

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

        prefs.edit()
            .putString(KEY_LOGO_PATH, targetFile.absolutePath)
            .putBoolean(KEY_LOGO_MANUALLY_REMOVED, false)
            .apply()
        _profileFlow.value = loadProfile()
        return targetFile.absolutePath
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqMaxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        if (maxSide > reqMaxDim * 2) {
            val halfW = width / 2
            val halfH = height / 2
            while ((halfW / inSampleSize) >= reqMaxDim && (halfH / inSampleSize) >= reqMaxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun extractCompanyMonogram(name: String): String {
        val words = name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in setOf("شركة", "مؤسسة", "مكتب", "متجر", "ال") }
        return when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}"
            words.size == 1 -> words[0].take(2)
            name.trim().isNotEmpty() -> name.trim().take(2)
            else -> "م ذ"
        }
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun removeLogo() {
        val currentPath = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        if (currentPath.isNotBlank()) {
            runCatching { File(currentPath).delete() }
        }
        prefs.edit()
            .remove(KEY_LOGO_PATH)
            .putBoolean(KEY_LOGO_MANUALLY_REMOVED, true)
            .apply()
        _profileFlow.value = loadProfile()
    }

    fun isUsingDefaultBundledLogo(): Boolean {
        val profile = loadProfile()
        return profile.logoPath.isBlank() && !prefs.getBoolean(KEY_LOGO_MANUALLY_REMOVED, false)
    }

    fun restoreDefaultLogo() {
        val currentPath = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        if (currentPath.isNotBlank()) {
            runCatching { File(currentPath).delete() }
        }
        prefs.edit()
            .remove(KEY_LOGO_PATH)
            .putBoolean(KEY_LOGO_MANUALLY_REMOVED, false)
            .apply()
        _profileFlow.value = loadProfile()
    }

    fun getLogoDataUri(): String? {
        val profile = loadProfile()
        if (!profile.showLogoInReports) return null

        if (profile.logoPath.isNotBlank()) {
            val file = File(profile.logoPath)
            if (file.exists()) {
                return try {
                    val bytes = file.readBytes()
                    val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    "data:image/png;base64,$encoded"
                } catch (_: Exception) {
                    null
                }
            }
        }

        if (prefs.getBoolean(KEY_LOGO_MANUALLY_REMOVED, false)) {
            return null
        }

        return decodeBundledDefaultLogoDataUri()
    }

    private fun decodeBundledDefaultLogoDataUri(): String? {
        return try {
            val raw = BitmapFactory.decodeResource(
                appContext.resources,
                R.drawable.img_company_logo_1796165439309
            ) ?: return null
            val scaled = if (raw.width > MAX_LOGO_DIM_PX || raw.height > MAX_LOGO_DIM_PX) {
                val ratio = minOf(MAX_LOGO_DIM_PX.toFloat() / raw.width, MAX_LOGO_DIM_PX.toFloat() / raw.height)
                val targetW = (raw.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (raw.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            } else {
                raw
            }
            val stream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 95, stream)
            val bytes = stream.toByteArray()
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/png;base64,$encoded"
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val DEFAULT_COMPANY_NAME = "شركة المغز للتجارة"
        private const val MAX_LOGO_DIM_PX = 360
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
        private const val KEY_LOGO_MANUALLY_REMOVED = "logo_manually_removed"
    }
}
