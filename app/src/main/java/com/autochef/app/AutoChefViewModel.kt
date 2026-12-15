package com.autochef.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.autochef.app.data.repository.AutoChefRepository
import com.autochef.app.data.repository.ShoppingItem
import com.autochef.app.domain.DetectedIngredient
import com.autochef.app.domain.DietType
import com.autochef.app.domain.FoodItem
import com.autochef.app.domain.CookEvent
import com.autochef.app.domain.ExpiryNotice
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.KitchenHistoryEngine
import com.autochef.app.domain.KitchenStats
import com.autochef.app.domain.WasteReason
import com.autochef.app.domain.ItemSource
import com.autochef.app.domain.RecipeFilter
import com.autochef.app.domain.RecipeMatch
import com.autochef.app.domain.RecipeMatcher
import com.autochef.app.domain.RecipeSort
import com.autochef.app.domain.SeedData
import com.autochef.app.domain.StorageZone
import com.autochef.app.domain.UserProfile
import com.autochef.app.vision.BarcodeScanner
import com.autochef.app.vision.IngredientDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.combine as combine5
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class AutoChefUiState(
    val inventory: List<FoodItem> = emptyList(),
    val profile: UserProfile = UserProfile(),
    val filter: RecipeFilter = RecipeFilter(),
    val matches: List<RecipeMatch> = emptyList(),
    val expiringSoon: List<FoodItem> = emptyList(),
    val shoppingLists: List<com.autochef.app.data.repository.ShoppingList> = emptyList(),
    val selectedListId: Long? = null,
    val shoppingItems: List<ShoppingItem> = emptyList(),
    val readyToCookCount: Int = 0,
    val isLoading: Boolean = true,
    val message: String? = null,
    val pendingDetections: List<DetectedIngredient> = emptyList(),
    val detecting: Boolean = false,
    /** Meals cooked this session (kept for detail/back-compat). */
    val todayMeals: List<RecipeMatch> = emptyList(),
    /** Phase 4 persisted kitchen history (real cook/waste events). */
    val kitchenStats: KitchenStats = KitchenStats(),
    val todayCooks: List<CookEvent> = emptyList(),
    val expiryNotices: List<ExpiryNotice> = emptyList(),
    val kcalToday: Double = 0.0,
    val proteinToday: Double = 0.0
)

val AutoChefUiState.hasPersistedTodayCooks: Boolean get() = todayCooks.isNotEmpty()

class AutoChefViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AutoChefRepository(application)

    private val profileFlow = MutableStateFlow(repo.loadProfile())
    private val filterFlow = MutableStateFlow(
        RecipeMatcher.filterFromProfile(repo.loadProfile())
    )

    val uiState: StateFlow<AutoChefUiState> = combine(
        repo.inventory, profileFlow, filterFlow, repo.shoppingLists
    ) { inventory, profile, filter, lists ->
        val matches = RecipeMatcher.matchRecipes(repo.allRecipes(), inventory, filter)
        AutoChefUiState(
            inventory = inventory,
            profile = profile,
            filter = filter,
            matches = matches,
            expiringSoon = repo.expiringSoon(inventory),
            shoppingLists = lists,
            selectedListId = lists.firstOrNull()?.id,
            shoppingItems = emptyList(),
            readyToCookCount = run {
                val all = RecipeMatcher.matchRecipes(repo.allRecipes(), inventory, RecipeFilter())
                all.count { it.score >= 0.999 }
            },
            isLoading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AutoChefUiState(isLoading = true))

    private val _message = MutableStateFlow<String?>(null)
    private val _pendingDetections = MutableStateFlow<List<DetectedIngredient>>(emptyList())
    private val _detecting = MutableStateFlow(false)
    private val _stateShopping = MutableStateFlow<List<ShoppingItem>>(emptyList())
    private val _todayMeals = MutableStateFlow<List<RecipeMatch>>(emptyList())

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            repo.refreshRecipes()
        }
        // Keep shopping items in sync for the selected list.
        viewModelScope.launch {
            combine(repo.inventory, repo.shoppingLists) { _, lists -> lists }
                .collect { lists ->
                    val listId = lists.firstOrNull()?.id ?: return@collect
                    repo.observeItems(listId).collect { items ->
                        _stateShopping.value = items
                    }
                }
        }
    }

    /** Transient detection/message flows collapsed to a single Triple so the
     *  outer combine stays within the 5-flow overload (coroutines 1.8.1). */
    private val transientFlow = combine(_message, _pendingDetections, _detecting) { msg, pending, detecting ->
        Triple(msg, pending, detecting)
    }

    private val historyFlow = combine(repo.cookEvents, repo.wasteEvents) { cooks, wastes -> cooks to wastes }

    /** Full UI state merging DB flows + transient detection/message state + shopping items. */
    val state: StateFlow<AutoChefUiState> = combine5(
        uiState, transientFlow, _stateShopping, _todayMeals, historyFlow
    ) { base, triple, shopItems, todayMeals, history ->
        val (cooks, wastes) = history
        val today = LocalDate.now().toEpochDay()
        val stats = KitchenHistoryEngine.stats(cooks, wastes, today)
        val (kcalT, proteinT) = KitchenHistoryEngine.todayTotals(cooks, today)
        val todayCookEvents = cooks.filter { it.epochDay == today }
        base.copy(
            message = triple.first,
            pendingDetections = triple.second,
            detecting = triple.third,
            shoppingItems = shopItems,
            selectedListId = base.selectedListId ?: base.shoppingLists.firstOrNull()?.id,
            todayMeals = todayMeals,
            kitchenStats = stats,
            todayCooks = todayCookEvents,
            expiryNotices = KitchenHistoryEngine.expiryNotices(base.inventory, today),
            kcalToday = kcalT,
            proteinToday = proteinT
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AutoChefUiState())

    // ---- Profile & filter ----

    fun updateProfile(p: UserProfile) {
        repo.saveProfile(p)
        profileFlow.value = p
        // Keep user-chosen diet/sort in the filter; profile drives the rest.
        filterFlow.value = filterFlow.value.copy(
            diet = p.diet,
            minProteinPerServing = maxOf(filterFlow.value.minProteinPerServing, p.minProteinPerServing.toDouble()),
            maxCaloriesPerServing = if (p.maxCaloriesPerServing == Int.MAX_VALUE) filterFlow.value.maxCaloriesPerServing
            else minOf(filterFlow.value.maxCaloriesPerServing, p.maxCaloriesPerServing.toDouble()),
            excludeIngredients = p.allergies + p.dislikes
        )
    }

    fun setFilter(f: RecipeFilter) { filterFlow.value = f }
    fun setDiet(d: DietType) { filterFlow.value = filterFlow.value.copy(diet = d) }
    fun setSort(s: RecipeSort) { filterFlow.value = filterFlow.value.copy(sort = s) }
    fun setReadyOnly(ready: Boolean) { filterFlow.value = filterFlow.value.copy(readyToCookOnly = ready) }
    fun setSearch(text: String) { filterFlow.value = filterFlow.value.copy(searchText = text) }

    fun resetFilterToProfile() {
        filterFlow.value = RecipeMatcher.filterFromProfile(profileFlow.value)
    }

    // ---- Inventory ----

    fun saveFood(item: FoodItem) = viewModelScope.launch {
        repo.upsertFood(item)
        _message.value = "Saved ${item.name}"
    }

    fun deleteFood(id: Long) = viewModelScope.launch { repo.deleteFood(id) }

    fun adjustQuantity(id: Long, delta: Double) = viewModelScope.launch { repo.adjustQuantity(id, delta) }

    /** Confirm detector proposals → inventory (Photo/Barcode sourced). */
    fun confirmDetections(detected: List<DetectedIngredient>, zoneOverride: StorageZone? = null) =
        viewModelScope.launch {
            detected.forEach { d ->
                repo.upsertFood(
                    FoodItem(
                        name = d.name,
                        emoji = d.emoji,
                        quantity = 1.0,
                        unit = "pc",
                        category = d.category,
                        zone = zoneOverride ?: d.zone,
                        expiryEpochDay = d.expiryEpochDay,
                        source = d.source,
                        confidence = d.confidence
                    )
                )
            }
            _pendingDetections.value = emptyList()
            _message.value = "Added ${detected.size} item(s) from scan 📷"
        }

    fun discardDetections() { _pendingDetections.value = emptyList() }

    // ---- Vision ---- **camera/gallery handled in UI via launchers calling these**

    fun detectFromPhoto(uri: Uri) = viewModelScope.launch {
        _detecting.value = true
        runCatching {
            withContext(Dispatchers.IO) { IngredientDetector.detectFromUri(getApplication(), uri) }
        }.onSuccess { results ->
            _pendingDetections.value = results
            if (results.isEmpty()) _message.value = "No ingredients detected — try manual entry, it's 100% accurate 😉"
        }.onFailure { e ->
            _message.value = "Photo scan failed: ${e.message}. Manual entry still works!"
        }
        _detecting.value = false
    }

    fun runDemoScan() {
        _pendingDetections.value = IngredientDetector.demoScan()
        _message.value = "Demo scan: tap ✓ on what looks right (simulated fridge photo)"
    }

    fun onBarcodeScanned(code: String) = viewModelScope.launch {
        _detecting.value = true
        val product = runCatching { repo.lookupProduct(code) }.getOrNull()
        val item = if (product != null) {
            DetectedIngredient(
                name = product.name,
                emoji = product.emoji,
                confidence = product.confidence,
                category = product.category,
                zone = product.zone,
                source = ItemSource.BARCODE,
                rawLabel = listOf(product.sourceLabel, product.barcode, product.brand)
                    .filter { it.isNotBlank() }.joinToString(" · ")
            )
        } else {
            DetectedIngredient(
                name = BarcodeScanner.placeholderName(code),
                emoji = BarcodeScanner.emojiFor(code),
                confidence = 0.9,
                category = ItemCategory.OTHER,
                zone = StorageZone.PANTRY,
                source = ItemSource.BARCODE,
                rawLabel = code
            )
        }
        _pendingDetections.value = listOf(item)
        _message.value = if (product != null) {
            "Barcode lookup found ${product.name} (${product.sourceLabel}) → review before adding"
        } else {
            "Barcode $code not found online → review/edit the placeholder before adding"
        }
        _detecting.value = false
    }

    // ---- Backup / export (Phase 5) ----

    fun exportBackup(onReady: (String) -> Unit) = viewModelScope.launch {
        runCatching { repo.exportBackupJson() }
            .onSuccess(onReady)
            .onFailure { _message.value = "Backup export failed: ${it.message}" }
    }

    fun importBackup(json: String) = viewModelScope.launch {
        runCatching { repo.importBackupJson(json) }
            .onSuccess { count ->
                profileFlow.value = repo.loadProfile()
                _message.value = "Backup restored: $count record(s) imported 💚"
            }
            .onFailure { _message.value = "Backup import failed: ${it.message}" }
    }

    // ---- Recipes ----

    fun recipeById(id: String) = repo.recipeById(id)

    fun matchFor(recipeId: String): RecipeMatch? {
        val inv = uiState.value.inventory
        val recipe = repo.recipeById(recipeId) ?: return null
        return RecipeMatcher.matchRecipes(listOf(recipe), inv, RecipeFilter()).firstOrNull()
    }


    fun cookRecipe(match: RecipeMatch) = viewModelScope.launch {
        repo.cookRecipe(match.have)
        _todayMeals.value = _todayMeals.value + match
        // Phase 4: persist the real cook event (streaks/totals are derived from this).
        val today = LocalDate.now().toEpochDay()
        val expiringSoonIds = uiState.value
            .expiringSoon
            .map { it.id }
            .toSet()
        val usedExpiring = match.have.any { ing ->
            uiState.value.inventory.any { item ->
                item.id in expiringSoonIds && RecipeMatcher.namesMatch(item.name, ing.name)
            }
        }
        repo.recordCook(
            CookEvent(
                recipeId = match.recipe.id,
                recipeTitle = match.recipe.title,
                emoji = match.recipe.emoji,
                epochDay = today,
                kcalPerServing = match.recipe.caloriesPerServing,
                proteinPerServingG = match.recipe.proteinPerServing,
                servings = match.recipe.servings,
                usedExpiringSoon = usedExpiring
            )
        )
        _message.value = "Cooked ${match.recipe.title}! 🎉 Inventory updated."
    }

    /** Explicit waste/discard (never from a plain typo-delete). */
    fun markWasted(id: Long, reason: WasteReason = WasteReason.EXPIRED) = viewModelScope.launch {
        repo.markWasted(id, reason)
        _message.value = "Logged as wasted — thanks for keeping stats honest! 🗑️"
    }

    /** Senpai opt-out: remove the Fitness tab everywhere (data kept, tab hidden). */
    fun setShowFitnessTab(show: Boolean) = updateProfile(profileFlow.value.copy(showFitnessTab = show))

    // ---- Shopping ----

    fun createList(name: String) = viewModelScope.launch { repo.createList(name) }
    fun deleteList(id: Long) = viewModelScope.launch { repo.deleteList(id) }

    fun addMissingToShopping(listId: Long, match: RecipeMatch) = viewModelScope.launch {
        repo.addMissingToList(listId, match.missing, match.recipe.title)
        _message.value = "Added ${match.missing.size} missing item(s) to your list 🛒"
    }

    fun addQuickItem(listId: Long, name: String) = viewModelScope.launch {
        repo.addItem(listId, name, SeedData.emojiFor(name), 1.0, "pc")
    }

    fun setChecked(itemId: Long, checked: Boolean) = viewModelScope.launch { repo.setChecked(itemId, checked) }
    fun deleteShoppingItem(itemId: Long) = viewModelScope.launch { repo.deleteItem(itemId) }
    fun clearChecked(listId: Long) = viewModelScope.launch { repo.clearChecked(listId) }

    fun moveCheckedToInventory(listId: Long) = viewModelScope.launch {
        repo.moveCheckedToInventory(listId)
        _message.value = "Checked items moved into your kitchen inventory 🏠"
    }

    fun clearMessage() { _message.value = null }
}
