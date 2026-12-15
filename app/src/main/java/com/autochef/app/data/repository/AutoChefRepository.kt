package com.autochef.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.autochef.app.data.db.AppDatabase
import com.autochef.app.data.db.CookEventEntity
import com.autochef.app.data.db.WasteEventEntity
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
import com.autochef.app.domain.CookEvent
import com.autochef.app.data.BackupCodec
import com.autochef.app.data.BackupSnapshot
import com.autochef.app.data.remote.HttpRecipeApi
import com.autochef.app.data.remote.OpenFoodFactsProductApi
import com.autochef.app.data.remote.ProductApi
import com.autochef.app.data.remote.RecipeApi
import com.autochef.app.data.remote.RemoteProduct
import com.autochef.app.domain.SeedData
import com.autochef.app.domain.ShoppingListEngine
import com.autochef.app.domain.StorageZone
import com.autochef.app.domain.UserProfile
import com.autochef.app.domain.WasteEvent
import com.autochef.app.domain.WasteReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Single source of truth for inventory, shopping lists and the user profile.
 * Recipes come from the Phase 5 remote seam merged over the offline seed library;
 * barcode products and JSON backup/export also live behind this repository.
 */
class AutoChefRepository(context: Context) {

    private val db = AppDatabase.getInstance(context)

    // Phase 5 seams. Defaults keep the app offline-first: recipe endpoint is
    // blank (seed library only) until Senpai configures a feed; Open Food
    // Facts lookup is used for barcode proposals with stub fallback.
    internal var recipeApi: RecipeApi = HttpRecipeApi()
    internal var productApi: ProductApi = OpenFoodFactsProductApi()
    @Volatile private var cachedRecipes: List<Recipe> = SeedData.recipes
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("auto_chef_profile", Context.MODE_PRIVATE)

    val inventory: Flow<List<FoodItem>> = db.foodItemDao().observeAll().map { rows -> rows.map { it.toDomain() } }
    val shoppingLists: Flow<List<ShoppingList>> =
        db.shoppingDao().observeLists().map { rows -> rows.map { ShoppingList(it.id, it.name) } }

    // ---- Kitchen history (Phase 4: cook streaks + waste stats) ----

    val cookEvents: Flow<List<CookEvent>> =
        db.cookDao().observeAll().map { rows -> rows.map { it.toDomain() } }
    val wasteEvents: Flow<List<WasteEvent>> =
        db.wasteDao().observeAll().map { rows -> rows.map { it.toDomain() } }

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

    /** Record a real cook. Called only from ViewModel.cookRecipe. */
    suspend fun recordCook(event: CookEvent) = withContext(Dispatchers.IO) {
        db.cookDao().insert(event.toEntity())
    }

    /** Record an explicit waste/discard. Plain deleteFood never calls this. */
    suspend fun recordWaste(event: WasteEvent) = withContext(Dispatchers.IO) {
        db.wasteDao().insert(event.toEntity())
    }

    /**
     * Mark an inventory item as wasted: log the waste event, then remove the
     * row. The user chooses the reason in the UI; this never auto-fires.
     */
    suspend fun markWasted(id: Long, reason: WasteReason) = withContext(Dispatchers.IO) {
        val dao = db.foodItemDao()
        val row = dao.getById(id) ?: return@withContext
        val item = row.toDomain()
        db.wasteDao().insert(
            WasteEvent(
                itemName = item.name, emoji = item.emoji, quantity = item.quantity,
                unit = item.unit, category = item.category.name,
                epochDay = LocalDate.now().toEpochDay(), reason = reason
            ).toEntity()
        )
        dao.delete(id)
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

    // ---- Recipes (Phase 5 remote seam over offline seed) ----

    fun allRecipes(): List<Recipe> = cachedRecipes
    fun recipeById(id: String): Recipe? = cachedRecipes.firstOrNull { it.id == id }

    /** Refresh the recipe cache from the remote seam; safe offline (seed fallback). */
    suspend fun refreshRecipes(query: String = "") {
        cachedRecipes = runCatching { recipeApi.fetchRecipes(query) }
            .getOrDefault(SeedData.recipes)
            .ifEmpty { SeedData.recipes }
    }

    /** Barcode lookup behind the product seam; null means use editable stub data. */
    suspend fun lookupProduct(barcode: String): RemoteProduct? =
        runCatching { productApi.lookupBarcode(barcode) }.getOrNull()

    // ---- Backup / export (Phase 5) ----

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val items = inventoryFlowItems()
        val lists = db.shoppingDao().observeLists().first().map { ShoppingList(it.id, it.name) }
        val allItems = mutableListOf<ShoppingItem>()
        lists.forEach { list ->
            allItems += db.shoppingDao().observeItems(list.id).first().map {
                ShoppingItem(it.id, it.listId, it.name, it.emoji, it.quantity, it.unit, it.checked, it.sourceRecipe)
            }
        }
        BackupCodec.encode(
            BackupSnapshot(
                exportedAtEpochDay = LocalDate.now().toEpochDay(),
                profile = loadProfile(),
                inventory = items,
                shoppingLists = lists,
                shoppingItems = allItems,
                cookEvents = db.cookDao().observeAll().first().map { it.toDomain() },
                wasteEvents = db.wasteDao().observeAll().first().map { it.toDomain() }
            )
        )
    }

