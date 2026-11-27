package com.example.data.backup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.AppDatabase
import com.example.data.repository.AccountingRepository
import java.util.Calendar

class BackupScheduler(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    companion object {
        private const val PREFS_NAME = "backup_schedule_preferences"
        private const val KEY_ENABLED = "schedule_enabled"
        private const val KEY_INTERVAL = "schedule_interval"
        private const val KEY_HOUR = "schedule_hour"
        private const val KEY_MINUTE = "schedule_minute"
        private const val KEY_ENCRYPT = "schedule_encrypt_db"
        private const val KEY_FORMAT = "schedule_format"
        private const val KEY_LAST_RUN_TIME = "schedule_last_run_time"
        private const val KEY_LAST_RUN_SUCCESS = "schedule_last_run_success"
        private const val KEY_LAST_RUN_MESSAGE = "schedule_last_run_message"
        private const val KEY_NEXT_RUN_TIME = "schedule_next_run_time"

        const val REQUEST_CODE_SCHEDULED_BACKUP = 3001
    }

    fun getScheduleConfig(): BackupScheduleConfig {
        val intervalName = prefs.getString(KEY_INTERVAL, BackupScheduleInterval.DAILY.name)
        val interval = try {
            BackupScheduleInterval.valueOf(intervalName ?: BackupScheduleInterval.DAILY.name)
        } catch (_: Exception) {
            BackupScheduleInterval.DAILY
        }

        val formatName = prefs.getString(KEY_FORMAT, BackupFormat.ROOM_DB.name)
        val format = try {
            BackupFormat.valueOf(formatName ?: BackupFormat.ROOM_DB.name)
        } catch (_: Exception) {
            BackupFormat.ROOM_DB
        }

        return BackupScheduleConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            interval = interval,
            hour = prefs.getInt(KEY_HOUR, 2).coerceIn(0, 23),
            minute = prefs.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
            encryptDatabase = prefs.getBoolean(KEY_ENCRYPT, BackupCryptoManager.isEncryptionEnabled(context)),
            backupFormat = format,
            lastRunTimestamp = prefs.getLong(KEY_LAST_RUN_TIME, 0L),
            lastRunSuccess = prefs.getBoolean(KEY_LAST_RUN_SUCCESS, true),
            lastRunMessage = prefs.getString(KEY_LAST_RUN_MESSAGE, "") ?: "",
            nextRunTimestamp = prefs.getLong(KEY_NEXT_RUN_TIME, 0L)
        )
    }

    fun saveAndApplySchedule(
        config: BackupScheduleConfig,
        nowMillis: Long = System.currentTimeMillis()
    ): BackupScheduleConfig {
        val nextRun = if (config.enabled) {
            calculateNextTriggerMillis(
                interval = config.interval,
                hour = config.hour,
                minute = config.minute,
                nowMillis = nowMillis,
                afterExecution = false
            )
        } else {
            0L
        }

        val updated = config.copy(nextRunTimestamp = nextRun)
        prefs.edit()
            .putBoolean(KEY_ENABLED, updated.enabled)
            .putString(KEY_INTERVAL, updated.interval.name)
            .putInt(KEY_HOUR, updated.hour)
            .putInt(KEY_MINUTE, updated.minute)
            .putBoolean(KEY_ENCRYPT, updated.encryptDatabase)
            .putString(KEY_FORMAT, updated.backupFormat.name)
            .putLong(KEY_NEXT_RUN_TIME, updated.nextRunTimestamp)
            .apply()

        if (updated.enabled && nextRun > 0L) {
            scheduleAlarm(nextRun)
        } else {
            cancelAlarm()
        }
        return updated
    }

    fun rescheduleIfEnabled(
        nowMillis: Long = System.currentTimeMillis(),
        afterExecution: Boolean = false
    ): BackupScheduleConfig {
        val current = getScheduleConfig()
        if (!current.enabled) {
            cancelAlarm()
            return current
        }
        val nextRun = calculateNextTriggerMillis(
            interval = current.interval,
            hour = current.hour,
            minute = current.minute,
            nowMillis = nowMillis,
            afterExecution = afterExecution
        )
        prefs.edit().putLong(KEY_NEXT_RUN_TIME, nextRun).apply()
        scheduleAlarm(nextRun)
        return current.copy(nextRunTimestamp = nextRun)
    }

    fun cancelSchedule() {
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .putLong(KEY_NEXT_RUN_TIME, 0L)
            .apply()
        cancelAlarm()
    }

    fun calculateNextTriggerMillis(
        interval: BackupScheduleInterval,
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        afterExecution: Boolean = false
    ): Long {
        val minTarget = if (afterExecution) nowMillis + 60_000L else nowMillis
        val calendar = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        when (interval) {
            BackupScheduleInterval.EVERY_12_HOURS -> {
                while (calendar.timeInMillis <= minTarget) {
                    calendar.add(Calendar.HOUR_OF_DAY, 12)
                }
            }
            BackupScheduleInterval.DAILY -> {
                while (calendar.timeInMillis <= minTarget) {
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            BackupScheduleInterval.EVERY_3_DAYS -> {
                if (afterExecution || calendar.timeInMillis <= minTarget) {
                    if (calendar.timeInMillis <= minTarget) {
                        calendar.add(Calendar.DAY_OF_YEAR, 3)
                    } else if (afterExecution) {
                        calendar.add(Calendar.DAY_OF_YEAR, 3)
                    }
                    while (calendar.timeInMillis <= minTarget) {
                        calendar.add(Calendar.DAY_OF_YEAR, 3)
                    }
                }
            }
            BackupScheduleInterval.WEEKLY -> {
                if (afterExecution || calendar.timeInMillis <= minTarget) {
                    if (calendar.timeInMillis <= minTarget) {
                        calendar.add(Calendar.DAY_OF_YEAR, 7)
                    } else if (afterExecution) {
                        calendar.add(Calendar.DAY_OF_YEAR, 7)
                    }
                    while (calendar.timeInMillis <= minTarget) {
                        calendar.add(Calendar.DAY_OF_YEAR, 7)
                    }
                }
            }
        }
        return calendar.timeInMillis
    }

    suspend fun executeScheduledBackup(afterExecution: Boolean = true): Result<BackupFileInfo> {
        val config = getScheduleConfig()
        val now = System.currentTimeMillis()
        return try {
            val db = AppDatabase.getInstance(context)
            val repository = AccountingRepository(db)
            val shouldEncrypt = config.encryptDatabase || BackupCryptoManager.isEncryptionEnabled(context)
            val passphrase = BackupCryptoManager.getSavedPassphrase(context)

            if (shouldEncrypt && passphrase.isNullOrBlank()) {
                val errMsg = "فشل النسخ المجدول: لم يتم حفظ كلمة مرور لتشفير القاعدة"
                recordRunOutcome(now, success = false, message = errMsg)
                if (config.enabled) rescheduleIfEnabled(nowMillis = now, afterExecution = afterExecution)
                return Result.failure(IllegalStateException(errMsg))
            }

            val info = LocalDatabaseBackupManager.performBackup(
                context = context,
                repository = repository,
                isAuto = true,
                format = config.backupFormat,
                encrypt = shouldEncrypt,
                passphrase = passphrase,
                isScheduled = true
            )

            val driveSyncResult = try {
                GoogleDriveBackupManager.syncBackupToDriveIfAutoEnabled(context, info)
            } catch (_: Exception) {
                null
            }

            val encLabel = if (info.isEncrypted) " (مشفر AES-256)" else ""
            val driveLabel = when {
                driveSyncResult == null -> ""
                driveSyncResult.isSuccess -> " + Google Drive ☁️"
                else -> " (فشل رفع Drive)"
            }
            val msg = "تم حفظ ${info.filename}$encLabel$driveLabel"
            recordRunOutcome(now, success = true, message = msg)
            if (config.enabled) {
                rescheduleIfEnabled(nowMillis = now, afterExecution = afterExecution)
            }
            Result.success(info)
        } catch (e: Exception) {
            val errMsg = "تعذر تنفيذ النسخ المجدول: ${e.localizedMessage ?: "خطأ غير معروف"}"
            recordRunOutcome(now, success = false, message = errMsg)
            if (config.enabled) {
                rescheduleIfEnabled(nowMillis = now, afterExecution = afterExecution)
            }
            Result.failure(e)
        }
    }

    private fun recordRunOutcome(timestamp: Long, success: Boolean, message: String) {
        prefs.edit()
            .putLong(KEY_LAST_RUN_TIME, timestamp)
            .putBoolean(KEY_LAST_RUN_SUCCESS, success)
            .putString(KEY_LAST_RUN_MESSAGE, message)
            .apply()
    }

    private fun scheduleAlarm(triggerAtMillis: Long) {
        val pendingIntent = buildPendingIntent()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cancelAlarm() {
        try {
            alarmManager.cancel(buildPendingIntent())
        } catch (_: Exception) {
        }
    }

    private fun buildPendingIntent(): PendingIntent {
        val intent = Intent(context, ScheduledBackupReceiver::class.java).apply {
            action = ScheduledBackupReceiver.ACTION_RUN_SCHEDULED_BACKUP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_SCHEDULED_BACKUP,
            intent,
            flags
        )
    }
}
