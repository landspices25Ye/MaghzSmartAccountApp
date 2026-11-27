package com.example.data.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome()
    data class NeedsResolution(val pendingIntent: PendingIntent) : DriveAuthOutcome()
    data class Error(val message: String) : DriveAuthOutcome()
}

/**
 * Handles Google Drive OAuth authorization using Google Identity Services AuthorizationClient
 * with least-privilege `drive.file` scope.
 */
object GoogleDriveAuthHelper {

    const val DRIVE_FILE_SCOPE_URI = "https://www.googleapis.com/auth/drive.file"
    private val driveFileScope = Scope(DRIVE_FILE_SCOPE_URI)

    private val revokeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun authorize(context: Context): DriveAuthOutcome = suspendCancellableCoroutine { cont ->
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(driveFileScope))
                .build()

            Identity.getAuthorizationClient(context)
                .authorize(request)
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val token = result.accessToken
                    val pending = result.pendingIntent
                    when {
                        result.hasResolution() && pending != null -> {
                            cont.resume(DriveAuthOutcome.NeedsResolution(pending))
                        }
                        !token.isNullOrBlank() -> {
                            cont.resume(DriveAuthOutcome.Authorized(token))
                        }
                        else -> {
                            cont.resume(DriveAuthOutcome.Error("لم يتم استلام رمز وصول صالح من Google"))
                        }
                    }
                }
                .addOnFailureListener { exc ->
                    if (!cont.isActive) return@addOnFailureListener
                    cont.resume(
                        DriveAuthOutcome.Error(
                            exc.localizedMessage ?: "تعذر التفويض مع خدمات Google Play"
                        )
                    )
                }
        } catch (t: Throwable) {
            if (cont.isActive) {
                cont.resume(DriveAuthOutcome.Error(t.localizedMessage ?: "فشل تهيئة مصادقة Google"))
            }
        }
    }

    /**
     * Attempts silent authorization in background workers/schedulers without launching UI.
     */
    suspend fun authorizeSilentToken(context: Context): String? {
        return when (val outcome = authorize(context)) {
            is DriveAuthOutcome.Authorized -> outcome.accessToken
            else -> null
        }
    }

    fun extractAccessTokenFromResult(context: Context, resultData: Intent?): Result<String> {
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(resultData)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("لم يكتمل التفويض للوصول إلى Google Drive"))
            } else {
                Result.success(token)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Best-effort revocation of an active short-lived access token when disconnecting Drive.
     */
    suspend fun revokeTokenBestEffort(accessToken: String?) = withContext(Dispatchers.IO) {
        if (accessToken.isNullOrBlank()) return@withContext
        try {
            val body = FormBody.Builder()
                .add("token", accessToken)
                .build()
            val request = Request.Builder()
                .url("https://oauth2.googleapis.com/revoke")
                .post(body)
                .build()
            revokeClient.newCall(request).execute().use { }
        } catch (_: Exception) {
        }
    }
}
