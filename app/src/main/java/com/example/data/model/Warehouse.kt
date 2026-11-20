package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "warehouses")
data class Warehouse(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val location: String = "",
    val managerName: String = "",
    val isDefault: Boolean = false,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
