package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class InventoryMovementType(val titleAr: String, val isPositive: Boolean) {
    SALE("مبيعات (صرف مخزني)", false),
    PURCHASE("مشتريات وتوريد (إضافة مخزنية)", true),
    ADJUSTMENT_ADD("تسوية جردية بالزيادة (فائض)", true),
    ADJUSTMENT_SUBTRACT("تسوية جردية بالنقصان (عجز/تلف)", false),
    RETURN_CUSTOMER("مرتجع مبيعات من عميل", true),
    RETURN_SUPPLIER("مرتجع مشتريات لمورد", false)
}

@Entity(tableName = "inventory_movements")
data class InventoryMovement(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val productId: Long,
    val productName: String,
    val type: InventoryMovementType,
    val quantity: Double,
    val unitPrice: Double,
    val totalPrice: Double = quantity * unitPrice,
    val costPriceAtTime: Double = 0.0,
    val partyId: Long? = null,
    val partyName: String? = null,
    val cashBoxId: Long? = null,
    val transactionId: Long? = null,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
