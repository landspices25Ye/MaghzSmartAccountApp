package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val sku: String = "",               // كود الصنف / الباركود
    val unit: String = "حبة",          // الوحدة: حبة، كرتون، كيلو، لتر، متر، طرد، علبة...
    val costPrice: Double = 0.0,       // سعر التكلفة
    val sellingPrice: Double = 0.0,    // سعر البيع
    val quantity: Double = 0.0,        // الكمية الحالية المتوفرة بالمخزون
    val minAlertQuantity: Double = 5.0,// حد الطلب الأدنى للتنبيه
    val category: String = "عام",       // تصنيف الصنف
    val note: String = "",             // ملاحظة
    val timestamp: Long = System.currentTimeMillis()
) {
    val totalCostValue: Double get() = quantity * costPrice
    val totalSellingValue: Double get() = quantity * sellingPrice
    val profitPerUnit: Double get() = sellingPrice - costPrice
    val profitMarginPercent: Double get() = if (costPrice > 0) ((sellingPrice - costPrice) / costPrice) * 100.0 else 0.0
    val isLowStock: Boolean get() = quantity <= minAlertQuantity && quantity > 0
    val isOutOfStock: Boolean get() = quantity <= 0
}
