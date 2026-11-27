package com.example.data.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduledBackupReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_RUN_SCHEDULED_BACKUP = "com.example.ACTION_RUN_SCHEDULED_BACKUP"
        private const val CHANNEL_ID = "scheduled_backups_channel"
        private const val NOTIFICATION_ID = 3001
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                BackupScheduler(context).rescheduleIfEnabled()
            }
            ACTION_RUN_SCHEDULED_BACKUP -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val scheduler = BackupScheduler(context)
                        val result = scheduler.executeScheduledBackup(afterExecution = true)
                        result.onSuccess { info ->
                            val encNote = if (info.isEncrypted) " (مشفرة AES-256)" else ""
                            val driveCfg = GoogleDriveBackupManager.getConfig(context)
                            val driveNote = if (driveCfg.isConnected && driveCfg.autoUploadEnabled && driveCfg.lastSyncSuccess) {
                                " + Google Drive"
                            } else {
                                ""
                            }
                            showStatusNotification(
                                context = context,
                                title = "تم النسخ الاحتياطي المجدول ✓",
                                message = "تم حفظ قاعدة البيانات محلياً$driveNote$encNote: ${info.filename}"
                            )
                        }.onFailure { err ->
                            showStatusNotification(
                                context = context,
                                title = "تنبيه النسخ الاحتياطي المجدول",
                                message = err.localizedMessage ?: "تعذر إنشاء النسخة المجدولة"
                            )
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun showStatusNotification(context: Context, title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "النسخ الاحتياطي المجدول",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "إشعارات حالة النسخ الاحتياطي المجدول لقاعدة البيانات"
                }
                notificationManager.createNotificationChannel(channel)
            }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, openAppIntent, flags)

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }
}
