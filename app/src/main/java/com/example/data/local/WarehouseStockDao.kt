package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.WarehouseStock
import kotlinx.coroutines.flow.Flow

@Dao
interface WarehouseStockDao {
    @Query("SELECT * FROM warehouse_stocks ORDER BY warehouseId ASC, productId ASC")
    fun getAllStocksFlow(): Flow<List<WarehouseStock>>

    @Query("SELECT * FROM warehouse_stocks ORDER BY warehouseId ASC, productId ASC")
    suspend fun getAllStocks(): List<WarehouseStock>

    @Query("SELECT * FROM warehouse_stocks WHERE warehouseId = :warehouseId")
    suspend fun getStocksForWarehouse(warehouseId: Long): List<WarehouseStock>

    @Query("SELECT * FROM warehouse_stocks WHERE productId = :productId")
    suspend fun getStocksForProduct(productId: Long): List<WarehouseStock>

    @Query("SELECT * FROM warehouse_stocks WHERE warehouseId = :warehouseId AND productId = :productId LIMIT 1")
    suspend fun getStock(warehouseId: Long, productId: Long): WarehouseStock?

    @Query("SELECT COALESCE(SUM(quantity), 0.0) FROM warehouse_stocks WHERE productId = :productId")
    suspend fun getTotalQuantityForProduct(productId: Long): Double

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stock: WarehouseStock): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(stocks: List<WarehouseStock>)

    @Query("DELETE FROM warehouse_stocks WHERE productId = :productId")
    suspend fun deleteForProduct(productId: Long)

    @Query("DELETE FROM warehouse_stocks WHERE warehouseId = :warehouseId")
    suspend fun deleteForWarehouse(warehouseId: Long)

    @Query("DELETE FROM warehouse_stocks")
    suspend fun deleteAll()
}
