package com.autochef.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "food_items")
data class FoodItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String = "🥫",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val category: String = "OTHER",
    val zone: String = "PANTRY",
    val expiryEpochDay: Long? = null,
    val source: String = "MANUAL",
    val confidence: Double? = null,
    val notes: String = ""
)

@Entity(tableName = "shopping_lists")
data class ShoppingListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "shopping_items")
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val name: String,
    val emoji: String = "🛒",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val checked: Boolean = false,
    val sourceRecipe: String? = null
)


/** Phase 4: one real cook event (recorded by ViewModel.cookRecipe only). */
@Entity(tableName = "cook_events")
data class CookEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: String,
    val recipeTitle: String,
    val emoji: String = "🍽️",
    val epochDay: Long,
    val kcalPerServing: Double = 0.0,
    val proteinPerServingG: Double = 0.0,
    val servings: Int = 1,
    val usedExpiringSoon: Boolean = false
)

/** Phase 4: one explicit waste/discard event (never from a plain delete). */
@Entity(tableName = "waste_events")
data class WasteEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemName: String,
    val emoji: String = "🥫",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val category: String = "OTHER",
    val epochDay: Long,
    val reason: String = "OTHER"
)
