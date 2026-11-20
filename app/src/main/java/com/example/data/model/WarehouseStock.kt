package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "warehouse_stocks",
    indices = [
        Index(value = ["warehouseId", "productId"], unique = true),
        Index(value = ["productId"])
    ]
)
data class WarehouseStock(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val warehouseId: Long,
    val productId: Long,
    val quantity: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis()
)
