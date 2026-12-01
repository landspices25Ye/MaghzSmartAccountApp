package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupDecryptionException
import com.example.data.backup.BackupFormat
import com.example.data.backup.DriveAccountHint
import com.example.data.backup.DriveSyncStatusMonitor
import com.example.data.backup.DriveSyncVisualState
import com.example.data.backup.DriveUploadMetadata
import com.example.data.backup.GoogleDriveAuthHelper
import com.example.data.backup.GoogleDriveBackupManager
import com.example.data.backup.GoogleDriveRestClient
import com.example.data.backup.LocalDatabaseBackupManager
import com.example.data.local.AppDatabase
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.repository.AccountingRepository
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleDriveBackupUnitTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AccountingRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AccountingRepository(database)
        context.getSharedPreferences("smart_accountant_gdrive_backup_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        DriveSyncStatusMonitor.resetForTesting(context)
    }

    @After
    fun teardown() {
        DriveSyncStatusMonitor.resetForTesting(context)
        database.close()
    }

    @Test
    fun configPersistence_saveToggleAndDisconnect_updatesPreferencesCleanly() = runBlocking {
        val initial = GoogleDriveBackupManager.getConfig(context)
        assertFalse(initial.isConnected)
        assertTrue(initial.autoUploadEnabled)
        assertTrue(initial.encryptCloudBackups)
        assertFalse(GoogleDriveBackupManager.isConnectedAndAutoSyncEnabled(context))

        GoogleDriveBackupManager.saveConnectedState(
            context = context,
            email = "accountant@example.com",
            name = "Smart User",
            folderId = "folder_123"
        )
        val connected = GoogleDriveBackupManager.getConfig(context)
        assertTrue(connected.isConnected)
        assertEquals("accountant@example.com", connected.accountEmail)
        assertEquals("Smart User", connected.accountName)
        assertEquals("folder_123", connected.folderId)
        assertTrue(GoogleDriveBackupManager.isConnectedAndAutoSyncEnabled(context))

        GoogleDriveBackupManager.setAutoUploadEnabled(context, false)
        assertFalse(GoogleDriveBackupManager.isConnectedAndAutoSyncEnabled(context))

        GoogleDriveBackupManager.setEncryptCloudBackups(context, false)
        assertFalse(GoogleDriveBackupManager.getConfig(context).encryptCloudBackups)

        GoogleDriveBackupManager.recordSyncOutcome(
            context = context,
            timestamp = 1732700000000L,
            success = true,
            message = "Synced test.json.enc",
            filename = "test.json.enc"
        )
        val synced = GoogleDriveBackupManager.getConfig(context)
        assertEquals(1732700000000L, synced.lastSyncTimestamp)
        assertTrue(synced.lastSyncSuccess)
        assertEquals("test.json.enc", synced.lastSyncedFilename)

        GoogleDriveBackupManager.disconnect(context)
        val cleared = GoogleDriveBackupManager.getConfig(context)
        assertFalse(cleared.isConnected)
        assertEquals("", cleared.accountEmail)
        assertEquals("", cleared.folderId)
        assertEquals("", cleared.lastSyncedFilename)
    }

    @Test
    fun restClient_fetchUserInfoAndFindOrCreateFolder_behavesAccurately() {
        var folderExists = false
        val capturedAuthHeaders = mutableListOf<String?>()

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedAuthHeaders.add(req.header("Authorization"))
                val url = req.url.toString()
                when {
                    url.contains("/about") -> jsonResponse(
                        req, 200,
                        JSONObject().put(
                            "user", JSONObject()
                                .put("displayName", "Amina Finance")
                                .put("emailAddress", "amina@company.example")
                        ).toString()
                    )
                    req.method == "GET" && url.contains("/files") && url.contains("folder") -> {
                        val files = JSONArray()
                        if (folderExists) {
                            files.put(JSONObject().put("id", "existing_folder_9").put("name", GoogleDriveRestClient.BACKUP_FOLDER_NAME))
                        }
                        jsonResponse(req, 200, JSONObject().put("files", files).toString())
                    }
                    req.method == "POST" && url.endsWith("/files?fields=id,name") -> {
                        folderExists = true
                        jsonResponse(
                            req, 200,
                            JSONObject().put("id", "created_folder_42").put("name", GoogleDriveRestClient.BACKUP_FOLDER_NAME).toString()
                        )
                    }
                    else -> jsonResponse(req, 404, "{}")
                }
            })
            .build()

        val restClient = GoogleDriveRestClient(httpClient = client)

        val userRes = restClient.fetchUserInfo("tok_abc")
        assertTrue(userRes.isSuccess)
        assertEquals("Amina Finance" to "amina@company.example", userRes.getOrThrow())

        val createdFolder = restClient.findOrCreateBackupFolder("tok_abc")
        assertTrue(createdFolder.isSuccess)
        assertEquals("created_folder_42", createdFolder.getOrThrow())

        // Second lookup finds the existing folder without issuing a POST create
        folderExists = true
        val foundFolder = restClient.findOrCreateBackupFolder("tok_abc")
        assertTrue(foundFolder.isSuccess)
        assertEquals("existing_folder_9", foundFolder.getOrThrow())

        assertTrue(capturedAuthHeaders.all { it == "Bearer tok_abc" })
    }

    @Test
    fun restClient_uploadListDownloadDeleteAndRoundTripEncryptedRestore_worksEndToEnd() = runBlocking {
        // Seed accounting records into Room
        repository.ensureDefaultCurrencies()
        val box = repository.ensureDefaultCashBox()
        repository.recordTransaction(
            TransactionRecord(
                type = TransactionType.INCOME,
                amount = 1250.0,
                description = "Drive Cloud Test Receipt",
                referenceNumber = "RV-2026-88",
                cashBoxId = box.id,
                timestamp = 1732700000000L
            )
        )

        val plainBackup = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = false,
            format = BackupFormat.JSON,
            encrypt = false,
            passphrase = null
        )
        val rawPlainBytes = plainBackup.file.readBytes()
        val passphrase = "StrongDrivePassword!2026"
        val encryptedBytes = BackupCryptoManager.encrypt(
            plainBytes = rawPlainBytes,
            passphrase = passphrase,
            format = BackupFormat.JSON,
            isAuto = false,
            isScheduled = false,
            timestamp = plainBackup.timestamp,
            transactionCount = plainBackup.transactionCount,
            cashBoxCount = plainBackup.cashBoxCount,
            partyCount = plainBackup.partyCount
        )
        assertTrue(BackupCryptoManager.isEncrypted(encryptedBytes))

        var storedBytes: ByteArray? = null
        var capturedRequestText = ""
        val deletedIds = mutableListOf<String>()

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    req.method == "POST" && url.contains("uploadType=multipart") -> {
                        val buf = Buffer()
                        req.body?.writeTo(buf)
                        capturedRequestText = buf.readUtf8()
                        storedBytes = encryptedBytes
                        jsonResponse(
                            req, 200,
                            JSONObject()
                                .put("id", "cloud_file_77")
                                .put("name", "manual_backup_test.json.enc")
                                .put("size", encryptedBytes.size.toString())
                                .put("appProperties", JSONObject()
                                    .put("format", "JSON")
                                    .put("isEncrypted", "true")
                                    .put("isAuto", "false")
                                    .put("isScheduled", "false")
                                    .put("timestamp", plainBackup.timestamp.toString())
                                    .put("txCount", "1")
                                    .put("boxCount", "1")
                                    .put("partyCount", "0"))
                                .toString()
                        )
                    }
                    req.method == "GET" && url.contains("/files?q=") -> {
                        val files = JSONArray()
                            .put(JSONObject().put("id", "ignored_txt").put("name", "notes.txt").put("size", "10"))
                            .put(JSONObject()
                                .put("id", "cloud_older")
                                .put("name", "auto_backup_old.db.enc")
                                .put("size", "200")
                                .put("appProperties", JSONObject().put("timestamp", "1700000000000").put("isEncrypted", "true").put("isAuto", "true")))
                            .put(JSONObject()
                                .put("id", "cloud_file_77")
                                .put("name", "manual_backup_test.json.enc")
                                .put("size", encryptedBytes.size.toString())
                                .put("appProperties", JSONObject()
                                    .put("format", "JSON")
                                    .put("isEncrypted", "true")
                                    .put("timestamp", plainBackup.timestamp.toString())
                                    .put("txCount", "1")))
                        jsonResponse(req, 200, JSONObject().put("files", files).toString())
                    }
                    req.method == "GET" && url.contains("alt=media") -> {
                        val payload = storedBytes ?: ByteArray(0)
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                            .build()
                    }
                    req.method == "DELETE" && url.contains("/files/cloud_file_77") -> {
                        deletedIds.add("cloud_file_77")
                        jsonResponse(req, 204, "")
                    }
                    else -> jsonResponse(req, 500, "Unexpected request: ${req.method} $url")
                }
            })
            .build()

        val restClient = GoogleDriveRestClient(httpClient = client)

        val uploadRes = restClient.uploadBackupBytes(
            accessToken = "tok_live",
            folderId = "folder_99",
            filename = "manual_backup_test.json.enc",
            bytes = encryptedBytes,
            metadata = DriveUploadMetadata(
                format = BackupFormat.JSON,
                isEncrypted = true,
                isAuto = false,
                isScheduled = false,
                timestamp = plainBackup.timestamp,
                transactionCount = 1,
                cashBoxCount = 1,
                partyCount = 0
            )
        )
        assertTrue(uploadRes.isSuccess)
        assertTrue(capturedRequestText.contains("folder_99"))
        assertTrue(capturedRequestText.contains("\"isEncrypted\":\"true\""))
        assertEquals("cloud_file_77", uploadRes.getOrThrow().fileId)

        val listRes = restClient.listBackupFiles("tok_live", "folder_99")
        assertTrue(listRes.isSuccess)
        val items = listRes.getOrThrow()
        // Filters out notes.txt and sorts newest first
        assertEquals(2, items.size)
        assertEquals("cloud_file_77", items[0].fileId)
        assertEquals("cloud_older", items[1].fileId)
        assertTrue(items[0].isEncrypted)

        val downloadedRes = restClient.downloadBackupBytes("tok_live", "cloud_file_77")
        assertTrue(downloadedRes.isSuccess)
        val downloadedBytes = downloadedRes.getOrThrow()
        assertArrayEquals(encryptedBytes, downloadedBytes)

        // Wipe database and verify wrong passphrase is rejected before restoring with the real passphrase
        database.clearAllTables()
        assertEquals(0, database.transactionDao().getAllTransactionsList().size)

        var rejectedWrongPassphrase = false
        try {
            LocalDatabaseBackupManager.restoreFromRawBytes(
                context = context,
                repository = repository,
                rawBytes = downloadedBytes,
                passphrase = "WrongPassword999"
            )
        } catch (_: BackupDecryptionException) {
            rejectedWrongPassphrase = true
        }
        assertTrue(rejectedWrongPassphrase)

        val restoreRes = LocalDatabaseBackupManager.restoreFromRawBytes(
            context = context,
            repository = repository,
            rawBytes = downloadedBytes,
            passphrase = passphrase
        )
        assertTrue(restoreRes.isSuccess)
        val restoredTxs = database.transactionDao().getAllTransactionsList()
        assertEquals(1, restoredTxs.size)
        assertEquals("RV-2026-88", restoredTxs.first().referenceNumber)
        assertEquals(1250.0, restoredTxs.first().amount, 0.01)

        val delRes = restClient.deleteFile("tok_live", "cloud_file_77")
        assertTrue(delRes.isSuccess)
        assertEquals(listOf("cloud_file_77"), deletedIds)
    }

    @Test
    fun authHelper_mapAuthException_mapsGmsCodesBilingually() {
        val devErrEn = GoogleDriveAuthHelper.mapAuthException(
            ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR)),
            isEnglish = true
        )
        assertTrue(devErrEn.isConfigurationError)
        assertEquals(CommonStatusCodes.DEVELOPER_ERROR, devErrEn.statusCode)
        assertTrue(devErrEn.message.contains("SHA-1"))

        val devErrAr = GoogleDriveAuthHelper.mapAuthException(
            ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR)),
            isEnglish = false
        )
        assertTrue(devErrAr.isConfigurationError)
        assertTrue(devErrAr.message.contains("SHA-1"))

        val netErr = GoogleDriveAuthHelper.mapAuthException(
            ApiException(Status(CommonStatusCodes.NETWORK_ERROR)),
            isEnglish = true
        )
        assertFalse(netErr.isConfigurationError)
        assertTrue(netErr.message.contains("Network"))

        val signInErr = GoogleDriveAuthHelper.mapAuthException(
            ApiException(Status(CommonStatusCodes.SIGN_IN_REQUIRED)),
            isEnglish = false
        )
        assertTrue(signInErr.message.contains("Google"))

        val canceledErr = GoogleDriveAuthHelper.mapAuthException(
            ApiException(Status(CommonStatusCodes.CANCELED)),
            isEnglish = true
        )
        assertEquals(CommonStatusCodes.CANCELED, canceledErr.statusCode)
        assertTrue(canceledErr.message.contains("access_denied"))

        val accessDeniedIntent = Intent().putExtra("error", "access_denied")
        val deniedResEn = GoogleDriveAuthHelper.extractAccessTokenFromResult(
            context = context,
            resultCode = Activity.RESULT_CANCELED,
            resultData = accessDeniedIntent,
            isEnglish = true
        )
        assertTrue(deniedResEn.isFailure)
        val deniedMsgEn = deniedResEn.exceptionOrNull()?.message.orEmpty()
        assertTrue(deniedMsgEn.contains("access_denied"))
        assertTrue(deniedMsgEn.contains("Test users"))
    }

    @Test
    fun restClient_parseGoogleApiError_extractsAccessNotConfiguredAndUnauthorized() {
        val restClient = GoogleDriveRestClient()

        val disabledJson = """
            {
              "error": {
                "code": 403,
                "message": "Google Drive API has not been used in project 988368693908 before or it is disabled.",
                "errors": [
                  {
                    "message": "Google Drive API has not been used in project 988368693908 before or it is disabled.",
                    "domain": "usageLimits",
                    "reason": "accessNotConfigured"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed403 = restClient.parseGoogleApiError(disabledJson, 403, "Drive folder lookup failed")
        assertTrue(parsed403.contains("accessNotConfigured"))
        assertTrue(parsed403.contains("403"))

        val parsed401 = restClient.parseGoogleApiError("{}", 401, "Drive list failed")
        assertTrue(parsed401.contains("401"))
        assertTrue(parsed401.contains("reconnect", ignoreCase = true))

        val hint = DriveAccountHint(email = "hint@example.com", displayName = "Hint Name")
        assertEquals("hint@example.com", hint.email)
        assertEquals("Hint Name", hint.displayName)
    }

    @Test
    fun syncStatusMonitor_tracksOnlineOfflineAndPendingRoomChanges() = runBlocking {
        // 1. Disconnected -> LOCAL_ONLY regardless of online/offline
        DriveSyncStatusMonitor.setOnlineOverrideForTesting(context, true)
        assertEquals(DriveSyncVisualState.LOCAL_ONLY, DriveSyncStatusMonitor.status.value.visualState)
        assertTrue(DriveSyncStatusMonitor.status.value.isOnline)

        DriveSyncStatusMonitor.setOnlineOverrideForTesting(context, false)
        assertEquals(DriveSyncVisualState.LOCAL_ONLY, DriveSyncStatusMonitor.status.value.visualState)
        assertFalse(DriveSyncStatusMonitor.status.value.isOnline)

        // 2. Connect Google Drive while offline -> OFFLINE_PAUSED
        GoogleDriveBackupManager.saveConnectedState(
            context = context,
            email = "sync@example.com",
            name = "Sync User",
            folderId = "folder_sync"
        )
        assertEquals(DriveSyncVisualState.OFFLINE_PAUSED, DriveSyncStatusMonitor.status.value.visualState)
        assertTrue(DriveSyncStatusMonitor.status.value.isDriveConnected)

        // 3. Create Room backup while offline -> syncBackupToDriveIfAutoEnabled queues PENDING_OFFLINE
        val offlineBackup = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = true,
            format = BackupFormat.JSON,
            encrypt = false
        )
        val offlineSyncRes = GoogleDriveBackupManager.syncBackupToDriveIfAutoEnabled(context, offlineBackup, isEnglish = true)
        assertTrue(offlineSyncRes != null && offlineSyncRes.isFailure)
        assertTrue(DriveSyncStatusMonitor.hasPendingSync(context))
        assertEquals(DriveSyncVisualState.PENDING_OFFLINE, DriveSyncStatusMonitor.status.value.visualState)

        // 4. Transitioning offline -> online triggers reconnectSignal
        val initialTick = DriveSyncStatusMonitor.reconnectSignal.value
        DriveSyncStatusMonitor.setOnlineOverrideForTesting(context, true)
        assertTrue(DriveSyncStatusMonitor.reconnectSignal.value > initialTick)
        assertTrue(DriveSyncStatusMonitor.status.value.isOnline)

        // 5. Syncing flag shows SYNCING; successful sync clears pending flag -> SYNCED
        DriveSyncStatusMonitor.setSyncing(context, true)
        assertEquals(DriveSyncVisualState.SYNCING, DriveSyncStatusMonitor.status.value.visualState)
        DriveSyncStatusMonitor.setSyncing(context, false)

        GoogleDriveBackupManager.recordSyncOutcome(
            context = context,
            timestamp = 1732700005000L,
            success = true,
            message = "Synced auto_backup.json",
            filename = "auto_backup.json"
        )
        assertFalse(DriveSyncStatusMonitor.hasPendingSync(context))
        assertEquals(DriveSyncVisualState.SYNCED, DriveSyncStatusMonitor.status.value.visualState)

        // 6. Error outcome while online & connected -> ERROR
        GoogleDriveBackupManager.recordSyncOutcome(
            context = context,
            timestamp = 1732700009000L,
            success = false,
            message = "HTTP 503"
        )
        assertEquals(DriveSyncVisualState.ERROR, DriveSyncStatusMonitor.status.value.visualState)
    }

    private fun jsonResponse(request: Request, code: Int, jsonBody: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()
    }
}
