package com.autochef.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.FoodItem
import com.autochef.app.domain.StorageZone
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun InventoryScreen(
    state: AutoChefUiState,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAdjust: (Long, Double) -> Unit,
    onWaste: (Long) -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    var zoneFilter by remember { mutableStateOf<StorageZone?>(null) }

    val filtered = state.inventory
        .filter { zoneFilter == null || it.zone == zoneFilter }
        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
    val grouped = filtered.groupBy { it.zone }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add item")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("🏠 My Kitchen", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Your running inventory. Recipes match against this list.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("🔎 Search ingredients") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = zoneFilter == null,
                        onClick = { zoneFilter = null },
                        label = { Text("All") }
                    )
                    StorageZone.entries.forEach { zone ->
                        FilterChip(
                            selected = zoneFilter == zone,
                            onClick = { zoneFilter = if (zoneFilter == zone) null else zone },
                            label = { Text(zone.label) }
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        "Nothing here yet. Tap + or scan a fridge photo to start your inventory!",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            grouped.forEach { (zone, items) ->
                item(key = "zone-$zone") {
                    Text("${zoneIcon(zone)} ${zone.label} (${items.size})", style = MaterialTheme.typography.titleMedium)
                }
                items(items, key = { it.id }) { item ->
                    InventoryRow(item, onEdit = { onEdit(item.id) }, onDelete = { onDelete(item.id) }, onAdjust = { onAdjust(item.id, it) }, onWaste = { onWaste(item.id) })
                }
            }
        }
    }
}

@Composable
private fun InventoryRow(item: FoodItem, onEdit: () -> Unit, onDelete: () -> Unit, onAdjust: (Double) -> Unit, onWaste: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    val expired = item.expiryEpochDay != null && item.expiryEpochDay < today
    val soon = item.expiryEpochDay != null && item.expiryEpochDay in today..(today + 3)
    val fmt = DateTimeFormatter.ofPattern("MMM d")

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(item.emoji, style = MaterialTheme.typography.titleLarge)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.name + if (expired) " ⚠️ expired" else if (soon) " ⏰" else "",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                val expiryText = item.expiryEpochDay?.let { " · use by ${fmt.format(LocalDate.ofEpochDay(it))}" } ?: ""
                val sourceText = if (item.source.name != "MANUAL") " · ${item.source.label}" else ""
                Text(
                    "${formatQty(item.quantity)} ${item.unit} · ${item.category.label}$expiryText$sourceText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
            }
            IconButton(onClick = { onAdjust(-1.0) }) { Text("−", style = MaterialTheme.typography.titleMedium) }
            Text(formatQty(item.quantity), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = { onAdjust(1.0) }) { Icon(Icons.Filled.Add, contentDescription = "Increase") }
            IconButton(onClick = onEdit) { Text("✏️") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error) }
            IconButton(onClick = onWaste) { Text("🗑️") }
        }
    }
}

fun formatQty(q: Double): String =
    if (q == q.toInt().toDouble()) q.toInt().toString() else "%.1f".format(q)

fun zoneIcon(zone: StorageZone): String = when (zone) {
    StorageZone.FRIDGE -> "❄️"
    StorageZone.FREEZER -> "🧊"
    StorageZone.PANTRY -> "🥫"
    StorageZone.CABINET -> "🗄️"
    StorageZone.COUNTER -> "🍞"
}
