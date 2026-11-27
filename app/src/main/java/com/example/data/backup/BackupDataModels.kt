package com.example.data.backup

import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InventoryMovement
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.ReportTemplate
import com.example.data.model.TransactionRecord
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import java.io.File

enum class BackupFormat(val extension: String, val labelAr: String) {
    ROOM_DB("db", "قاعدة Room (.db)"),
    JSON("json", "ملف JSON")
}

enum class BackupScheduleInterval(val intervalMs: Long, val labelAr: String) {
    EVERY_12_HOURS(12L * 60L * 60L * 1000L, "كل 12 ساعة"),
    DAILY(24L * 60L * 60L * 1000L, "يومياً"),
    EVERY_3_DAYS(3L * 24L * 60L * 60L * 1000L, "كل 3 أيام"),
    WEEKLY(7L * 24L * 60L * 60L * 1000L, "أسبوعياً")
}

data class BackupScheduleConfig(
    val enabled: Boolean = false,
    val interval: BackupScheduleInterval = BackupScheduleInterval.DAILY,
    val hour: Int = 2,
    val minute: Int = 0,
    val encryptDatabase: Boolean = false,
    val backupFormat: BackupFormat = BackupFormat.ROOM_DB,
    val lastRunTimestamp: Long = 0L,
    val lastRunSuccess: Boolean = true,
    val lastRunMessage: String = "",
    val nextRunTimestamp: Long = 0L
)

data class BackupPayload(
    val version: Int = 5,
    val appName: String = "SmartAccountant",
    val timestamp: Long = System.currentTimeMillis(),
    val backupType: String = "AUTO", // "AUTO", "SCHEDULED", or "MANUAL"
    val cashBoxes: List<CashBox> = emptyList(),
    val parties: List<Party> = emptyList(),
    val transactions: List<TransactionRecord> = emptyList(),
    val reportTemplates: List<ReportTemplate> = emptyList(),
    val currencies: List<AppCurrency> = emptyList(),
    val expenseCategories: List<ExpenseCategory> = emptyList(),
    val warehouses: List<Warehouse> = emptyList(),
    val warehouseStocks: List<WarehouseStock> = emptyList(),
    val products: List<Product> = emptyList(),
    val invoices: List<Invoice> = emptyList(),
    val invoiceLineItems: List<InvoiceLineItem> = emptyList(),
    val inventoryMovements: List<InventoryMovement> = emptyList()
)

data class BackupFileInfo(
    val file: File,
    val filename: String,
    val timestamp: Long,
    val sizeBytes: Long,
    val isAuto: Boolean,
    val transactionCount: Int,
    val cashBoxCount: Int,
    val partyCount: Int,
    val isEncrypted: Boolean = false,
    val format: BackupFormat = BackupFormat.JSON,
    val isScheduled: Boolean = false
)

data class CloudBackupFileInfo(
    val fileId: String,
    val filename: String,
    val timestamp: Long,
    val sizeBytes: Long,
    val isAuto: Boolean = false,
    val isScheduled: Boolean = false,
    val transactionCount: Int = 0,
    val cashBoxCount: Int = 0,
    val partyCount: Int = 0,
    val isEncrypted: Boolean = false,
    val format: BackupFormat = BackupFormat.ROOM_DB,
    val webViewLink: String = ""
)

data class GoogleDriveBackupConfig(
    val isConnected: Boolean = false,
    val accountEmail: String = "",
    val accountName: String = "",
    val folderId: String = "",
    val autoUploadEnabled: Boolean = true,
    val encryptCloudBackups: Boolean = true,
    val lastSyncTimestamp: Long = 0L,
    val lastSyncSuccess: Boolean = true,
    val lastSyncMessage: String = "",
    val lastSyncedFilename: String = ""
)

