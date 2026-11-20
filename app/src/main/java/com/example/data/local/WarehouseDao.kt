package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Warehouse
import kotlinx.coroutines.flow.Flow

@Dao
interface WarehouseDao {
    @Query("SELECT * FROM warehouses ORDER BY isDefault DESC, name ASC")
    fun getAllWarehousesFlow(): Flow<List<Warehouse>>

    @Query("SELECT * FROM warehouses ORDER BY isDefault DESC, name ASC")
    suspend fun getAllWarehouses(): List<Warehouse>

    @Query("SELECT * FROM warehouses WHERE id = :id LIMIT 1")
    suspend fun getWarehouseById(id: Long): Warehouse?

    @Query("SELECT * FROM warehouses WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getWarehouseByName(name: String): Warehouse?

    @Query("SELECT * FROM warehouses WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultWarehouse(): Warehouse?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(warehouse: Warehouse): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(warehouses: List<Warehouse>)

    @Update
    suspend fun update(warehouse: Warehouse)

    @Delete
    suspend fun delete(warehouse: Warehouse)

    @Query("UPDATE warehouses SET isDefault = 0")
    suspend fun clearDefaultFlags()

    @Query("UPDATE warehouses SET isDefault = 1 WHERE id = :warehouseId")
    suspend fun setDefault(warehouseId: Long)

    @Query("DELETE FROM warehouses")
    suspend fun deleteAll()
}
