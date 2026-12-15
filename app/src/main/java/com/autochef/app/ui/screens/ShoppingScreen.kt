package com.autochef.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.SeedData
import com.autochef.app.ui.components.SectionTitle

@Composable
fun ShoppingScreen(
    state: AutoChefUiState,
    onCreateList: (String) -> Unit,
    onAddItem: (Long, String) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearChecked: (Long) -> Unit,
    onMoveCheckedToInventory: (Long) -> Unit
) {
    var newItem by remember { mutableStateOf("") }
    var newListName by remember { mutableStateOf("") }
    val listId = state.selectedListId ?: state.shoppingLists.firstOrNull()?.id

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("🛒 Shopping lists", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Add missing ingredients from any recipe, check them off at the store, then move them into your kitchen inventory.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (state.shoppingLists.isNotEmpty() && listId != null) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.shoppingLists.forEach { list ->
                        FilterChip(
                            selected = list.id == listId,
                            onClick = { /* selection managed by ViewModel default; switcher in Phase 2 */ },
                            label = { Text(list.name) }
                        )
                    }
                }
            }
        }

        if (listId == null) {
            item { Text("No shopping lists yet — create your first one below.") }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newItem,
                        onValueChange = { newItem = it },
                        label = { Text("Add item (e.g. milk)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        if (newItem.isNotBlank()) {
                            onAddItem(listId, newItem.trim())
                            newItem = ""
                        }
                    }) { Text("Add") }
                }
            }

            if (state.shoppingItems.isEmpty()) {
                item {
                    Text(
                        "This list is empty. Open a recipe and tap “Add missing ingredients”, or quick-add a staple below.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            items(state.shoppingItems, key = { it.id }) { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = item.checked, onCheckedChange = { onToggle(item.id, it) })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${item.emoji} ${item.name}",
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                        )
                        val meta = buildString {
                            append("${formatQty(item.quantity)} ${item.unit}")
                            item.sourceRecipe?.let { append(" · for: $it") }
                        }
                        Text(meta, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onDeleteItem(item.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onMoveCheckedToInventory(listId) }, modifier = Modifier.weight(1f)) {
                        Text("🏠 Move checked → kitchen")
                    }
                    OutlinedButton(onClick = { onClearChecked(listId) }, modifier = Modifier.weight(1f)) {
                        Text("Clear checked")
                    }
                }
            }
        }

        item { SectionTitle("🧂 Pantry staples — quick add") }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SeedData.pantryStaples.forEach { staple ->
                    FilterChip(
                        selected = false,
                        onClick = { if (listId != null) onAddItem(listId, staple.name) },
                        label = { Text("${staple.emoji} ${staple.name}") }
                    )
                }
            }
        }

        item { SectionTitle("➕ New list") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("List name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    if (newListName.isNotBlank()) {
                        onCreateList(newListName.trim())
                        newListName = ""
                    }
                }) { Text("Create") }
            }
        }
    }
}
