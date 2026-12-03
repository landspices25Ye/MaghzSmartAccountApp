package com.example

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupFormat
import com.example.data.backup.LocalDatabaseBackupManager
import com.example.data.local.AppDatabase
import com.example.data.model.AiChatMessageEntity
import com.example.data.repository.AccountingRepository
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiSessionChatUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        context.getDatabasePath("smart_accountant.db").delete()
        context.getDatabasePath("migration_v8_test.db").delete()
        LocalDatabaseBackupManager.getBackupsDirectory(context).listFiles()?.forEach { it.delete() }

        database = AppDatabase.getInstance(context)
        repository = AccountingRepository(database)
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndResetInstance()
        context.getDatabasePath("migration_v8_test.db").delete()
    }

    @Test
    fun migration8To9_migratesLegacyChatMessagesIntoLegacyDefaultSession() {
        val dbFile = context.getDatabasePath("migration_v8_test.db")
        dbFile.parentFile?.mkdirs()

        val sqliteDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqliteDb.execSQL(
            """
            CREATE TABLE `ai_chat_messages` (
                `id` TEXT NOT NULL,
                `text` TEXT NOT NULL,
                `isUser` INTEGER NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `isSuccess` INTEGER NOT NULL,
                `actionType` TEXT,
                `relatedTransactionId` INTEGER,
                `learnedMemoryText` TEXT,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        sqliteDb.execSQL(
            "INSERT INTO `ai_chat_messages` VALUES ('m1', 'مرحباً بك', 0, 1000, 1, NULL, NULL, NULL)"
        )
        sqliteDb.execSQL(
            "INSERT INTO `ai_chat_messages` VALUES ('m2', 'تقرير مبيعات شهر أكتوبر بالتفصيل', 1, 2000, 1, 'QUERY', NULL, NULL)"
        )
        sqliteDb.execSQL(
            "INSERT INTO `ai_chat_messages` VALUES ('m3', 'إليك ملخص المبيعات للشهر', 0, 3000, 1, 'QUERY', NULL, NULL)"
        )
        sqliteDb.version = 8
        sqliteDb.close()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {}
                })
                .build()
        )
        // Run MIGRATION_8_9 directly on writable SupportSQLiteDatabase
        val supportDb = helper.writableDatabase
        AppDatabase.MIGRATION_8_9.migrate(supportDb)

        supportDb.query("SELECT id, title, lastMessagePreview, messageCount, createdAt, updatedAt, isPinned FROM ai_chat_sessions").use { cursor ->
            assertTrue("Expected migrated legacy_default session", cursor.moveToFirst())
            assertEquals("legacy_default", cursor.getString(0))
            assertEquals("تقرير مبيعات شهر أكتوبر بالتفصيل", cursor.getString(1))
            assertEquals("إليك ملخص المبيعات للشهر", cursor.getString(2))
            assertEquals(3, cursor.getInt(3))
            assertEquals(1000L, cursor.getLong(4))
            assertEquals(3000L, cursor.getLong(5))
            assertEquals(0, cursor.getInt(6))
        }

        supportDb.query("SELECT COUNT(*) FROM ai_chat_messages WHERE sessionId = 'legacy_default'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(3, cursor.getInt(0))
        }
        helper.close()
    }

    @Test
    fun repositoryMultiSessionLifecycle_isolatesMessagesAutoTitlesPinsRenamesAndDeletes() = runBlocking(Dispatchers.IO) {
        val sessionA = repository.createChatSession()
        val sessionB = repository.createChatSession()
        assertNotEquals(sessionA.id, sessionB.id)
        assertEquals("محادثة جديدة", sessionA.title)

        repository.saveAiChatMessage(
            AiChatMessageEntity(
                sessionId = sessionA.id,
                text = "🎙️ تحليل أرصدة الصناديق والمصروفات",
                isUser = true,
                timestamp = 5000L
            )
        )
        repository.saveAiChatMessage(
            AiChatMessageEntity(
                sessionId = sessionA.id,
                text = "تم تجهيز تقرير الصناديق",
                isUser = false,
                timestamp = 6000L
            )
        )
        repository.saveAiChatMessage(
            AiChatMessageEntity(
                sessionId = sessionB.id,
                text = "جرد مخزون القهوة والهيل",
                isUser = true,
                timestamp = 7000L
            )
        )

        val msgsA = repository.getMessagesForSessionFlow(sessionA.id).first()
        val msgsB = repository.getMessagesForSessionFlow(sessionB.id).first()
        assertEquals(3, msgsA.size) // welcome + 2 messages
        assertEquals(2, msgsB.size) // welcome + 1 message
        assertTrue(msgsA.none { it.text.contains("جرد مخزون") })
        assertTrue(msgsB.none { it.text.contains("الصناديق") })

        val updatedA = repository.getChatSessionById(sessionA.id)
        assertNotNull(updatedA)
        assertEquals("تحليل أرصدة الصناديق والمصروفات", updatedA!!.title)
        assertEquals(3, updatedA.messageCount)
        assertEquals("تم تجهيز تقرير الصناديق", updatedA.lastMessagePreview)

        // Pin & Rename session A
        repository.togglePinChatSession(sessionA.id)
        repository.renameChatSession(sessionA.id, "مراجعة الصناديق")
        val pinnedRenamedA = repository.getChatSessionById(sessionA.id)!!
        assertTrue(pinnedRenamedA.isPinned)
        assertEquals("مراجعة الصناديق", pinnedRenamedA.title)

        // Ordered sessions should put pinned sessionA first even though sessionB has newer updatedAt
        val allSessions = repository.getAllChatSessionsList()
        assertEquals(sessionA.id, allSessions.first().id)

        // Delete session B cleanly removes its messages while keeping session A intact
        repository.deleteChatSession(sessionB.id)
        assertEquals(0, repository.getMessagesForSessionFlow(sessionB.id).first().size)
        assertEquals(3, repository.getMessagesForSessionFlow(sessionA.id).first().size)
    }

    @Test
    fun viewModel_newChatSwitchAndDeleteActiveSession_switchesCleanly() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = AccountingViewModel(app)

        suspend fun awaitIdleUntil(timeoutMs: Long = 10_000, predicate: suspend () -> Boolean) {
            withTimeout(timeoutMs) {
                while (!predicate()) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    kotlinx.coroutines.delay(25)
                }
            }
        }

        awaitIdleUntil { viewModel.activeChatSessionId.value.isNotBlank() }
        val firstId = viewModel.activeChatSessionId.value
        assertTrue(firstId.isNotBlank())

        viewModel.startNewChatSession()
        awaitIdleUntil { viewModel.activeChatSessionId.value.let { it.isNotBlank() && it != firstId } }
        val secondId = viewModel.activeChatSessionId.value
        assertNotEquals(firstId, secondId)
        assertEquals(secondId, viewModel.activeChatSessionId.value)

        viewModel.switchChatSession(firstId)
        awaitIdleUntil { viewModel.activeChatSessionId.value == firstId }
        assertEquals(firstId, viewModel.activeChatSessionId.value)

        viewModel.renameChatSession(firstId, "محادثة الفواتير")
        var sessionsAfterRename: List<com.example.data.model.AiChatSessionEntity> = emptyList()
        awaitIdleUntil {
            sessionsAfterRename = repository.getAllChatSessionsList()
            sessionsAfterRename.any { it.id == firstId && it.title == "محادثة الفواتير" }
        }
        assertTrue(sessionsAfterRename.any { it.id == firstId && it.title == "محادثة الفواتير" })

        viewModel.deleteChatSession(firstId)
        awaitIdleUntil { viewModel.activeChatSessionId.value.let { it.isNotBlank() && it != firstId } }
        val fallbackId = viewModel.activeChatSessionId.value
        assertNotEquals(firstId, fallbackId)
        assertFalse(fallbackId.isBlank())
    }

    @Test
    fun backupRestore_jsonAndEncryptedRoomDb_preservesMultipleChatSessionsAndMessages() = runBlocking(Dispatchers.IO) {
        repository.ensureDefaultCashBox()
        repository.ensureDefaultWarehouse()
        repository.ensureDefaultCurrencies()
        repository.ensureDefaultExpenseCategories()

        val s1 = repository.createChatSession(title = "جلسة المبيعات")
        val s2 = repository.createChatSession(title = "جلسة المخزون")
        repository.saveAiChatMessage(
            AiChatMessageEntity(sessionId = s1.id, text = "كم إجمالي مبيعات اليوم؟", isUser = true, timestamp = 10000L)
        )
        repository.saveAiChatMessage(
            AiChatMessageEntity(sessionId = s2.id, text = "ما هي الأصناف الناقصة؟", isUser = true, timestamp = 11000L)
        )
        repository.togglePinChatSession(s1.id)

        // JSON backup round-trip
        val jsonBackup = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = false,
            format = BackupFormat.JSON,
            encrypt = false,
            passphrase = null
        )
        assertTrue(jsonBackup.file.exists())

        // Encrypted ROOM_DB backup round-trip
        val dbBackup = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = false,
            format = BackupFormat.ROOM_DB,
            encrypt = true,
            passphrase = "ChatBackupPass#1"
        )
        assertTrue(dbBackup.file.exists())

        // Wipe sessions and verify restore from JSON brings both sessions & per-session messages back
        repository.deleteChatSession(s1.id)
        repository.deleteChatSession(s2.id)
        assertEquals(0, repository.getAllChatSessionsList().size)

        val jsonRestore = LocalDatabaseBackupManager.restoreBackup(
            context = context,
            repository = repository,
            backupFile = jsonBackup.file,
            passphrase = null
        )
        assertTrue("JSON restore failed: ${jsonRestore.exceptionOrNull()?.message}", jsonRestore.isSuccess)
        val restoredSessions = repository.getAllChatSessionsList()
        assertEquals(2, restoredSessions.size)
        val restoredS1 = restoredSessions.first { it.id == s1.id }
        assertTrue(restoredS1.isPinned)
        assertEquals(2, repository.getMessagesForSessionFlow(s1.id).first().size)
        assertEquals(2, repository.getMessagesForSessionFlow(s2.id).first().size)

        // Delete again and restore from Encrypted ROOM_DB
        repository.deleteChatSession(s1.id)
        repository.deleteChatSession(s2.id)
        val dbRestore = LocalDatabaseBackupManager.restoreBackup(
            context = context,
            repository = repository,
            backupFile = dbBackup.file,
            passphrase = "ChatBackupPass#1"
        )
        assertTrue("ROOM_DB restore failed: ${dbRestore.exceptionOrNull()?.message}", dbRestore.isSuccess)
        assertEquals(2, repository.getAllChatSessionsList().size)
        assertEquals(2, repository.getMessagesForSessionFlow(s1.id).first().size)
        assertEquals(2, repository.getMessagesForSessionFlow(s2.id).first().size)
    }
}
