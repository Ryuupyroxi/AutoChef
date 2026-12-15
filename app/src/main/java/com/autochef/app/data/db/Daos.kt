package com.autochef.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodItemDao {
    @Query("SELECT * FROM food_items ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<FoodItemEntity>>

    @Query("SELECT * FROM food_items WHERE id = :id")
    suspend fun getById(id: Long): FoodItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FoodItemEntity): Long

    @Update
    suspend fun update(item: FoodItemEntity)

    @Query("UPDATE food_items SET quantity = :qty WHERE id = :id")
    suspend fun setQuantity(id: Long, qty: Double)

    @Query("DELETE FROM food_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM food_items WHERE quantity <= 0")
    suspend fun deleteDepleted()

    @Query("DELETE FROM food_items")
    suspend fun deleteAll()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_lists ORDER BY createdAtMillis ASC")
    fun observeLists(): Flow<List<ShoppingListEntity>>

    @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY checked ASC, name COLLATE NOCASE ASC")
    fun observeItems(listId: Long): Flow<List<ShoppingItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertList(list: ShoppingListEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ShoppingItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ShoppingItemEntity>)

    @Update
    suspend fun updateItem(item: ShoppingItemEntity)

    @Query("UPDATE shopping_items SET checked = :checked WHERE id = :id")
    suspend fun setChecked(id: Long, checked: Boolean)

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("DELETE FROM shopping_items WHERE listId = :listId AND checked = 1")
    suspend fun deleteChecked(listId: Long)

    @Query("DELETE FROM shopping_lists WHERE id = :id")
    suspend fun deleteList(id: Long)

    @Query("DELETE FROM shopping_lists")
    suspend fun deleteAllLists()

    @Query("SELECT COUNT(*) FROM shopping_lists")
    suspend fun countLists(): Int
}


@Dao
interface CookDao {
    @Query("SELECT * FROM cook_events ORDER BY epochDay ASC, id ASC")
    fun observeAll(): Flow<List<CookEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: CookEventEntity): Long

    @Query("DELETE FROM cook_events WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM cook_events")
    suspend fun count(): Int

    @Query("DELETE FROM cook_events")
    suspend fun deleteAll()
}

@Dao
interface WasteDao {
    @Query("SELECT * FROM waste_events ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<WasteEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: WasteEventEntity): Long

    @Query("DELETE FROM waste_events WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM waste_events")
    suspend fun count(): Int

    @Query("DELETE FROM waste_events")
    suspend fun deleteAll()
}
