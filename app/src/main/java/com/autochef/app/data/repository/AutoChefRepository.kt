package com.autochef.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.autochef.app.data.db.AppDatabase
import com.autochef.app.data.db.FoodItemEntity
import com.autochef.app.data.db.ShoppingItemEntity
import com.autochef.app.data.db.ShoppingListEntity
import com.autochef.app.domain.DietType
import com.autochef.app.domain.FoodItem
import com.autochef.app.domain.FitnessGoal
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.ItemSource
import com.autochef.app.domain.PreparedShoppingItem
import com.autochef.app.domain.Recipe
import com.autochef.app.domain.IngredientTaxonomy
import com.autochef.app.domain.RecipeIngredient
import com.autochef.app.domain.RecipeMatcher
import com.autochef.app.domain.SeedData
import com.autochef.app.domain.ShoppingListEngine
import com.autochef.app.domain.StorageZone
import com.autochef.app.domain.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class ShoppingList(val id: Long, val name: String)
data class ShoppingItem(
    val id: Long, val listId: Long, val name: String, val emoji: String,
    val quantity: Double, val unit: String, val checked: Boolean, val sourceRecipe: String?
)

/**
 * Single source of truth for inventory, shopping lists and the user profile.
 * Recipes come from the offline seed library (Phase 5: remote API behind this seam).
 */
