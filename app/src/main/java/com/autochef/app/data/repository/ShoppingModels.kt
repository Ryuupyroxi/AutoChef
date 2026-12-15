package com.autochef.app.data.repository

/**
 * Shopping domain models (pure Kotlin, no Android types).
 * Kept separate from AutoChefRepository so backup/remote logic stays
 * unit-testable with the local kotlinc gate.
 */
data class ShoppingList(val id: Long, val name: String)

data class ShoppingItem(
    val id: Long, val listId: Long, val name: String, val emoji: String,
    val quantity: Double, val unit: String, val checked: Boolean, val sourceRecipe: String?
)
