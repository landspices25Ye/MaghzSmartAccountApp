package com.example.data.backup

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.model.AccountCategory
import com.example.data.model.AiChatMessageEntity
import com.example.data.model.AiChatSessionEntity
import com.example.data.model.AiMemoryFact
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InventoryMovement
import com.example.data.model.InventoryMovementType
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalLineItem
import com.example.data.model.MemoryCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.ReportTemplate
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.domain.DoubleEntryEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocalDatabaseBackupManager {

    private const val PREFS_NAME = "backup_preferences"
    private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
    private const val KEY_LAST_BACKUP_TIME = "last_backup_time"
    private const val KEY_LAST_BACKUP_TX_COUNT = "last_backup_tx_count"
    private const val MAX_AUTO_BACKUPS_RETENTION = 14
    private const val ROOM_DB_NAME = "smart_accountant.db"
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    private val fileDateFormatThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH) }
    private val fileDateFormat: SimpleDateFormat get() = fileDateFormatThreadLocal.get()!!

    fun getBackupsDirectory(context: Context): File {
        val dir = File(context.filesDir, "backups")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun isAutoBackupEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, true)
    }

    fun setAutoBackupEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled).apply()
    }

    fun getLastBackupTime(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LAST_BACKUP_TIME, 0L)
    }

    private fun setLastBackupMetadata(context: Context, time: Long, txCount: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_TIME, time)
            .putInt(KEY_LAST_BACKUP_TX_COUNT, txCount)
            .apply()
    }

    fun generateExportFilename(
        format: BackupFormat,
        isEncrypted: Boolean,
        isScheduled: Boolean = false
    ): String {
        val prefix = if (isScheduled) "SmartAccountant_Scheduled" else "SmartAccountant_Backup"
        val ts = fileDateFormat.format(Date())
        val encSuffix = if (isEncrypted) ".enc" else ""
        return "${prefix}_${ts}.${format.extension}${encSuffix}"
    }

    fun isSqliteBytes(bytes: ByteArray): Boolean {
        if (bytes.size < SQLITE_MAGIC.size) return false
        for (i in SQLITE_MAGIC.indices) {
            if (bytes[i] != SQLITE_MAGIC[i]) return false
        }
        return true
    }

    fun isBackupFileEncrypted(file: File): Boolean = BackupCryptoManager.isEncryptedFile(file)

    suspend fun isBackupUriEncrypted(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(16)
                val read = input.read(header)
                read >= 8 && BackupCryptoManager.isEncrypted(header.copyOf(read))
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks if an automatic backup is needed (e.g. interval passed or transaction count changed).
     */
    suspend fun checkAndTriggerAutoBackup(
        context: Context,
        repository: AccountingRepository
    ): BackupFileInfo? = withContext(Dispatchers.IO) {
        if (!isAutoBackupEnabled(context)) return@withContext null

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastTime = prefs.getLong(KEY_LAST_BACKUP_TIME, 0L)
        val lastTxCount = prefs.getInt(KEY_LAST_BACKUP_TX_COUNT, 0)
        val currentTime = System.currentTimeMillis()

        val currentTxList = repository.getAllTransactionsList()
        val currentTxCount = currentTxList.size

        // Criteria: 1) First time with data, 2) >= 12 hours since last backup, 3) >= 3 new transactions
        val twelveHoursMs = 12 * 60 * 60 * 1000L
        val needsBackup = (lastTime == 0L && currentTxCount > 0) ||
                (currentTime - lastTime > twelveHoursMs) ||
                (kotlin.math.abs(currentTxCount - lastTxCount) >= 3)

        if (needsBackup) {
            val format = BackupCryptoManager.getPreferredBackupFormat(context)
            val wantsEncryption = BackupCryptoManager.isEncryptionEnabled(context)
            val savedPass = BackupCryptoManager.getSavedPassphrase(context)
            val canEncrypt = wantsEncryption && !savedPass.isNullOrBlank()
            val backupInfo = performBackup(
                context = context,
                repository = repository,
                isAuto = true,
                format = format,
                encrypt = canEncrypt,
                passphrase = savedPass,
                isScheduled = false
            )
            try {
                GoogleDriveBackupManager.syncBackupToDriveIfAutoEnabled(context, backupInfo)
            } catch (_: Exception) {
            }
            return@withContext backupInfo
        } else if (GoogleDriveBackupManager.isConnectedAndAutoSyncEnabled(context) &&
            currentTxCount != lastTxCount &&
            !DriveSyncStatusMonitor.checkNetworkOnline(context)
        ) {
            DriveSyncStatusMonitor.markPendingSync(context, true)
        }
        null
    }

    /**
     * Backward-compatible overload using user's preferred format and encryption settings.
     */
    suspend fun performBackup(
        context: Context,
        repository: AccountingRepository,
        isAuto: Boolean = false
    ): BackupFileInfo {
        val format = BackupCryptoManager.getPreferredBackupFormat(context)
        val wantsEncryption = BackupCryptoManager.isEncryptionEnabled(context)
        val savedPass = BackupCryptoManager.getSavedPassphrase(context)
        val encryptNow = wantsEncryption && !savedPass.isNullOrBlank()
        return performBackup(
            context = context,
            repository = repository,
            isAuto = isAuto,
            format = format,
            encrypt = encryptNow,
            passphrase = savedPass,
            isScheduled = false
        )
    }

    /**
     * Creates a full backup of the Room database (.db or .json), optionally encrypted with AES-256-GCM
     * before persisting locally inside app vault.
     */
    suspend fun performBackup(
        context: Context,
        repository: AccountingRepository,
        isAuto: Boolean = false,
        format: BackupFormat = BackupFormat.ROOM_DB,
        encrypt: Boolean = false,
        passphrase: String? = null,
        isScheduled: Boolean = false
    ): BackupFileInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val prepared = prepareBackupBytes(
            context = context,
            repository = repository,
            format = format,
            encrypt = encrypt,
            passphrase = passphrase,
            isAuto = isAuto,
            isScheduled = isScheduled,
            timestamp = now
        )

        val dir = getBackupsDirectory(context)
        val prefix = when {
            isScheduled -> "scheduled_backup"
            isAuto -> "auto_backup"
            else -> "manual_backup"
        }
        val timestampStr = fileDateFormat.format(Date(now))
        val encExt = if (prepared.isEncrypted) ".enc" else ""
        val filename = "${prefix}_${timestampStr}.${format.extension}${encExt}"
        val file = File(dir, filename)

        FileOutputStream(file).use { out ->
            out.write(prepared.bytes)
            out.flush()
        }

        if (isAuto || isScheduled) {
            cleanOldAutoBackups(dir)
        }

        setLastBackupMetadata(context, now, prepared.txCount)
        if (GoogleDriveBackupManager.isConnectedAndAutoSyncEnabled(context) &&
            !DriveSyncStatusMonitor.checkNetworkOnline(context)
        ) {
            DriveSyncStatusMonitor.markPendingSync(context, true)
        } else {
            DriveSyncStatusMonitor.refresh(context)
        }

        BackupFileInfo(
            file = file,
            filename = filename,
            timestamp = now,
            sizeBytes = file.length(),
            isAuto = isAuto,
            transactionCount = prepared.txCount,
            cashBoxCount = prepared.boxCount,
            partyCount = prepared.partyCount,
            isEncrypted = prepared.isEncrypted,
            format = format,
            isScheduled = isScheduled
        )
    }

    /**
     * Creates a backup directly into a user-selected device storage URI (via SAF CreateDocument),
     * applying AES-256-GCM encryption BEFORE writing to device storage when enabled.
     */
    suspend fun createAndExportBackupToUri(
        context: Context,
        repository: AccountingRepository,
        targetUri: Uri,
        format: BackupFormat,
        encrypt: Boolean,
        passphrase: String?
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val now = System.currentTimeMillis()
            val prepared = prepareBackupBytes(
                context = context,
                repository = repository,
                format = format,
                encrypt = encrypt,
                passphrase = passphrase,
                isAuto = false,
                isScheduled = false,
                timestamp = now
            )
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(prepared.bytes)
                out.flush()
            } ?: return@withContext Result.failure(Exception("تعذر فتح مسار الحفظ المختار على الجهاز"))

            Result.success(prepared.bytes.size)
        } catch (e: Exception) {
            Result.failure(Exception("فشل حفظ النسخة في ذاكرة الجهاز: ${e.localizedMessage}"))
        }
    }

    /**
     * Copies an existing local backup file (.db, .db.enc, .json, .json.enc) to a device storage URI.
     */
    suspend fun exportExistingBackupToUri(
        context: Context,
        sourceFile: File,
        targetUri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            if (!sourceFile.exists()) {
                return@withContext Result.failure(Exception("ملف النسخة الاحتياطية غير موجود"))
            }
            val bytes = sourceFile.readBytes()
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return@withContext Result.failure(Exception("تعذر فتح مسار الحفظ المختار على الجهاز"))
            Result.success(bytes.size)
        } catch (e: Exception) {
            Result.failure(Exception("فشل تصدير الملف إلى ذاكرة الجهاز: ${e.localizedMessage}"))
        }
    }

    private data class PreparedBackupBytes(
        val bytes: ByteArray,
        val isEncrypted: Boolean,
        val txCount: Int,
        val boxCount: Int,
        val partyCount: Int
    )

    private suspend fun prepareBackupBytes(
        context: Context,
        repository: AccountingRepository,
        format: BackupFormat,
        encrypt: Boolean,
        passphrase: String?,
        isAuto: Boolean,
        isScheduled: Boolean,
        timestamp: Long
    ): PreparedBackupBytes {
        val boxes = repository.getAllCashBoxesList()
        val parties = repository.database.partyDao().getAllParties()
        val transactions = repository.getAllTransactionsList()

        val plainBytes: ByteArray = when (format) {
            BackupFormat.ROOM_DB -> checkpointAndReadRoomDatabaseBytes(context, repository.database)
            BackupFormat.JSON -> buildJsonSnapshotBytes(
                repository = repository,
                boxes = boxes,
                parties = parties,
                transactions = transactions,
                isAuto = isAuto,
                isScheduled = isScheduled,
                timestamp = timestamp
            )
        }

        val resolvedPassphrase = passphrase?.takeIf { it.isNotBlank() }
            ?: if (encrypt) BackupCryptoManager.getSavedPassphrase(context) else null

        if (encrypt && resolvedPassphrase.isNullOrBlank()) {
            throw IllegalStateException("تفعيل التشفير يتطلب تحديد كلمة مرور أولاً")
        }

        val finalBytes = if (encrypt) {
            BackupCryptoManager.encrypt(
                plainBytes = plainBytes,
                passphrase = resolvedPassphrase!!,
                format = format,
                isAuto = isAuto,
                isScheduled = isScheduled,
                timestamp = timestamp,
                transactionCount = transactions.size,
                cashBoxCount = boxes.size,
                partyCount = parties.size
            )
        } else {
            plainBytes
        }

        return PreparedBackupBytes(
            bytes = finalBytes,
            isEncrypted = encrypt,
            txCount = transactions.size,
            boxCount = boxes.size,
            partyCount = parties.size
        )
    }

    /**
     * Flushes all SQLite WAL frames into the primary Room .db file before reading it cleanly.
     */
    internal fun checkpointAndReadRoomDatabaseBytes(context: Context, db: AppDatabase): ByteArray {
        val writable = db.openHelper.writableDatabase
        writable.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
            cursor.moveToFirst()
        }
        val dbFile = context.getDatabasePath(ROOM_DB_NAME)
        if (!dbFile.exists() || dbFile.length() == 0L) {
            throw IllegalStateException("ملف قاعدة بيانات Room غير متاح على القرص")
        }
        val bytes = dbFile.readBytes()
        if (!isSqliteBytes(bytes)) {
            throw IllegalStateException("ملف قاعدة البيانات المقروء لا يحمل ترويسة SQLite صالحة")
        }
        return bytes
    }

    private suspend fun buildJsonSnapshotBytes(
        repository: AccountingRepository,
        boxes: List<CashBox>,
        parties: List<Party>,
        transactions: List<TransactionRecord>,
        isAuto: Boolean,
        isScheduled: Boolean,
        timestamp: Long
    ): ByteArray {
        val templates = repository.database.reportTemplateDao().getAllTemplates()
        val currencies = repository.getAllCurrenciesList()
        val categories = repository.getAllExpenseCategoriesList()
        val memories = repository.getAllAiMemoriesList()
        val chatSessions = repository.getAllChatSessionsList()
        val chatMessages = repository.getAllAiChatMessagesList()
        val warehouses = repository.getAllWarehousesList()
        val warehouseStocks = repository.getAllWarehouseStocksList()
        val products = repository.getAllProductsList()
        val invoices = repository.getAllInvoicesList()
        val invoiceLines = repository.getAllInvoiceLinesList()
        val inventoryMovements = repository.getAllMovementsList()

        val jsonRoot = JSONObject().apply {
            put("version", 5)
            put("appName", "SmartAccountant")
            put("timestamp", timestamp)
            put("backupType", when {
                isScheduled -> "SCHEDULED"
                isAuto -> "AUTO"
                else -> "MANUAL"
            })

            val boxesArray = JSONArray()
            boxes.forEach { b ->
                boxesArray.put(JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("balance", b.balance)
                    put("isDefault", b.isDefault)
                    put("note", b.note)
                    put("createdAt", b.createdAt)
                })
            }
            put("cashBoxes", boxesArray)

            val partiesArray = JSONArray()
            parties.forEach { p ->
                partiesArray.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("type", p.type.name)
                    put("phone", p.phone)
                    put("balance", p.balance)
                    put("notes", p.notes)
                    put("createdAt", p.createdAt)
                })
            }
            put("parties", partiesArray)

            val txArray = JSONArray()
            transactions.forEach { tx ->
                txArray.put(JSONObject().apply {
                    put("id", tx.id)
                    put("type", tx.type.name)
                    put("amount", tx.amount)
                    put("cashBoxId", tx.cashBoxId ?: JSONObject.NULL)
                    put("targetCashBoxId", tx.targetCashBoxId ?: JSONObject.NULL)
                    put("partyId", tx.partyId ?: JSONObject.NULL)
                    put("category", tx.category)
                    put("currency", tx.currency)
                    put("description", tx.description)
                    put("referenceNumber", tx.referenceNumber)
                    put("timestamp", tx.timestamp)
                    put("isAiGenerated", tx.isAiGenerated)
                    put("invoiceId", tx.invoiceId ?: JSONObject.NULL)
                })
            }
            put("transactions", txArray)

            val tplArray = JSONArray()
            templates.forEach { t ->
                tplArray.put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("datePreset", t.datePreset)
                    put("accountScope", t.accountScope)
                    put("transactionTypes", t.transactionTypes)
                    put("createdAt", t.createdAt)
                })
            }
            put("reportTemplates", tplArray)

            val currArray = JSONArray()
            currencies.forEach { c ->
                currArray.put(JSONObject().apply {
                    put("id", c.id)
                    put("code", c.code)
                    put("name", c.name)
                    put("symbol", c.symbol)
                    put("isDefault", c.isDefault)
                    put("exchangeRate", c.exchangeRate)
                    put("createdAt", c.createdAt)
                })
            }
            put("currencies", currArray)

            val catArray = JSONArray()
            categories.forEach { cat ->
                catArray.put(JSONObject().apply {
                    put("id", cat.id)
                    put("name", cat.name)
                    put("iconTag", cat.iconTag)
                    put("note", cat.note)
                    put("isDefault", cat.isDefault)
                    put("createdAt", cat.createdAt)
                })
            }
            put("expenseCategories", catArray)

            val memArray = JSONArray()
            memories.forEach { m ->
                memArray.put(JSONObject().apply {
                    put("id", m.id)
                    put("category", m.category.name)
                    put("key", m.key)
                    put("fact", m.fact)
                    put("timestamp", m.timestamp)
                    put("isAutoLearned", m.isAutoLearned)
                    put("isActive", m.isActive)
                })
            }
            put("aiMemories", memArray)

            val sessionArray = JSONArray()
            chatSessions.forEach { s ->
                sessionArray.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("lastMessagePreview", s.lastMessagePreview)
                    put("messageCount", s.messageCount)
                    put("createdAt", s.createdAt)
                    put("updatedAt", s.updatedAt)
                    put("isPinned", s.isPinned)
                })
            }
            put("aiChatSessions", sessionArray)

            val chatArray = JSONArray()
            chatMessages.forEach { msg ->
                chatArray.put(JSONObject().apply {
                    put("id", msg.id)
                    put("sessionId", msg.sessionId)
                    put("text", msg.text)
                    put("isUser", msg.isUser)
                    put("timestamp", msg.timestamp)
                    put("isSuccess", msg.isSuccess)
                    put("actionType", msg.actionType ?: JSONObject.NULL)
                    put("relatedTransactionId", msg.relatedTransactionId ?: JSONObject.NULL)
                    put("learnedMemoryText", msg.learnedMemoryText ?: JSONObject.NULL)
                })
            }
            put("aiChatMessages", chatArray)

            val whArray = JSONArray()
            warehouses.forEach { w ->
                whArray.put(JSONObject().apply {
                    put("id", w.id)
                    put("name", w.name)
                    put("location", w.location)
                    put("managerName", w.managerName)
                    put("isDefault", w.isDefault)
                    put("note", w.note)
                    put("createdAt", w.createdAt)
                })
            }
            put("warehouses", whArray)

            val prodArray = JSONArray()
            products.forEach { p ->
                prodArray.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("sku", p.sku)
                    put("unit", p.unit)
                    put("costPrice", p.costPrice)
                    put("sellingPrice", p.sellingPrice)
                    put("quantity", p.quantity)
                    put("minAlertQuantity", p.minAlertQuantity)
                    put("category", p.category)
                    put("note", p.note)
                    put("timestamp", p.timestamp)
                })
            }
            put("products", prodArray)

            val stockArray = JSONArray()
            warehouseStocks.forEach { s ->
                stockArray.put(JSONObject().apply {
                    put("id", s.id)
                    put("warehouseId", s.warehouseId)
                    put("productId", s.productId)
                    put("quantity", s.quantity)
                    put("updatedAt", s.updatedAt)
                })
            }
            put("warehouseStocks", stockArray)

            val invArray = JSONArray()
            invoices.forEach { inv ->
                invArray.put(JSONObject().apply {
                    put("id", inv.id)
                    put("invoiceNumber", inv.invoiceNumber)
                    put("referenceNumber", inv.referenceNumber)
                    put("type", inv.type.name)
                    put("partyId", inv.partyId ?: JSONObject.NULL)
                    put("partyName", inv.partyName ?: JSONObject.NULL)
                    put("warehouseId", inv.warehouseId)
                    put("warehouseName", inv.warehouseName)
                    put("cashBoxId", inv.cashBoxId ?: JSONObject.NULL)
                    put("subtotal", inv.subtotal)
                    put("discount", inv.discount)
                    put("totalAmount", inv.totalAmount)
                    put("paidAmount", inv.paidAmount)
                    put("remainingAmount", inv.remainingAmount)
                    put("paymentStatus", inv.paymentStatus.name)
                    put("totalCostOfGoods", inv.totalCostOfGoods)
                    put("transactionId", inv.transactionId ?: JSONObject.NULL)
                    put("note", inv.note)
                    put("isAiGenerated", inv.isAiGenerated)
                    put("timestamp", inv.timestamp)
                })
            }
            put("invoices", invArray)

            val invLinesArray = JSONArray()
            invoiceLines.forEach { li ->
                invLinesArray.put(JSONObject().apply {
                    put("id", li.id)
                    put("invoiceId", li.invoiceId)
                    put("productId", li.productId)
                    put("productName", li.productName)
                    put("unit", li.unit)
                    put("quantity", li.quantity)
                    put("unitPrice", li.unitPrice)
                    put("costPriceAtTime", li.costPriceAtTime)
                    put("lineTotal", li.lineTotal)
                })
            }
            put("invoiceLineItems", invLinesArray)

            val mvArray = JSONArray()
            inventoryMovements.forEach { mv ->
                mvArray.put(JSONObject().apply {
                    put("id", mv.id)
                    put("productId", mv.productId)
                    put("productName", mv.productName)
                    put("type", mv.type.name)
                    put("quantity", mv.quantity)
                    put("unitPrice", mv.unitPrice)
                    put("totalPrice", mv.totalPrice)
                    put("costPriceAtTime", mv.costPriceAtTime)
                    put("partyId", mv.partyId ?: JSONObject.NULL)
                    put("partyName", mv.partyName ?: JSONObject.NULL)
                    put("cashBoxId", mv.cashBoxId ?: JSONObject.NULL)
                    put("transactionId", mv.transactionId ?: JSONObject.NULL)
                    put("warehouseId", mv.warehouseId ?: JSONObject.NULL)
                    put("warehouseName", mv.warehouseName)
                    put("targetWarehouseId", mv.targetWarehouseId ?: JSONObject.NULL)
                    put("targetWarehouseName", mv.targetWarehouseName ?: JSONObject.NULL)
                    put("invoiceId", mv.invoiceId ?: JSONObject.NULL)
                    put("note", mv.note)
                    put("timestamp", mv.timestamp)
                })
            }
            put("inventoryMovements", mvArray)
        }

        return jsonRoot.toString(2).toByteArray(Charsets.UTF_8)
    }

    private fun cleanOldAutoBackups(dir: File) {
        try {
            val autoFiles = dir.listFiles { _, name ->
                (name.startsWith("auto_backup_") || name.startsWith("scheduled_backup_")) &&
                    (name.endsWith(".json") || name.endsWith(".json.enc") || name.endsWith(".db") || name.endsWith(".db.enc"))
            }?.sortedByDescending { it.lastModified() } ?: return

            if (autoFiles.size > MAX_AUTO_BACKUPS_RETENTION) {
                autoFiles.drop(MAX_AUTO_BACKUPS_RETENTION).forEach { it.delete() }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Lists all available local backups (.db, .db.enc, .json, .json.enc) ordered newest first.
     */
    suspend fun listAvailableBackups(context: Context): List<BackupFileInfo> = withContext(Dispatchers.IO) {
        val dir = getBackupsDirectory(context)
        val files = dir.listFiles { _, name ->
            name.endsWith(".json") || name.endsWith(".json.enc") || name.endsWith(".db") || name.endsWith(".db.enc")
        } ?: return@withContext emptyList()

        files.mapNotNull { file ->
            try {
                when {
                    BackupCryptoManager.isEncryptedFile(file) -> {
                        val header = BackupCryptoManager.inspectEncryptedFile(file) ?: return@mapNotNull null
                        BackupFileInfo(
                            file = file,
                            filename = file.name,
                            timestamp = header.timestamp,
                            sizeBytes = file.length(),
                            isAuto = header.isAuto || file.name.startsWith("auto_backup_") || file.name.startsWith("scheduled_backup_"),
                            transactionCount = header.transactionCount,
                            cashBoxCount = header.cashBoxCount,
                            partyCount = header.partyCount,
                            isEncrypted = true,
                            format = header.format,
                            isScheduled = header.isScheduled || file.name.startsWith("scheduled_backup_")
                        )
                    }
                    file.name.endsWith(".db") -> {
                        inspectPlainRoomDbFile(file)
                    }
                    else -> {
                        val jsonStr = file.readText(Charsets.UTF_8)
                        val json = JSONObject(jsonStr)
                        val typeStr = json.optString("backupType", "")
                        val isScheduled = typeStr == "SCHEDULED" || file.name.startsWith("scheduled_backup_")
                        val isAuto = isScheduled || typeStr == "AUTO" || file.name.startsWith("auto_backup_")
                        val timestamp = json.optLong("timestamp", file.lastModified())
                        val txCount = json.optJSONArray("transactions")?.length() ?: 0
                        val boxCount = json.optJSONArray("cashBoxes")?.length() ?: 0
                        val partyCount = json.optJSONArray("parties")?.length() ?: 0

                        BackupFileInfo(
                            file = file,
                            filename = file.name,
                            timestamp = timestamp,
                            sizeBytes = file.length(),
                            isAuto = isAuto,
                            transactionCount = txCount,
                            cashBoxCount = boxCount,
                            partyCount = partyCount,
                            isEncrypted = false,
                            format = BackupFormat.JSON,
                            isScheduled = isScheduled
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.timestamp }
    }

    private fun inspectPlainRoomDbFile(file: File): BackupFileInfo? {
        var sqliteDb: SQLiteDatabase? = null
        return try {
            sqliteDb = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val txCount = queryTableCountSafe(sqliteDb, "transactions")
            val boxCount = queryTableCountSafe(sqliteDb, "cash_boxes")
            val partyCount = queryTableCountSafe(sqliteDb, "parties")
            val isScheduled = file.name.startsWith("scheduled_backup_")
            val isAuto = isScheduled || file.name.startsWith("auto_backup_")
            BackupFileInfo(
                file = file,
                filename = file.name,
                timestamp = file.lastModified(),
                sizeBytes = file.length(),
                isAuto = isAuto,
                transactionCount = txCount,
                cashBoxCount = boxCount,
                partyCount = partyCount,
                isEncrypted = false,
                format = BackupFormat.ROOM_DB,
                isScheduled = isScheduled
            )
        } catch (_: Exception) {
            null
        } finally {
            try { sqliteDb?.close() } catch (_: Exception) {}
        }
    }

    private fun queryTableCountSafe(db: SQLiteDatabase, table: String): Int {
        return try {
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Restores database from a local backup file (.db, .db.enc, .json, .json.enc) atomically.
     */
    suspend fun restoreBackup(
        context: Context,
        repository: AccountingRepository,
        backupFile: File,
        passphrase: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = backupFile.readBytes()
            restoreFromRawBytes(context, repository, rawBytes, passphrase)
        } catch (e: BackupDecryptionException) {
            Result.failure(e)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(Exception("فشل استعادة النسخة الاحتياطية: ${e.localizedMessage}"))
        }
    }

    /**
     * Restores database from an external file URI (from Android Storage Access Framework).
     */
    suspend fun restoreBackupFromUri(
        context: Context,
        repository: AccountingRepository,
        uri: Uri,
        passphrase: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(Exception("تعذر قراءة الملف المختار"))
            restoreFromRawBytes(context, repository, rawBytes, passphrase)
        } catch (e: BackupDecryptionException) {
            Result.failure(e)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(Exception("فشل استعادة النسخة من الملف: ${e.localizedMessage}"))
        }
    }

    suspend fun restoreFromRawBytes(
        context: Context,
        repository: AccountingRepository,
        rawBytes: ByteArray,
        passphrase: String? = null
    ): Result<String> {
        val plainBytes = if (BackupCryptoManager.isEncrypted(rawBytes)) {
            val effectivePassphrase = passphrase?.takeIf { it.isNotEmpty() }
                ?: BackupCryptoManager.getSavedPassphrase(context)
                ?: throw BackupDecryptionException("الملف مشفر — يرجى إدخال كلمة مرور فك التشفير")
            BackupCryptoManager.decrypt(rawBytes, effectivePassphrase).plainBytes
        } else {
            rawBytes
        }

        return if (isSqliteBytes(plainBytes)) {
            restoreFromRoomDbBytes(context, repository, plainBytes)
        } else {
            val jsonStr = String(plainBytes, Charsets.UTF_8)
            val json = JSONObject(jsonStr)
            restoreFromJson(repository, json)
        }
    }

    /**
     * Restores from an actual SQLite Room .db file safely without closing the active Room instance,
     * keeping all Jetpack Compose StateFlows and InvalidationTracker observers alive.
     */
    private suspend fun restoreFromRoomDbBytes(
        context: Context,
        repository: AccountingRepository,
        dbBytes: ByteArray
    ): Result<String> {
        val tempFile = File(context.cacheDir, "restore_temp_${System.currentTimeMillis()}.db")
        var sourceDb: SQLiteDatabase? = null
        try {
            FileOutputStream(tempFile).use { it.write(dbBytes) }
            sourceDb = SQLiteDatabase.openDatabase(tempFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)

            val existingTables = mutableSetOf<String>()
            sourceDb.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) {
                    existingTables.add(c.getString(0))
                }
            }
            if (!existingTables.contains("cash_boxes") || !existingTables.contains("transactions")) {
                return Result.failure(Exception("ملف قاعدة البيانات لا يطابق هيكل المحاسب الذكي"))
            }

            val boxes = if ("cash_boxes" in existingTables) readCashBoxes(sourceDb) else emptyList()
            val parties = if ("parties" in existingTables) readParties(sourceDb) else emptyList()
            val transactions = if ("transactions" in existingTables) readTransactions(sourceDb) else emptyList()
            val templates = if ("report_templates" in existingTables) readReportTemplates(sourceDb) else emptyList()
            val currencies = if ("currencies" in existingTables) readCurrencies(sourceDb) else emptyList()
            val categories = if ("expense_categories" in existingTables) readExpenseCategories(sourceDb) else emptyList()
            val memories = if ("ai_memory_facts" in existingTables) readAiMemories(sourceDb) else emptyList()
            val chatSessions = if ("ai_chat_sessions" in existingTables) readAiChatSessions(sourceDb) else emptyList()
            val chatMessages = if ("ai_chat_messages" in existingTables) readAiChatMessages(sourceDb) else emptyList()
            val warehouses = if ("warehouses" in existingTables) readWarehouses(sourceDb) else emptyList()
            val products = if ("products" in existingTables) readProducts(sourceDb) else emptyList()
            val warehouseStocks = if ("warehouse_stocks" in existingTables) readWarehouseStocks(sourceDb) else emptyList()
            val invoices = if ("invoices" in existingTables) readInvoices(sourceDb) else emptyList()
            val invoiceLines = if ("invoice_line_items" in existingTables) readInvoiceLineItems(sourceDb) else emptyList()
            val movements = if ("inventory_movements" in existingTables) readInventoryMovements(sourceDb) else emptyList()
            val journalEntries = if ("journal_entries" in existingTables) readJournalEntries(sourceDb) else emptyList()
            val journalLines = if ("journal_line_items" in existingTables) readJournalLineItems(sourceDb) else emptyList()

            val effectiveSessions = if (chatSessions.isEmpty() && chatMessages.isNotEmpty()) {
                val firstUser = chatMessages.firstOrNull { it.isUser }?.text?.take(36)?.ifBlank { "المحادثة السابقة" } ?: "المحادثة السابقة"
                val lastMsg = chatMessages.maxByOrNull { it.timestamp }?.text?.take(80) ?: ""
                listOf(
                    AiChatSessionEntity(
                        id = chatMessages.first().sessionId,
                        title = firstUser,
                        lastMessagePreview = lastMsg,
                        messageCount = chatMessages.size,
                        createdAt = chatMessages.minOf { it.timestamp },
                        updatedAt = chatMessages.maxOf { it.timestamp }
                    )
                )
            } else {
                chatSessions
            }

            val db = repository.database
            db.withTransaction {
                db.journalEntryDao().deleteAllLines()
                db.journalEntryDao().deleteAllEntries()
                db.inventoryMovementDao().deleteAll()
                db.invoiceDao().deleteAllLines()
                db.invoiceDao().deleteAllInvoices()
                db.warehouseStockDao().deleteAll()
                db.productDao().deleteAll()
                db.warehouseDao().deleteAll()
                db.transactionDao().deleteAll()
                db.partyDao().deleteAll()
                db.cashBoxDao().deleteAll()
                db.reportTemplateDao().deleteAll()
                db.currencyDao().deleteAll()
                db.expenseCategoryDao().deleteAll()
                db.aiMemoryDao().clearAll()
                db.aiChatMessageDao().clearAll()
                db.aiChatSessionDao().clearAll()

                if (boxes.isNotEmpty()) db.cashBoxDao().insertAll(boxes)
                if (parties.isNotEmpty()) db.partyDao().insertAll(parties)
                if (transactions.isNotEmpty()) db.transactionDao().insertAll(transactions)
                if (templates.isNotEmpty()) db.reportTemplateDao().insertAll(templates)
                if (currencies.isNotEmpty()) db.currencyDao().insertAll(currencies)
                if (categories.isNotEmpty()) db.expenseCategoryDao().insertAll(categories)
                if (memories.isNotEmpty()) db.aiMemoryDao().insertAll(memories)
                if (effectiveSessions.isNotEmpty()) db.aiChatSessionDao().insertAll(effectiveSessions)
                if (chatMessages.isNotEmpty()) db.aiChatMessageDao().insertAll(chatMessages)
                if (warehouses.isNotEmpty()) db.warehouseDao().insertAll(warehouses)
                if (products.isNotEmpty()) db.productDao().insertAll(products)
                if (warehouseStocks.isNotEmpty()) db.warehouseStockDao().insertAll(warehouseStocks)
                if (invoices.isNotEmpty()) db.invoiceDao().insertInvoices(invoices)
                if (invoiceLines.isNotEmpty()) db.invoiceDao().insertLineItems(invoiceLines)
                if (movements.isNotEmpty()) db.inventoryMovementDao().insertAll(movements)

                if (journalEntries.isNotEmpty()) {
                    journalEntries.forEach { db.journalEntryDao().insertEntry(it) }
                    if (journalLines.isNotEmpty()) {
                        db.journalEntryDao().insertLineItems(journalLines)
                    }
                }
            }

            repository.ensureDefaultCashBox()
            val defaultWh = repository.ensureDefaultWarehouse()
            repository.ensureDefaultCurrencies()
            repository.ensureDefaultExpenseCategories()

            if (products.isNotEmpty() && warehouseStocks.isEmpty()) {
                products.forEach { prod ->
                    if (prod.quantity != 0.0) {
                        db.warehouseStockDao().upsert(
                            WarehouseStock(warehouseId = defaultWh.id, productId = prod.id, quantity = prod.quantity)
                        )
                    }
                }
            }

            if (journalEntries.isEmpty() && transactions.isNotEmpty()) {
                rebuildDoubleEntryVouchers(db, boxes, parties, invoices, transactions)
            }

            return Result.success("تمت استعادة قاعدة البيانات بنجاح (${transactions.size} عملية، ${invoices.size} فاتورة، ${products.size} صنف)")
        } finally {
            try { sourceDb?.close() } catch (_: Exception) {}
            try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
        }
    }

    private fun Cursor.longOrNull(colName: String): Long? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else null
    }

    private fun Cursor.stringOrNull(colName: String): String? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else null
    }

    private fun Cursor.stringOrDefault(colName: String, def: String = ""): String {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else def
    }

    private fun Cursor.doubleOrDefault(colName: String, def: Double = 0.0): Double {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getDouble(idx) else def
    }

    private fun Cursor.longOrDefault(colName: String, def: Long = 0L): Long {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else def
    }

    private fun Cursor.boolOrDefault(colName: String, def: Boolean = false): Boolean {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) != 0 else def
    }

    private fun readCashBoxes(db: SQLiteDatabase): List<CashBox> = buildList {
        db.rawQuery("SELECT * FROM cash_boxes", null).use { c ->
            while (c.moveToNext()) {
                add(
                    CashBox(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "صندوق"),
                        balance = c.doubleOrDefault("balance"),
                        isDefault = c.boolOrDefault("isDefault"),
                        note = c.stringOrDefault("note"),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readParties(db: SQLiteDatabase): List<Party> = buildList {
        db.rawQuery("SELECT * FROM parties", null).use { c ->
            while (c.moveToNext()) {
                val type = try {
                    PartyType.valueOf(c.stringOrDefault("type", PartyType.CUSTOMER.name))
                } catch (_: Exception) {
                    PartyType.CUSTOMER
                }
                add(
                    Party(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "جهة"),
                        type = type,
                        phone = c.stringOrDefault("phone"),
                        balance = c.doubleOrDefault("balance"),
                        notes = c.stringOrDefault("notes"),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readTransactions(db: SQLiteDatabase): List<TransactionRecord> = buildList {
        db.rawQuery("SELECT * FROM transactions", null).use { c ->
            while (c.moveToNext()) {
                val type = try {
                    TransactionType.valueOf(c.stringOrDefault("type", TransactionType.EXPENSE.name))
                } catch (_: Exception) {
                    TransactionType.EXPENSE
                }
                add(
                    TransactionRecord(
                        id = c.longOrDefault("id"),
                        type = type,
                        amount = c.doubleOrDefault("amount"),
                        cashBoxId = c.longOrNull("cashBoxId"),
                        targetCashBoxId = c.longOrNull("targetCashBoxId"),
                        partyId = c.longOrNull("partyId"),
                        category = c.stringOrDefault("category"),
                        currency = c.stringOrDefault("currency", "ر.ي"),
                        description = c.stringOrDefault("description"),
                        referenceNumber = c.stringOrDefault("referenceNumber"),
                        invoiceId = c.longOrNull("invoiceId"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis()),
                        isAiGenerated = c.boolOrDefault("isAiGenerated")
                    )
                )
            }
        }
    }

    private fun readReportTemplates(db: SQLiteDatabase): List<ReportTemplate> = buildList {
        db.rawQuery("SELECT * FROM report_templates", null).use { c ->
            while (c.moveToNext()) {
                add(
                    ReportTemplate(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "تقرير"),
                        datePreset = c.stringOrDefault("datePreset", "ALL"),
                        accountScope = c.stringOrDefault("accountScope", "ALL"),
                        transactionTypes = c.stringOrDefault("transactionTypes"),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readCurrencies(db: SQLiteDatabase): List<AppCurrency> = buildList {
        db.rawQuery("SELECT * FROM currencies", null).use { c ->
            while (c.moveToNext()) {
                add(
                    AppCurrency(
                        id = c.longOrDefault("id"),
                        code = c.stringOrDefault("code", "YER"),
                        name = c.stringOrDefault("name", "ريال يمني"),
                        symbol = c.stringOrDefault("symbol", "ر.ي"),
                        isDefault = c.boolOrDefault("isDefault"),
                        exchangeRate = c.doubleOrDefault("exchangeRate", 1.0),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readExpenseCategories(db: SQLiteDatabase): List<ExpenseCategory> = buildList {
        db.rawQuery("SELECT * FROM expense_categories", null).use { c ->
            while (c.moveToNext()) {
                add(
                    ExpenseCategory(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "عام"),
                        iconTag = c.stringOrDefault("iconTag", "receipt"),
                        note = c.stringOrDefault("note"),
                        isDefault = c.boolOrDefault("isDefault"),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readAiMemories(db: SQLiteDatabase): List<AiMemoryFact> = buildList {
        db.rawQuery("SELECT * FROM ai_memory_facts", null).use { c ->
            while (c.moveToNext()) {
                val cat = try {
                    MemoryCategory.valueOf(c.stringOrDefault("category", MemoryCategory.GENERAL.name))
                } catch (_: Exception) {
                    MemoryCategory.GENERAL
                }
                add(
                    AiMemoryFact(
                        id = c.longOrDefault("id"),
                        category = cat,
                        key = c.stringOrDefault("key", "معلومة"),
                        fact = c.stringOrDefault("fact"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis()),
                        isAutoLearned = c.boolOrDefault("isAutoLearned", true),
                        isActive = c.boolOrDefault("isActive", true)
                    )
                )
            }
        }
    }

    private fun readAiChatSessions(db: SQLiteDatabase): List<AiChatSessionEntity> = buildList {
        db.rawQuery("SELECT * FROM ai_chat_sessions", null).use { c ->
            while (c.moveToNext()) {
                add(
                    AiChatSessionEntity(
                        id = c.stringOrDefault("id", java.util.UUID.randomUUID().toString()),
                        title = c.stringOrDefault("title", "محادثة سابقة"),
                        lastMessagePreview = c.stringOrDefault("lastMessagePreview"),
                        messageCount = c.longOrDefault("messageCount", 0L).toInt(),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis()),
                        updatedAt = c.longOrDefault("updatedAt", System.currentTimeMillis()),
                        isPinned = c.boolOrDefault("isPinned", false)
                    )
                )
            }
        }
    }

    private fun readAiChatMessages(db: SQLiteDatabase): List<AiChatMessageEntity> = buildList {
        db.rawQuery("SELECT * FROM ai_chat_messages", null).use { c ->
            while (c.moveToNext()) {
                add(
                    AiChatMessageEntity(
                        id = c.stringOrDefault("id", java.util.UUID.randomUUID().toString()),
                        sessionId = c.stringOrDefault("sessionId", "legacy_default"),
                        text = c.stringOrDefault("text"),
                        isUser = c.boolOrDefault("isUser"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis()),
                        isSuccess = c.boolOrDefault("isSuccess", true),
                        actionType = c.stringOrNull("actionType"),
                        relatedTransactionId = c.longOrNull("relatedTransactionId"),
                        learnedMemoryText = c.stringOrNull("learnedMemoryText")
                    )
                )
            }
        }
    }

    private fun readWarehouses(db: SQLiteDatabase): List<Warehouse> = buildList {
        db.rawQuery("SELECT * FROM warehouses", null).use { c ->
            while (c.moveToNext()) {
                add(
                    Warehouse(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "المخزن الرئيسي"),
                        location = c.stringOrDefault("location"),
                        managerName = c.stringOrDefault("managerName"),
                        isDefault = c.boolOrDefault("isDefault"),
                        note = c.stringOrDefault("note"),
                        createdAt = c.longOrDefault("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readProducts(db: SQLiteDatabase): List<Product> = buildList {
        db.rawQuery("SELECT * FROM products", null).use { c ->
            while (c.moveToNext()) {
                add(
                    Product(
                        id = c.longOrDefault("id"),
                        name = c.stringOrDefault("name", "صنف"),
                        sku = c.stringOrDefault("sku"),
                        unit = c.stringOrDefault("unit", "حبة"),
                        costPrice = c.doubleOrDefault("costPrice"),
                        sellingPrice = c.doubleOrDefault("sellingPrice"),
                        quantity = c.doubleOrDefault("quantity"),
                        minAlertQuantity = c.doubleOrDefault("minAlertQuantity", 5.0),
                        category = c.stringOrDefault("category", "عام"),
                        note = c.stringOrDefault("note"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readWarehouseStocks(db: SQLiteDatabase): List<WarehouseStock> = buildList {
        db.rawQuery("SELECT * FROM warehouse_stocks", null).use { c ->
            while (c.moveToNext()) {
                add(
                    WarehouseStock(
                        id = c.longOrDefault("id"),
                        warehouseId = c.longOrDefault("warehouseId", 1L),
                        productId = c.longOrDefault("productId", 1L),
                        quantity = c.doubleOrDefault("quantity"),
                        updatedAt = c.longOrDefault("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readInvoices(db: SQLiteDatabase): List<Invoice> = buildList {
        db.rawQuery("SELECT * FROM invoices", null).use { c ->
            while (c.moveToNext()) {
                val invType = try {
                    InvoiceType.valueOf(c.stringOrDefault("type", InvoiceType.SALE.name))
                } catch (_: Exception) {
                    InvoiceType.SALE
                }
                val payStatus = try {
                    PaymentStatus.valueOf(c.stringOrDefault("paymentStatus", PaymentStatus.CASH.name))
                } catch (_: Exception) {
                    PaymentStatus.CASH
                }
                add(
                    Invoice(
                        id = c.longOrDefault("id"),
                        invoiceNumber = c.stringOrDefault("invoiceNumber", "INV"),
                        referenceNumber = c.stringOrDefault("referenceNumber"),
                        type = invType,
                        partyId = c.longOrNull("partyId"),
                        partyName = c.stringOrNull("partyName"),
                        warehouseId = c.longOrDefault("warehouseId", 1L),
                        warehouseName = c.stringOrDefault("warehouseName", "المخزن الرئيسي"),
                        cashBoxId = c.longOrNull("cashBoxId"),
                        subtotal = c.doubleOrDefault("subtotal"),
                        discount = c.doubleOrDefault("discount"),
                        totalAmount = c.doubleOrDefault("totalAmount"),
                        paidAmount = c.doubleOrDefault("paidAmount"),
                        remainingAmount = c.doubleOrDefault("remainingAmount"),
                        paymentStatus = payStatus,
                        totalCostOfGoods = c.doubleOrDefault("totalCostOfGoods"),
                        transactionId = c.longOrNull("transactionId"),
                        note = c.stringOrDefault("note"),
                        isAiGenerated = c.boolOrDefault("isAiGenerated"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readInvoiceLineItems(db: SQLiteDatabase): List<InvoiceLineItem> = buildList {
        db.rawQuery("SELECT * FROM invoice_line_items", null).use { c ->
            while (c.moveToNext()) {
                add(
                    InvoiceLineItem(
                        id = c.longOrDefault("id"),
                        invoiceId = c.longOrDefault("invoiceId"),
                        productId = c.longOrDefault("productId"),
                        productName = c.stringOrDefault("productName", "صنف"),
                        unit = c.stringOrDefault("unit", "حبة"),
                        quantity = c.doubleOrDefault("quantity"),
                        unitPrice = c.doubleOrDefault("unitPrice"),
                        costPriceAtTime = c.doubleOrDefault("costPriceAtTime"),
                        lineTotal = c.doubleOrDefault("lineTotal")
                    )
                )
            }
        }
    }

    private fun readInventoryMovements(db: SQLiteDatabase): List<InventoryMovement> = buildList {
        db.rawQuery("SELECT * FROM inventory_movements", null).use { c ->
            while (c.moveToNext()) {
                val mvType = try {
                    InventoryMovementType.valueOf(c.stringOrDefault("type", InventoryMovementType.SALE.name))
                } catch (_: Exception) {
                    InventoryMovementType.SALE
                }
                add(
                    InventoryMovement(
                        id = c.longOrDefault("id"),
                        productId = c.longOrDefault("productId"),
                        productName = c.stringOrDefault("productName", "صنف"),
                        type = mvType,
                        quantity = c.doubleOrDefault("quantity"),
                        unitPrice = c.doubleOrDefault("unitPrice"),
                        totalPrice = c.doubleOrDefault("totalPrice"),
                        costPriceAtTime = c.doubleOrDefault("costPriceAtTime"),
                        partyId = c.longOrNull("partyId"),
                        partyName = c.stringOrNull("partyName"),
                        cashBoxId = c.longOrNull("cashBoxId"),
                        transactionId = c.longOrNull("transactionId"),
                        warehouseId = c.longOrNull("warehouseId"),
                        warehouseName = c.stringOrDefault("warehouseName"),
                        targetWarehouseId = c.longOrNull("targetWarehouseId"),
                        targetWarehouseName = c.stringOrNull("targetWarehouseName"),
                        invoiceId = c.longOrNull("invoiceId"),
                        note = c.stringOrDefault("note"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun readJournalEntries(db: SQLiteDatabase): List<JournalEntry> = buildList {
        db.rawQuery("SELECT * FROM journal_entries", null).use { c ->
            while (c.moveToNext()) {
                add(
                    JournalEntry(
                        id = c.longOrDefault("id"),
                        entryNumber = c.stringOrDefault("entryNumber", "JV-1"),
                        timestamp = c.longOrDefault("timestamp", System.currentTimeMillis()),
                        description = c.stringOrDefault("description"),
                        sourceTransactionId = c.longOrNull("sourceTransactionId"),
                        isAutoGenerated = c.boolOrDefault("isAutoGenerated", true),
                        currency = c.stringOrDefault("currency", "ر.ي")
                    )
                )
            }
        }
    }

    private fun readJournalLineItems(db: SQLiteDatabase): List<JournalLineItem> = buildList {
        db.rawQuery("SELECT * FROM journal_line_items", null).use { c ->
            while (c.moveToNext()) {
                val category = try {
                    AccountCategory.valueOf(c.stringOrDefault("accountCategory", AccountCategory.ASSET.name))
                } catch (_: Exception) {
                    AccountCategory.ASSET
                }
                add(
                    JournalLineItem(
                        id = c.longOrDefault("id"),
                        journalEntryId = c.longOrDefault("journalEntryId"),
                        accountCategory = category,
                        accountName = c.stringOrDefault("accountName"),
                        debit = c.doubleOrDefault("debit"),
                        credit = c.doubleOrDefault("credit"),
                        notes = c.stringOrDefault("notes")
                    )
                )
            }
        }
    }

    private suspend fun restoreFromJson(
        repository: AccountingRepository,
        json: JSONObject
    ): Result<String> {
        val db = repository.database

        val boxesJson = json.optJSONArray("cashBoxes") ?: JSONArray()
        val boxes = mutableListOf<CashBox>()
        for (i in 0 until boxesJson.length()) {
            val b = boxesJson.getJSONObject(i)
            boxes.add(
                CashBox(
                    id = b.optLong("id", 0L),
                    name = b.optString("name", "صندوق"),
                    balance = b.optDouble("balance", 0.0),
                    isDefault = b.optBoolean("isDefault", false),
                    note = b.optString("note", ""),
                    createdAt = b.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val partiesJson = json.optJSONArray("parties") ?: JSONArray()
        val parties = mutableListOf<Party>()
        for (i in 0 until partiesJson.length()) {
            val p = partiesJson.getJSONObject(i)
            val typeStr = p.optString("type", "CUSTOMER")
            val type = try { PartyType.valueOf(typeStr) } catch (_: Exception) { PartyType.CUSTOMER }
            parties.add(
                Party(
                    id = p.optLong("id", 0L),
                    name = p.optString("name", "جهة"),
                    type = type,
                    phone = p.optString("phone", ""),
                    balance = p.optDouble("balance", 0.0),
                    notes = p.optString("notes", ""),
                    createdAt = p.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val txJson = json.optJSONArray("transactions") ?: JSONArray()
        val transactions = mutableListOf<TransactionRecord>()
        for (i in 0 until txJson.length()) {
            val t = txJson.getJSONObject(i)
            val typeStr = t.optString("type", "CUSTOMER_RECEIPT")
            val type = try { TransactionType.valueOf(typeStr) } catch (_: Exception) { TransactionType.CUSTOMER_RECEIPT }
            transactions.add(
                TransactionRecord(
                    id = t.optLong("id", 0L),
                    type = type,
                    amount = t.optDouble("amount", 0.0),
                    cashBoxId = if (t.isNull("cashBoxId")) null else t.optLong("cashBoxId"),
                    targetCashBoxId = if (t.isNull("targetCashBoxId")) null else t.optLong("targetCashBoxId"),
                    partyId = if (t.isNull("partyId")) null else t.optLong("partyId"),
                    category = t.optString("category", ""),
                    currency = t.optString("currency", "ر.ي"),
                    description = t.optString("description", ""),
                    referenceNumber = t.optString("referenceNumber", ""),
                    timestamp = t.optLong("timestamp", System.currentTimeMillis()),
                    isAiGenerated = t.optBoolean("isAiGenerated", false),
                    invoiceId = if (t.isNull("invoiceId")) null else t.optLong("invoiceId")
                )
            )
        }

        val tplJson = json.optJSONArray("reportTemplates") ?: JSONArray()
        val templates = mutableListOf<ReportTemplate>()
        for (i in 0 until tplJson.length()) {
            val t = tplJson.getJSONObject(i)
            templates.add(
                ReportTemplate(
                    id = t.optLong("id", 0L),
                    name = t.optString("name", "تقرير"),
                    datePreset = t.optString("datePreset", "ALL"),
                    accountScope = t.optString("accountScope", "ALL"),
                    transactionTypes = t.optString("transactionTypes", ""),
                    createdAt = t.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val currJson = json.optJSONArray("currencies") ?: JSONArray()
        val currencies = mutableListOf<AppCurrency>()
        for (i in 0 until currJson.length()) {
            val c = currJson.getJSONObject(i)
            currencies.add(
                AppCurrency(
                    id = c.optLong("id", 0L),
                    code = c.optString("code", "YER"),
                    name = c.optString("name", "ريال يمني"),
                    symbol = c.optString("symbol", "ر.ي"),
                    isDefault = c.optBoolean("isDefault", false),
                    exchangeRate = c.optDouble("exchangeRate", 1.0),
                    createdAt = c.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val catJson = json.optJSONArray("expenseCategories") ?: JSONArray()
        val categories = mutableListOf<ExpenseCategory>()
        for (i in 0 until catJson.length()) {
            val c = catJson.getJSONObject(i)
            categories.add(
                ExpenseCategory(
                    id = c.optLong("id", 0L),
                    name = c.optString("name", "عام"),
                    iconTag = c.optString("iconTag", "receipt"),
                    note = c.optString("note", ""),
                    isDefault = c.optBoolean("isDefault", false),
                    createdAt = c.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val memJson = json.optJSONArray("aiMemories") ?: JSONArray()
        val memories = mutableListOf<AiMemoryFact>()
        for (i in 0 until memJson.length()) {
            val m = memJson.getJSONObject(i)
            val catStr = m.optString("category", "GENERAL")
            val cat = try { MemoryCategory.valueOf(catStr) } catch (_: Exception) { MemoryCategory.GENERAL }
            memories.add(
                AiMemoryFact(
                    id = m.optLong("id", 0L),
                    category = cat,
                    key = m.optString("key", "معلومة"),
                    fact = m.optString("fact", ""),
                    timestamp = m.optLong("timestamp", System.currentTimeMillis()),
                    isAutoLearned = m.optBoolean("isAutoLearned", true),
                    isActive = m.optBoolean("isActive", true)
                )
            )
        }

        val sessionsJson = json.optJSONArray("aiChatSessions") ?: JSONArray()
        val chatSessions = mutableListOf<AiChatSessionEntity>()
        for (i in 0 until sessionsJson.length()) {
            val cs = sessionsJson.getJSONObject(i)
            chatSessions.add(
                AiChatSessionEntity(
                    id = cs.optString("id", java.util.UUID.randomUUID().toString()),
                    title = cs.optString("title", "محادثة سابقة"),
                    lastMessagePreview = cs.optString("lastMessagePreview", ""),
                    messageCount = cs.optInt("messageCount", 0),
                    createdAt = cs.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = cs.optLong("updatedAt", System.currentTimeMillis()),
                    isPinned = cs.optBoolean("isPinned", false)
                )
            )
        }

        val chatJson = json.optJSONArray("aiChatMessages") ?: JSONArray()
        val chatMessages = mutableListOf<AiChatMessageEntity>()
        for (i in 0 until chatJson.length()) {
            val cm = chatJson.getJSONObject(i)
            chatMessages.add(
                AiChatMessageEntity(
                    id = cm.optString("id", java.util.UUID.randomUUID().toString()),
                    sessionId = cm.optString("sessionId", "legacy_default").ifBlank { "legacy_default" },
                    text = cm.optString("text", ""),
                    isUser = cm.optBoolean("isUser", false),
                    timestamp = cm.optLong("timestamp", System.currentTimeMillis()),
                    isSuccess = cm.optBoolean("isSuccess", true),
                    actionType = if (cm.isNull("actionType")) null else cm.optString("actionType"),
                    relatedTransactionId = if (cm.isNull("relatedTransactionId")) null else cm.optLong("relatedTransactionId"),
                    learnedMemoryText = if (cm.isNull("learnedMemoryText")) null else cm.optString("learnedMemoryText")
                )
            )
        }

        val effectiveJsonSessions = if (chatSessions.isEmpty() && chatMessages.isNotEmpty()) {
            val firstUser = chatMessages.firstOrNull { it.isUser }?.text?.take(36)?.ifBlank { "المحادثة السابقة" } ?: "المحادثة السابقة"
            val lastMsg = chatMessages.maxByOrNull { it.timestamp }?.text?.take(80) ?: ""
            listOf(
                AiChatSessionEntity(
                    id = chatMessages.first().sessionId,
                    title = firstUser,
                    lastMessagePreview = lastMsg,
                    messageCount = chatMessages.size,
                    createdAt = chatMessages.minOf { it.timestamp },
                    updatedAt = chatMessages.maxOf { it.timestamp }
                )
            )
        } else {
            chatSessions
        }

        val whJson = json.optJSONArray("warehouses") ?: JSONArray()
        val warehouses = mutableListOf<Warehouse>()
        for (i in 0 until whJson.length()) {
            val w = whJson.getJSONObject(i)
            warehouses.add(
                Warehouse(
                    id = w.optLong("id", 0L),
                    name = w.optString("name", "المخزن الرئيسي"),
                    location = w.optString("location", ""),
                    managerName = w.optString("managerName", ""),
                    isDefault = w.optBoolean("isDefault", false),
                    note = w.optString("note", ""),
                    createdAt = w.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val prodJson = json.optJSONArray("products") ?: JSONArray()
        val products = mutableListOf<Product>()
        for (i in 0 until prodJson.length()) {
            val p = prodJson.getJSONObject(i)
            products.add(
                Product(
                    id = p.optLong("id", 0L),
                    name = p.optString("name", "صنف"),
                    sku = p.optString("sku", ""),
                    unit = p.optString("unit", "حبة"),
                    costPrice = p.optDouble("costPrice", 0.0),
                    sellingPrice = p.optDouble("sellingPrice", 0.0),
                    quantity = p.optDouble("quantity", 0.0),
                    minAlertQuantity = p.optDouble("minAlertQuantity", 5.0),
                    category = p.optString("category", "عام"),
                    note = p.optString("note", ""),
                    timestamp = p.optLong("timestamp", p.optLong("createdAt", System.currentTimeMillis()))
                )
            )
        }

        val stockJson = json.optJSONArray("warehouseStocks") ?: JSONArray()
        val warehouseStocks = mutableListOf<WarehouseStock>()
        for (i in 0 until stockJson.length()) {
            val s = stockJson.getJSONObject(i)
            warehouseStocks.add(
                WarehouseStock(
                    id = s.optLong("id", 0L),
                    warehouseId = s.optLong("warehouseId", 1L),
                    productId = s.optLong("productId", 1L),
                    quantity = s.optDouble("quantity", 0.0),
                    updatedAt = s.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }

        val invJson = json.optJSONArray("invoices") ?: JSONArray()
        val invoices = mutableListOf<Invoice>()
        for (i in 0 until invJson.length()) {
            val inv = invJson.getJSONObject(i)
            val invType = try { InvoiceType.valueOf(inv.optString("type", "SALE")) } catch (_: Exception) { InvoiceType.SALE }
            val payStatus = try { PaymentStatus.valueOf(inv.optString("paymentStatus", "CASH")) } catch (_: Exception) { PaymentStatus.CASH }
            invoices.add(
                Invoice(
                    id = inv.optLong("id", 0L),
                    invoiceNumber = inv.optString("invoiceNumber", "INV-${i + 1}"),
                    referenceNumber = inv.optString("referenceNumber", ""),
                    type = invType,
                    partyId = if (inv.isNull("partyId")) null else inv.optLong("partyId"),
                    partyName = if (inv.isNull("partyName")) null else inv.optString("partyName"),
                    warehouseId = inv.optLong("warehouseId", 1L),
                    warehouseName = inv.optString("warehouseName", "المخزن الرئيسي"),
                    cashBoxId = if (inv.isNull("cashBoxId")) null else inv.optLong("cashBoxId"),
                    subtotal = inv.optDouble("subtotal", 0.0),
                    discount = inv.optDouble("discount", 0.0),
                    totalAmount = inv.optDouble("totalAmount", 0.0),
                    paidAmount = inv.optDouble("paidAmount", 0.0),
                    remainingAmount = inv.optDouble("remainingAmount", 0.0),
                    paymentStatus = payStatus,
                    totalCostOfGoods = inv.optDouble("totalCostOfGoods", 0.0),
                    transactionId = if (inv.isNull("transactionId")) null else inv.optLong("transactionId"),
                    note = inv.optString("note", ""),
                    isAiGenerated = inv.optBoolean("isAiGenerated", false),
                    timestamp = inv.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }

        val invLinesJson = json.optJSONArray("invoiceLineItems") ?: JSONArray()
        val invoiceLines = mutableListOf<InvoiceLineItem>()
        for (i in 0 until invLinesJson.length()) {
            val li = invLinesJson.getJSONObject(i)
            invoiceLines.add(
                InvoiceLineItem(
                    id = li.optLong("id", 0L),
                    invoiceId = li.optLong("invoiceId", 0L),
                    productId = li.optLong("productId", 0L),
                    productName = li.optString("productName", "صنف"),
                    unit = li.optString("unit", "حبة"),
                    quantity = li.optDouble("quantity", 0.0),
                    unitPrice = li.optDouble("unitPrice", 0.0),
                    costPriceAtTime = li.optDouble("costPriceAtTime", 0.0),
                    lineTotal = li.optDouble("lineTotal", 0.0)
                )
            )
        }

        val mvJson = json.optJSONArray("inventoryMovements") ?: JSONArray()
        val movements = mutableListOf<InventoryMovement>()
        for (i in 0 until mvJson.length()) {
            val mv = mvJson.getJSONObject(i)
            val mvType = try { InventoryMovementType.valueOf(mv.optString("type", "SALE")) } catch (_: Exception) { InventoryMovementType.SALE }
            movements.add(
                InventoryMovement(
                    id = mv.optLong("id", 0L),
                    productId = mv.optLong("productId", 0L),
                    productName = mv.optString("productName", "صنف"),
                    type = mvType,
                    quantity = mv.optDouble("quantity", 0.0),
                    unitPrice = mv.optDouble("unitPrice", 0.0),
                    totalPrice = mv.optDouble("totalPrice", 0.0),
                    costPriceAtTime = mv.optDouble("costPriceAtTime", 0.0),
                    partyId = if (mv.isNull("partyId")) null else mv.optLong("partyId"),
                    partyName = if (mv.isNull("partyName")) null else mv.optString("partyName"),
                    cashBoxId = if (mv.isNull("cashBoxId")) null else mv.optLong("cashBoxId"),
                    transactionId = if (mv.isNull("transactionId")) null else mv.optLong("transactionId"),
                    warehouseId = if (mv.isNull("warehouseId")) null else mv.optLong("warehouseId"),
                    warehouseName = mv.optString("warehouseName", ""),
                    targetWarehouseId = if (mv.isNull("targetWarehouseId")) null else mv.optLong("targetWarehouseId"),
                    targetWarehouseName = if (mv.isNull("targetWarehouseName")) null else mv.optString("targetWarehouseName"),
                    invoiceId = if (mv.isNull("invoiceId")) null else mv.optLong("invoiceId"),
                    note = mv.optString("note", ""),
                    timestamp = mv.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }

        db.withTransaction {
            db.journalEntryDao().deleteAllLines()
            db.journalEntryDao().deleteAllEntries()
            db.inventoryMovementDao().deleteAll()
            db.invoiceDao().deleteAllLines()
            db.invoiceDao().deleteAllInvoices()
            db.warehouseStockDao().deleteAll()
            db.productDao().deleteAll()
            db.warehouseDao().deleteAll()
            db.transactionDao().deleteAll()
            db.partyDao().deleteAll()
            db.cashBoxDao().deleteAll()
            db.reportTemplateDao().deleteAll()
            db.currencyDao().deleteAll()
            db.expenseCategoryDao().deleteAll()
            db.aiMemoryDao().clearAll()
            db.aiChatMessageDao().clearAll()
            db.aiChatSessionDao().clearAll()

            if (boxes.isNotEmpty()) db.cashBoxDao().insertAll(boxes)
            if (parties.isNotEmpty()) db.partyDao().insertAll(parties)
            if (transactions.isNotEmpty()) db.transactionDao().insertAll(transactions)
            if (templates.isNotEmpty()) db.reportTemplateDao().insertAll(templates)
            if (currencies.isNotEmpty()) db.currencyDao().insertAll(currencies)
            if (categories.isNotEmpty()) db.expenseCategoryDao().insertAll(categories)
            if (memories.isNotEmpty()) db.aiMemoryDao().insertAll(memories)
            if (effectiveJsonSessions.isNotEmpty()) db.aiChatSessionDao().insertAll(effectiveJsonSessions)
            if (chatMessages.isNotEmpty()) db.aiChatMessageDao().insertAll(chatMessages)
            if (warehouses.isNotEmpty()) db.warehouseDao().insertAll(warehouses)
            if (products.isNotEmpty()) db.productDao().insertAll(products)
            if (warehouseStocks.isNotEmpty()) db.warehouseStockDao().insertAll(warehouseStocks)
            if (invoices.isNotEmpty()) db.invoiceDao().insertInvoices(invoices)
            if (invoiceLines.isNotEmpty()) db.invoiceDao().insertLineItems(invoiceLines)
            if (movements.isNotEmpty()) db.inventoryMovementDao().insertAll(movements)
        }

        repository.ensureDefaultCashBox()
        val defaultWh = repository.ensureDefaultWarehouse()
        repository.ensureDefaultCurrencies()
        repository.ensureDefaultExpenseCategories()

        if (products.isNotEmpty() && warehouseStocks.isEmpty()) {
            products.forEach { prod ->
                if (prod.quantity != 0.0) {
                    db.warehouseStockDao().upsert(
                        WarehouseStock(warehouseId = defaultWh.id, productId = prod.id, quantity = prod.quantity)
                    )
                }
            }
        }

        rebuildDoubleEntryVouchers(db, boxes, parties, invoices, transactions)

        return Result.success("تم استعادة البيانات بنجاح (${transactions.size} عملية، ${invoices.size} فاتورة، ${products.size} صنف، ${warehouses.size} مخزن)")
    }

    private suspend fun rebuildDoubleEntryVouchers(
        db: AppDatabase,
        boxes: List<CashBox>,
        parties: List<Party>,
        invoices: List<Invoice>,
        transactions: List<TransactionRecord>
    ) {
        val boxMap = boxes.associateBy { it.id }
        val partyMap = parties.associateBy { it.id }
        val invoiceMap = invoices.associateBy { it.id }
        val invoiceByTxMap = invoices.filter { it.transactionId != null }.associateBy { it.transactionId!! }

        transactions.forEach { tx ->
            val boxName = boxMap[tx.cashBoxId]?.name ?: "الصندوق الرئيسي"
            val targetBoxName = tx.targetCashBoxId?.let { boxMap[it]?.name }
            val party = tx.partyId?.let { partyMap[it] }
            val linkedInvoice = tx.invoiceId?.let { invoiceMap[it] } ?: invoiceByTxMap[tx.id]
            val curr = tx.currency.ifBlank { "ر.ي" }

            val pair = when {
                linkedInvoice != null && linkedInvoice.type == InvoiceType.SALE ->
                    DoubleEntryEngine.createJournalEntryForSaleInvoice(
                        transaction = tx,
                        invoice = linkedInvoice,
                        cashBoxName = boxName,
                        partyName = party?.name,
                        currencySymbol = curr
                    )
                linkedInvoice != null && linkedInvoice.type == InvoiceType.PURCHASE ->
                    DoubleEntryEngine.createJournalEntryForPurchaseInvoice(
                        transaction = tx,
                        invoice = linkedInvoice,
                        cashBoxName = boxName,
                        partyName = party?.name,
                        currencySymbol = curr
                    )
                else ->
                    DoubleEntryEngine.createJournalEntryForTransaction(
                        transaction = tx,
                        cashBoxName = boxName,
                        targetCashBoxName = targetBoxName,
                        partyName = party?.name,
                        partyType = party?.type,
                        currencySymbol = curr
                    )
            }
            val entryId = db.journalEntryDao().insertEntry(pair.first)
            db.journalEntryDao().insertLineItems(pair.second.map { it.copy(journalEntryId = entryId) })
        }
    }

    /**
     * Deletes a local backup file.
     */
    fun deleteBackup(file: File): Boolean {
        return try {
            file.delete()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Shares a backup file via Android Sharesheet.
     */
    fun shareBackupFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mimeType = if (file.name.endsWith(".json")) "application/json" else "application/octet-stream"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "نسخة احتياطية محاسبية - ${file.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "مشاركة النسخة الاحتياطية"))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
