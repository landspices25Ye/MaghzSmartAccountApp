package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.InventoryMovement
import kotlinx.coroutines.flow.Flow

@Dao
interface InventoryMovementDao {
    @Query("SELECT * FROM inventory_movements ORDER BY timestamp DESC, id DESC")
    fun getAllMovementsFlow(): Flow<List<InventoryMovement>>

    @Query("SELECT * FROM inventory_movements WHERE productId = :productId ORDER BY timestamp DESC, id DESC")
    fun getMovementsForProductFlow(productId: Long): Flow<List<InventoryMovement>>

    @Query("SELECT * FROM inventory_movements ORDER BY timestamp DESC, id DESC")
    suspend fun getAllMovements(): List<InventoryMovement>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(movement: InventoryMovement): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(movements: List<InventoryMovement>)

    @Delete
    suspend fun delete(movement: InventoryMovement)

    @Query("SELECT * FROM inventory_movements WHERE transactionId = :transactionId")
    suspend fun getMovementsByTransactionId(transactionId: Long): List<InventoryMovement>

    @Query("DELETE FROM inventory_movements WHERE productId = :productId")
    suspend fun deleteForProduct(productId: Long)

    @Query("DELETE FROM inventory_movements WHERE invoiceId = :invoiceId")
    suspend fun deleteForInvoice(invoiceId: Long)

    @Query("DELETE FROM inventory_movements WHERE transactionId = :transactionId")
    suspend fun deleteForTransaction(transactionId: Long)

    @Query("DELETE FROM inventory_movements")
    suspend fun deleteAll()
}
