package com.autochef.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autochef.app.ui.screens.AddItemScreen
import com.autochef.app.ui.screens.FitnessScreen
import com.autochef.app.ui.screens.HomeScreen
import com.autochef.app.ui.screens.InventoryScreen
import com.autochef.app.ui.screens.ProfileScreen
import com.autochef.app.ui.screens.RecipeDetailScreen
import com.autochef.app.ui.screens.RecipesScreen
import com.autochef.app.ui.screens.ShoppingScreen
import com.autochef.app.ui.theme.AutoChefTheme

private enum class Tab(val label: String, val emoji: String) {
    HOME("Home", "🏠"),
    KITCHEN("Kitchen", "🧊"),
    RECIPES("Recipes", "🍳"),
    FITNESS("Fitness", "🏋️"),
    SHOPPING("Shopping", "🛒"),
    PROFILE("Profile", "👤")
}

/** Tabs always shown; FITNESS joins only when the user enables it. */
private fun visibleTabs(showFitness: Boolean): List<Tab> =
    Tab.entries.filter { it != Tab.FITNESS || showFitness }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoChefTheme {
                AutoChefApp()
            }
        }
    }
}

@Composable
fun AutoChefApp(vm: AutoChefViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.HOME) }
    var selectedRecipeId by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var showAddItem by remember { mutableStateOf(false) }

    // Senpai: hiding the Fitness tab while standing on it must not strand the user.
    LaunchedEffect(state.profile.showFitnessTab) {
        if (!state.profile.showFitnessTab && tab == Tab.FITNESS) tab = Tab.HOME
    }

    val snackHost = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackHost.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackHost) },
        bottomBar = {
            NavigationBar {
                visibleTabs(state.profile.showFitnessTab).forEach { t ->
                    NavigationBarItem(
                        selected = tab == t && selectedRecipeId == null && !showAddItem,
                        onClick = {
                            tab = t
                            selectedRecipeId = null
                            showAddItem = false
                        },
                        icon = {
                            when (t) {
                                Tab.HOME -> Icon(Icons.Filled.Home, contentDescription = t.label)
                                Tab.SHOPPING -> Icon(Icons.Filled.ShoppingCart, contentDescription = t.label)
                                Tab.PROFILE -> Icon(Icons.Filled.Person, contentDescription = t.label)
                                Tab.FITNESS -> Text(t.emoji)
                                else -> Text(t.emoji)
                            }
                        },
                        label = { Text(t.label) }
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val contentModifier = Modifier.padding(padding)

        when {
            showAddItem -> Box(modifier = contentModifier) {
                AddItemScreen(
                    state = state,
                    onBack = { showAddItem = false },
                    onSave = { item -> vm.saveFood(item) },
                    onConfirmDetections = { detected -> vm.confirmDetections(detected) },
                    onDiscardDetections = { vm.discardDetections() },
                    onPhotoUri = { uri -> vm.detectFromPhoto(uri) },
                    onDemoScan = { vm.runDemoScan() },
                    onBarcode = { code -> vm.onBarcodeScanned(code) }
                )
            }

            selectedRecipeId != null -> {
                val match = vm.matchFor(selectedRecipeId!!)
                if (match != null) {
                    RecipeDetailScreen(
                        state = state,
                        match = match,
                        onBack = { selectedRecipeId = null; tab = Tab.RECIPES },
                        onAddMissing = {
                            val listId = state.selectedListId ?: state.shoppingLists.firstOrNull()?.id
                            if (listId != null) vm.addMissingToShopping(listId, match)
                        },
                        onCook = { vm.cookRecipe(match) }
                    )
                } else {
                    Text("Recipe not found.", modifier = contentModifier.padding(androidx.compose.ui.unit.dp(16)))
                }
            }

            else -> when (tab) {
                Tab.HOME -> HomeScreen(
                    state = state,
                    onOpenRecipes = { tab = Tab.RECIPES },
                    onOpenInventory = { tab = Tab.KITCHEN },
                    onOpenRecipe = { selectedRecipeId = it },
                    onAddFood = { showAddItem = true },
                    onOpenFitness = { tab = Tab.FITNESS }
                )
                Tab.KITCHEN -> InventoryScreen(
                    state = state,
                    onAdd = { showAddItem = true },
                    onEdit = { id -> editingId = id; showAddItem = true },
                    onDelete = { id -> vm.deleteFood(id) },
                    onAdjust = { id, delta -> vm.adjustQuantity(id, delta) },
                    onWaste = { id -> vm.markWasted(id) }
                )
                Tab.RECIPES -> RecipesScreen(
                    state = state,
                    onOpenRecipe = { selectedRecipeId = it },
                    onDietChange = { vm.setDiet(it) },
                    onSortChange = { vm.setSort(it) },
                    onReadyOnlyChange = { vm.setReadyOnly(it) },
                    onSearchChange = { vm.setSearch(it) }
                )
                Tab.FITNESS -> FitnessScreen(
                    state = state,
                    onOpenRecipe = { selectedRecipeId = it },
                    onOpenProfile = { tab = Tab.PROFILE },
                    onHideFitness = { vm.setShowFitnessTab(false) }
                )
                Tab.SHOPPING -> ShoppingScreen(
                    state = state,
                    onCreateList = { name -> vm.createList(name) },
                    onAddItem = { listId, name -> vm.addQuickItem(listId, name) },
                    onToggle = { id, checked -> vm.setChecked(id, checked) },
                    onDeleteItem = { id -> vm.deleteShoppingItem(id) },
                    onClearChecked = { listId -> vm.clearChecked(listId) },
                    onMoveCheckedToInventory = { listId -> vm.moveCheckedToInventory(listId) }
                )
                Tab.PROFILE -> ProfileScreen(
                    state = state,
                    onSaveProfile = { p -> vm.updateProfile(p) },
                    onExportBackup = { ready -> vm.exportBackup(ready) },
                    onImportBackup = { json -> vm.importBackup(json) }
                )
            }
        }
    }
}
