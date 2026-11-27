package com.example.data.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class InvoiceType(val titleAr: String) {
    SALE("فاتورة مبيعات"),
    PURCHASE("فاتورة مشتريات"),
    SALE_RETURN("مرتجع مبيعات"),
    PURCHASE_RETURN("مرتجع مشتريات")
}

enum class PaymentStatus(val titleAr: String) {
    CASH("نقدي بالكامل"),
    CREDIT("آجل بالكامل"),
    PARTIAL("دفع جزئي")
}

@Entity(
    tableName = "invoices",
    indices = [
        Index(value = ["invoiceNumber"]),
        Index(value = ["transactionId"]),
        Index(value = ["referenceNumber"])
    ]
)
data class Invoice(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val invoiceNumber: String,
    val type: InvoiceType,
    val partyId: Long? = null,
    val partyName: String? = null,
    val warehouseId: Long,
    val warehouseName: String,
    val cashBoxId: Long? = null,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val paymentStatus: PaymentStatus = PaymentStatus.CASH,
    val totalCostOfGoods: Double = 0.0,
    val transactionId: Long? = null,
    val referenceNumber: String = "",
    val note: String = "",
    val isAiGenerated: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val estimatedProfit: Double
        get() = if (type == InvoiceType.SALE) totalAmount - totalCostOfGoods else 0.0
}

@Entity(
    tableName = "invoice_line_items",
    indices = [
        Index(value = ["invoiceId"]),
        Index(value = ["productId"])
    ]
)
data class InvoiceLineItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val invoiceId: Long,
    val productId: Long,
    val productName: String,
    val unit: String = "حبة",
    val quantity: Double,
    val unitPrice: Double,
    val costPriceAtTime: Double = 0.0,
    val lineTotal: Double = quantity * unitPrice
)

data class InvoiceWithLines(
    @Embedded val invoice: Invoice,
    @Relation(
        parentColumn = "id",
        entityColumn = "invoiceId"
    )
    val lines: List<InvoiceLineItem>
)

data class InvoiceLineDraft(
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val unitPrice: Double
) {
    val lineTotal: Double get() = quantity * unitPrice
}
