package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import kotlinx.coroutines.flow.Flow

@Dao
interface InvoiceDao {
    @Transaction
    @Query("SELECT * FROM invoices ORDER BY timestamp DESC, id DESC")
    fun getAllInvoicesWithLinesFlow(): Flow<List<InvoiceWithLines>>

    @Query("SELECT * FROM invoices ORDER BY timestamp DESC, id DESC")
    suspend fun getAllInvoices(): List<Invoice>

    @Query("SELECT * FROM invoice_line_items ORDER BY id ASC")
    suspend fun getAllInvoiceLines(): List<InvoiceLineItem>

    @Transaction
    @Query("SELECT * FROM invoices WHERE type = :type ORDER BY timestamp DESC, id DESC")
    fun getInvoicesByTypeFlow(type: InvoiceType): Flow<List<InvoiceWithLines>>

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :invoiceId LIMIT 1")
    suspend fun getInvoiceWithLinesById(invoiceId: Long): InvoiceWithLines?

    @Query("SELECT * FROM invoices WHERE transactionId = :txId LIMIT 1")
    suspend fun getInvoiceByTransactionId(txId: Long): Invoice?

    @Query("SELECT * FROM invoice_line_items WHERE invoiceId = :invoiceId ORDER BY id ASC")
    suspend fun getLinesForInvoice(invoiceId: Long): List<InvoiceLineItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInvoice(invoice: Invoice): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInvoices(invoices: List<Invoice>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLineItems(lines: List<InvoiceLineItem>)

    @Delete
    suspend fun deleteInvoice(invoice: Invoice)

    @Query("DELETE FROM invoice_line_items WHERE invoiceId = :invoiceId")
    suspend fun deleteLinesForInvoice(invoiceId: Long)

    @Transaction
    suspend fun deleteInvoiceWithLines(invoiceId: Long) {
        deleteLinesForInvoice(invoiceId)
        deleteInvoiceById(invoiceId)
    }

    @Update
    suspend fun updateInvoice(invoice: Invoice)

    @Query("UPDATE invoices SET note = :note, timestamp = :timestamp, referenceNumber = :referenceNumber WHERE id = :invoiceId")
    suspend fun updateInvoiceMetadata(invoiceId: Long, note: String, timestamp: Long, referenceNumber: String = "")

    @Query("DELETE FROM invoices WHERE id = :invoiceId")
    suspend fun deleteInvoiceById(invoiceId: Long)

    @Query("DELETE FROM invoice_line_items")
    suspend fun deleteAllLines()

    @Query("DELETE FROM invoices")
    suspend fun deleteAllInvoices()
}