    /**
     * Restore a backup. This is destructive by design: Senpai must confirm in
     * the UI before calling it. Shopping list ids are remapped to fresh Room
     * ids; inventory/history ids are reset so restored rows never collide.
     */
    suspend fun importBackupJson(json: String): Int = withContext(Dispatchers.IO) {
        val snap = BackupCodec.decode(json)
        db.foodItemDao().deleteAll()
        db.shoppingDao().deleteAllItems()
        db.shoppingDao().deleteAllLists()
        db.cookDao().deleteAll()
        db.wasteDao().deleteAll()

        snap.inventory.forEach { item -> db.foodItemDao().insert(item.copy(id = 0).toEntity()) }
        val listIdMap = mutableMapOf<Long, Long>()
        snap.shoppingLists.forEach { list ->
            val newId = db.shoppingDao().insertList(ShoppingListEntity(name = list.name))
            listIdMap[list.id] = newId
        }
        if (listIdMap.isEmpty()) {
            listIdMap[0L] = db.shoppingDao().insertList(ShoppingListEntity(name = "Weekly Groceries"))
        }
        snap.shoppingItems.forEach { item ->
            val target = listIdMap[item.listId] ?: listIdMap.values.first()
            db.shoppingDao().insertItem(
                ShoppingItemEntity(
                    listId = target, name = item.name, emoji = item.emoji, quantity = item.quantity,
                    unit = item.unit, checked = item.checked, sourceRecipe = item.sourceRecipe
                )
            )
        }
        snap.cookEvents.forEach { e -> db.cookDao().insert(e.copy(id = 0).toEntity()) }
        snap.wasteEvents.forEach { e -> db.wasteDao().insert(e.copy(id = 0).toEntity()) }
        saveProfile(snap.profile)
        snap.inventory.size + snap.shoppingLists.size + snap.shoppingItems.size +
            snap.cookEvents.size + snap.wasteEvents.size
    }

    private suspend fun inventoryFlowItems(): List<FoodItem> =
        db.foodItemDao().observeAll().first().map { it.toDomain() }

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

    private fun CookEventEntity.toDomain() = CookEvent(
        id = id, recipeId = recipeId, recipeTitle = recipeTitle, emoji = emoji,
        epochDay = epochDay, kcalPerServing = kcalPerServing,
        proteinPerServingG = proteinPerServingG, servings = servings,
        usedExpiringSoon = usedExpiringSoon
    )

    private fun CookEvent.toEntity() = CookEventEntity(
        id = id, recipeId = recipeId, recipeTitle = recipeTitle, emoji = emoji,
        epochDay = epochDay, kcalPerServing = kcalPerServing,
        proteinPerServingG = proteinPerServingG, servings = servings,
        usedExpiringSoon = usedExpiringSoon
    )

    private fun WasteEventEntity.toDomain() = WasteEvent(
        id = id, itemName = itemName, emoji = emoji, quantity = quantity, unit = unit,
        category = category, epochDay = epochDay,
        reason = runCatching { WasteReason.valueOf(reason) }.getOrDefault(WasteReason.OTHER)
    )

    private fun WasteEvent.toEntity() = WasteEventEntity(
        id = id, itemName = itemName, emoji = emoji, quantity = quantity, unit = unit,
        category = category, epochDay = epochDay, reason = reason.name
    )

    private fun FoodItem.toEntity() = FoodItemEntity(
        id = id, name = name, emoji = emoji, quantity = quantity, unit = unit,
        category = category.name, zone = zone.name, expiryEpochDay = expiryEpochDay,
        source = source.name, confidence = confidence, notes = notes
    )
}