class AutoChefRepository(context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("auto_chef_profile", Context.MODE_PRIVATE)

    val inventory: Flow<List<FoodItem>> = db.foodItemDao().observeAll().map { rows -> rows.map { it.toDomain() } }
    val shoppingLists: Flow<List<ShoppingList>> =
        db.shoppingDao().observeLists().map { rows -> rows.map { ShoppingList(it.id, it.name) } }

    /**
     * Seed first-run data. Safe to call on every start: only seeds when the
     * inventory is empty and a default shopping list when none exists.
     */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val dao = db.foodItemDao()
        if (dao.observeAll().first().isEmpty()) {
            SeedData.starterInventory().forEach { dao.insert(it.toEntity()) }
        }
        val shop = db.shoppingDao()
        if (shop.countLists() == 0) {
            shop.insertList(ShoppingListEntity(name = "Weekly Groceries"))
        }
    }

    // ---- Profile (SharedPreferences: tiny, no migration burden) ----

    fun loadProfile(): UserProfile {
        val diet = runCatching { DietType.valueOf(prefs.getString("diet", DietType.ANY.name) ?: DietType.ANY.name) }
            .getOrDefault(DietType.ANY)
        val goal = runCatching { FitnessGoal.valueOf(prefs.getString("goal", FitnessGoal.BALANCED.name) ?: FitnessGoal.BALANCED.name) }
            .getOrDefault(FitnessGoal.BALANCED)
        return UserProfile(
            diet = diet,
            goal = goal,
            dailyCalorieTarget = prefs.getInt("calories", 2000),
            dailyProteinTargetG = prefs.getInt("protein_g", 80),
            allergies = prefs.getStringSet("allergies", emptySet()).orEmpty().toSet(),
            dislikes = prefs.getStringSet("dislikes", emptySet()).orEmpty().toSet(),
            showFitnessTab = prefs.getBoolean("show_fitness_tab", true)
        )
    }

    fun saveProfile(p: UserProfile) {
        prefs.edit()
            .putString("diet", p.diet.name)
            .putString("goal", p.goal.name)
            .putInt("calories", p.dailyCalorieTarget)
            .putInt("protein_g", p.dailyProteinTargetG)
            .putBoolean("show_fitness_tab", p.showFitnessTab)
            .putStringSet("allergies", p.allergies)
            .putStringSet("dislikes", p.dislikes)
            .apply()
    }

    // ---- Inventory ----

    suspend fun upsertFood(item: FoodItem) = withContext(Dispatchers.IO) {
        if (item.id == 0L) db.foodItemDao().insert(item.toEntity())
        else db.foodItemDao().update(item.toEntity())
    }

    suspend fun deleteFood(id: Long) = withContext(Dispatchers.IO) { db.foodItemDao().delete(id) }

    suspend fun adjustQuantity(id: Long, delta: Double) = withContext(Dispatchers.IO) {
        val dao = db.foodItemDao()
        val current = dao.getById(id) ?: return@withContext
        val next = (current.quantity + delta).coerceAtLeast(0.0)
        if (next == 0.0) dao.delete(id) else dao.setQuantity(id, next)
    }

    /**
     * Decrement stock for ingredients actually used in a cooked recipe.
     * Same-unit and same-family quantities convert into the inventory row's
     * unit (canonical density for weight↔volume); unconvertible rows fall
     * back to presence-only decrement of the raw numbers, never below zero.
     */
    suspend fun cookRecipe(matchHave: List<RecipeIngredient>) = withContext(Dispatchers.IO) {
        val dao = db.foodItemDao()
        val all = dao.observeAll().first().map { it.toDomain() }
        matchHave.forEach { ing ->
            val hit = all.firstOrNull { RecipeMatcher.namesMatch(it.name, ing.name) }
            if (hit != null) {
                val canonical = IngredientTaxonomy.canonicalKey(ing.name)
                val needed = IngredientTaxonomy.convert(ing.quantity, ing.unit, hit.unit, canonical) ?: ing.quantity
                val next = (hit.quantity - needed).coerceAtLeast(0.0)
                if (next <= 0.0) dao.delete(hit.id) else dao.setQuantity(hit.id, next)
            }
        }
        dao.deleteDepleted()
    }

    // ---- Shopping ----

    fun observeItems(listId: Long): Flow<List<ShoppingItem>> =
        db.shoppingDao().observeItems(listId).map { rows ->
            rows.map { ShoppingItem(it.id, it.listId, it.name, it.emoji, it.quantity, it.unit, it.checked, it.sourceRecipe) }
        }

    suspend fun createList(name: String): Long = withContext(Dispatchers.IO) {
        db.shoppingDao().insertList(ShoppingListEntity(name = name))
    }

    suspend fun deleteList(id: Long) = withContext(Dispatchers.IO) { db.shoppingDao().deleteList(id) }

    suspend fun addItem(listId: Long, name: String, emoji: String, qty: Double, unit: String, sourceRecipe: String? = null) =
        withContext(Dispatchers.IO) {
            db.shoppingDao().insertItem(
                ShoppingItemEntity(listId = listId, name = name, emoji = emoji, quantity = qty, unit = unit, sourceRecipe = sourceRecipe)
            )
        }

    suspend fun setChecked(itemId: Long, checked: Boolean) = withContext(Dispatchers.IO) {
        db.shoppingDao().setChecked(itemId, checked)
    }

    suspend fun deleteItem(itemId: Long) = withContext(Dispatchers.IO) { db.shoppingDao().deleteItem(itemId) }

    suspend fun clearChecked(listId: Long) = withContext(Dispatchers.IO) { db.shoppingDao().deleteChecked(listId) }

    /** Add a recipe's missing ingredients to a list, merging duplicates by normalized name+unit. */
    suspend fun addMissingToList(listId: Long, missing: List<RecipeIngredient>, recipeTitle: String) =
        withContext(Dispatchers.IO) {
            val dao = db.shoppingDao()
            val existing = dao.observeItems(listId).first()
                .map { PreparedShoppingItem(it.name, it.emoji, it.quantity, it.unit, it.sourceRecipe) }
            val incoming = ShoppingListEngine.itemsFromMissing(missing, recipeTitle)
            val merged = ShoppingListEngine.merge(existing, incoming)
            // Rewrite the unchecked-set cleanly: delete checked already handled elsewhere; upsert merged.
            val entities = merged.map { p ->
                val match = existing.firstOrNull {
                    RecipeMatcher.normalizeName(it.name) == RecipeMatcher.normalizeName(p.name) && it.unit.equals(p.unit, true)
                }
                ShoppingItemEntity(
                    id = match?.id ?: 0L, listId = listId, name = p.name, emoji = p.emoji,
                    quantity = p.quantity, unit = p.unit, checked = match?.checked ?: false,
                    sourceRecipe = p.sourceRecipe
                )
            }
            dao.insertItems(entities)
        }

    /** Move checked shopping items into inventory (asks caller for zone via default PANTRY). */
    suspend fun moveCheckedToInventory(listId: Long, zone: StorageZone = StorageZone.PANTRY) = withContext(Dispatchers.IO) {
        val shop = db.shoppingDao()
        val food = db.foodItemDao()
        val items = shop.observeItems(listId).first().filter { it.checked }
        items.forEach { item ->
            food.insert(
                FoodItemEntity(
                    name = item.name, emoji = item.emoji, quantity = item.quantity, unit = item.unit,
                    category = ItemCategory.OTHER.name, zone = zone.name, source = ItemSource.SHOPPING.name
                )
            )
        }
        shop.deleteChecked(listId)
    }

    // ---- Recipes (offline seed for MVP) ----

    fun allRecipes(): List<Recipe> = SeedData.recipes
    fun recipeById(id: String): Recipe? = SeedData.recipes.firstOrNull { it.id == id }

    fun expiringSoon(items: List<FoodItem>, days: Int = 3): List<FoodItem> {
        val today = LocalDate.now().toEpochDay()
        return items.filter { it.expiryEpochDay != null && it.expiryEpochDay in today..(today + days) }
            .sortedBy { it.expiryEpochDay }
    }

    // ---- Mapping ----

    private fun FoodItemEntity.toDomain() = FoodItem(
        id = id, name = name, emoji = emoji, quantity = quantity, unit = unit,
        category = runCatching { ItemCategory.valueOf(category) }.getOrDefault(ItemCategory.OTHER),
        zone = runCatching { StorageZone.valueOf(zone) }.getOrDefault(StorageZone.PANTRY),
        expiryEpochDay = expiryEpochDay,
        source = runCatching { ItemSource.valueOf(source) }.getOrDefault(ItemSource.MANUAL),
        confidence = confidence, notes = notes
    )

    private fun FoodItem.toEntity() = FoodItemEntity(
        id = id, name = name, emoji = emoji, quantity = quantity, unit = unit,
        category = category.name, zone = zone.name, expiryEpochDay = expiryEpochDay,
        source = source.name, confidence = confidence, notes = notes
    )
}
