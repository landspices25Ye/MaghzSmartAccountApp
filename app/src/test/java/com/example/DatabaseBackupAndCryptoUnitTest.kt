package com.example

import android.app.AlarmManager
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupDecryptionException
import com.example.data.backup.BackupFormat
import com.example.data.backup.BackupScheduleConfig
import com.example.data.backup.BackupScheduleInterval
import com.example.data.backup.BackupScheduler
import com.example.data.backup.LocalDatabaseBackupManager
import com.example.data.local.AppDatabase
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseBackupAndCryptoUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        context.getDatabasePath("smart_accountant.db").delete()
        LocalDatabaseBackupManager.getBackupsDirectory(context).listFiles()?.forEach { it.delete() }
        BackupCryptoManager.clearSavedPassphrase(context)
        BackupCryptoManager.setEncryptionEnabled(context, false)

        database = AppDatabase.getInstance(context)
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun aesGcmEncryption_roundTripAndWrongPasswordRejection() {
        val samplePayload = "SQLite format 3\u0000_SAMPLE_ROOM_DATABASE_BYTES_123456".toByteArray(Charsets.UTF_8)
        val encrypted1 = BackupCryptoManager.encrypt(
            plainBytes = samplePayload,
            passphrase = "StrongPassword#2026",
            format = BackupFormat.ROOM_DB,
            isAuto = false,
            isScheduled = true,
            timestamp = 1760000000000L,
            transactionCount = 12,
            cashBoxCount = 2,
            partyCount = 5
        )
        val encrypted2 = BackupCryptoManager.encrypt(
            plainBytes = samplePayload,
            passphrase = "StrongPassword#2026",
            format = BackupFormat.ROOM_DB,
            isAuto = false,
            isScheduled = true,
            timestamp = 1760000000000L,
            transactionCount = 12,
            cashBoxCount = 2,
            partyCount = 5
        )

        assertTrue(BackupCryptoManager.isEncrypted(encrypted1))
        assertFalse(encrypted1.contentEquals(encrypted2)) // Unique random salt + IV each run

        val header = BackupCryptoManager.inspectHeader(encrypted1)
        assertNotNull(header)
        assertEquals(BackupFormat.ROOM_DB, header!!.format)
        assertEquals(12, header.transactionCount)
        assertEquals(2, header.cashBoxCount)
        assertEquals(5, header.partyCount)
        assertTrue(header.isScheduled)

        val decrypted = BackupCryptoManager.decrypt(encrypted1, "StrongPassword#2026")
        assertArrayEquals(samplePayload, decrypted.plainBytes)

        var rejected = false
        try {
            BackupCryptoManager.decrypt(encrypted1, "WrongPassword!")
        } catch (_: BackupDecryptionException) {
            rejected = true
        }
        assertTrue("Wrong passphrase must fail GCM authentication", rejected)
    }

    @Test
    fun encryptedRoomDbBackup_fullRoundTripRestoreAndListing() = runBlocking(Dispatchers.IO) {
        val defaultBox = repository.ensureDefaultCashBox()
        repository.ensureDefaultWarehouse()
        repository.ensureDefaultCurrencies()
        repository.ensureDefaultExpenseCategories()

        val customerId = database.partyDao().insert(
            Party(name = "شركة النخبة", type = PartyType.CUSTOMER, balance = 0.0)
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.INCOME,
                amount = 2500.0,
                cashBoxId = defaultBox.id,
                category = "مبيعات",
                description = "دفعة اختبار النسخ المشفر"
            )
        )
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.CUSTOMER_NEW_DEBIT,
                amount = 900.0,
                cashBoxId = defaultBox.id,
                partyId = customerId,
                category = "مبيعات آجلة",
                description = "فاتورة آجلة قبل النسخ"
            )
        )

        BackupCryptoManager.savePassphrase(context, "VaultSecret#99")
        val saved = BackupCryptoManager.getSavedPassphrase(context)
        assertEquals("VaultSecret#99", saved)

        val info = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = false,
            format = BackupFormat.ROOM_DB,
            encrypt = true,
            passphrase = "VaultSecret#99",
            isScheduled = false
        )

        assertTrue(info.file.exists())
        assertTrue(info.filename.endsWith(".db.enc"))
        assertTrue(info.isEncrypted)
        assertEquals(BackupFormat.ROOM_DB, info.format)
        assertTrue(LocalDatabaseBackupManager.isBackupFileEncrypted(info.file))
        assertEquals(2, info.transactionCount)

        // Mutate database after backup: add a 3rd transaction
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.EXPENSE,
                amount = 300.0,
                cashBoxId = defaultBox.id,
                category = "نثرية",
                description = "عملية بعد النسخ"
            )
        )
        assertEquals(3, repository.getAllTransactionsList().size)

        // Listing should inspect header cleanly without needing passphrase
        val listed = LocalDatabaseBackupManager.listAvailableBackups(context)
        assertEquals(1, listed.size)
        assertTrue(listed.first().isEncrypted)
        assertEquals(BackupFormat.ROOM_DB, listed.first().format)
        assertEquals(2, listed.first().transactionCount)

        // Wrong password restore must fail cleanly
        val failResult = LocalDatabaseBackupManager.restoreBackup(
            context = context,
            repository = repository,
            backupFile = info.file,
            passphrase = "IncorrectPassword"
        )
        assertTrue(failResult.isFailure)
        assertEquals(3, repository.getAllTransactionsList().size)

        // Correct password restores exact Room snapshot atomically
        val successResult = LocalDatabaseBackupManager.restoreBackup(
            context = context,
            repository = repository,
            backupFile = info.file,
            passphrase = "VaultSecret#99"
        )
        assertTrue("Expected restore success but got ${successResult.exceptionOrNull()?.message}", successResult.isSuccess)
        val restoredTxs = repository.getAllTransactionsList()
        assertEquals(2, restoredTxs.size)
        assertTrue(restoredTxs.any { it.description == "دفعة اختبار النسخ المشفر" })
    }

    @Test
    fun plainRoomDbBackup_walCheckpointAndDeviceUriExport() = runBlocking(Dispatchers.IO) {
        val defaultBox = repository.ensureDefaultCashBox()
        repository.ensureDefaultWarehouse()
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.INCOME,
                amount = 1200.0,
                cashBoxId = defaultBox.id,
                category = "إيراد",
                description = "عملية لاختبار قاعدة Room غير مشفرة"
            )
        )

        val plainDbInfo = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = false,
            format = BackupFormat.ROOM_DB,
            encrypt = false,
            passphrase = null,
            isScheduled = false
        )

        assertTrue(plainDbInfo.file.exists())
        assertTrue(plainDbInfo.filename.endsWith(".db"))
        assertFalse(plainDbInfo.isEncrypted)
        assertTrue(LocalDatabaseBackupManager.isSqliteBytes(plainDbInfo.file.readBytes()))

        // Export encrypted copy to external storage URI (ContentResolver)
        val deviceDestFile = File(context.cacheDir, "device_storage_export.db.enc")
        val targetUri = Uri.fromFile(deviceDestFile)
        val exportRes = LocalDatabaseBackupManager.createAndExportBackupToUri(
            context = context,
            repository = repository,
            targetUri = targetUri,
            format = BackupFormat.ROOM_DB,
            encrypt = true,
            passphrase = "ExternalUriKey#1"
        )
        assertTrue(exportRes.isSuccess)
        assertTrue(deviceDestFile.exists())
        assertTrue(BackupCryptoManager.isEncryptedFile(deviceDestFile))

        // Verify URI inspection + restore
        assertTrue(LocalDatabaseBackupManager.isBackupUriEncrypted(context, targetUri))
        val restoreRes = LocalDatabaseBackupManager.restoreBackupFromUri(
            context = context,
            repository = repository,
            uri = targetUri,
            passphrase = "ExternalUriKey#1"
        )
        assertTrue(restoreRes.isSuccess)
    }

    @Test
    fun backupScheduler_nextTriggerCalculationAndScheduledExecution() = runBlocking(Dispatchers.IO) {
        val scheduler = BackupScheduler(context)

        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 21, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val baseMillis = baseCal.timeInMillis

        // 1. Daily at 14:30 when now is 10:00 -> same day 14:30
        val dailySameDay = scheduler.calculateNextTriggerMillis(
            interval = BackupScheduleInterval.DAILY,
            hour = 14,
            minute = 30,
            nowMillis = baseMillis
        )
        val dailyCal = Calendar.getInstance().apply { timeInMillis = dailySameDay }
        assertEquals(21, dailyCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(14, dailyCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, dailyCal.get(Calendar.MINUTE))

        // 2. Daily at 08:00 when now is 10:00 -> tomorrow 08:00
        val dailyNextDay = scheduler.calculateNextTriggerMillis(
            interval = BackupScheduleInterval.DAILY,
            hour = 8,
            minute = 0,
            nowMillis = baseMillis
        )
        val nextDayCal = Calendar.getInstance().apply { timeInMillis = dailyNextDay }
        assertEquals(22, nextDayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, nextDayCal.get(Calendar.HOUR_OF_DAY))

        // 3. Save & apply schedule -> verifies AlarmManager scheduled + config persisted
        BackupCryptoManager.savePassphrase(context, "SchedPass#2026")
        BackupCryptoManager.setEncryptionEnabled(context, true)
        val applied = scheduler.saveAndApplySchedule(
            BackupScheduleConfig(
                enabled = true,
                interval = BackupScheduleInterval.EVERY_12_HOURS,
                hour = 2,
                minute = 15,
                encryptDatabase = true,
                backupFormat = BackupFormat.ROOM_DB
            ),
            nowMillis = baseMillis
        )
        assertTrue(applied.enabled)
        assertTrue(applied.nextRunTimestamp > baseMillis)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)
        assertNotNull(shadowAlarmManager.nextScheduledAlarm)

        // 4. Execute scheduled backup directly and verify encrypted .db.enc file created & status updated
        repository.ensureDefaultCashBox()
        val execResult = scheduler.executeScheduledBackup(afterExecution = true)
        assertTrue("Scheduled backup execution should succeed", execResult.isSuccess)
        val createdInfo = execResult.getOrNull()!!
        assertTrue(createdInfo.isScheduled)
        assertTrue(createdInfo.isEncrypted)
        assertTrue(createdInfo.filename.startsWith("scheduled_backup_"))
        assertTrue(createdInfo.filename.endsWith(".db.enc"))

        val updatedConfig = scheduler.getScheduleConfig()
        assertTrue(updatedConfig.lastRunTimestamp > 0L)
        assertTrue(updatedConfig.lastRunSuccess)
        assertTrue(updatedConfig.nextRunTimestamp > System.currentTimeMillis())

        // 5. Cancel schedule cancels AlarmManager alarm
        scheduler.cancelSchedule()
        assertFalse(scheduler.getScheduleConfig().enabled)
    }
}
