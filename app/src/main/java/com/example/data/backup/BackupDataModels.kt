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

data class BackupPayload(
    val version: Int = 5,
    val appName: String = "SmartAccountant",
    val timestamp: Long = System.currentTimeMillis(),
    val backupType: String = "AUTO", // "AUTO" or "MANUAL"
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
    val partyCount: Int
)
