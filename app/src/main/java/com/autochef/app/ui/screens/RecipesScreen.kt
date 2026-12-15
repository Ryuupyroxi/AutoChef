package com.autochef.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.autochef.app.domain.DietType
import com.autochef.app.domain.RecipeMatch
import com.autochef.app.domain.RecipeSort
import com.autochef.app.ui.components.EmojiTitleRow
import com.autochef.app.ui.components.MatchBadge

@Composable
fun RecipesScreen(
    state: AutoChefUiState,
    onOpenRecipe: (String) -> Unit,
    onDietChange: (DietType) -> Unit,
    onSortChange: (RecipeSort) -> Unit,
    onReadyOnlyChange: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit
) {
    val filter = state.filter
    val showFitness = state.profile.showFitnessTab
    var sortMenuOpen by remember { mutableStateOf(false) }
    // Untouched-by-user proxy so hidden fitness never silently filters the list.
    val effectiveSorts = if (showFitness) RecipeSort.entries.toList()
        else RecipeSort.entries.filter { it != RecipeSort.HIGHEST_PROTEIN && it != RecipeSort.LOWEST_CALORIES }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("🍳 Recipes for your kitchen", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Ranked by what you already have. ${state.matches.size} match your filters." + if (showFitness) " · Fitness filters on 🏋️" else " · Fitness hidden", 
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            OutlinedTextField(
                value = filter.searchText,
                onValueChange = onSearchChange,
                label = { Text("🔎 Search recipes or ingredients") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DietType.entries.forEach { diet ->
                    FilterChip(
                        selected = filter.diet == diet,
                        onClick = { onDietChange(diet) },
                        label = { Text(diet.label) }
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = filter.readyToCookOnly, onCheckedChange = onReadyOnlyChange)
                    Text("Ready-to-cook only ✅", style = MaterialTheme.typography.bodyMedium)
                }
                Column {
                    OutlinedButton(onClick = { sortMenuOpen = true }) {
                        Text("Sort: ${filter.sort.label} ▾")
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        effectiveSorts.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text(sort.label) },
                                onClick = {
                                    onSortChange(sort)
                                    sortMenuOpen = false
                                }
                            )
                        }
                    }
                }
            }
        }
        if (state.matches.isEmpty()) {
            item {
                Text(
                    "No recipes match those filters yet. Try widening the diet filter, or add more staples to your kitchen inventory.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        items(state.matches, key = { it.recipe.id }) { match ->
            RecipeCard(match) { onOpenRecipe(match.recipe.id) }
        }
    }
}

@Composable
fun RecipeCard(match: RecipeMatch, onClick: () -> Unit) {
    val r = match.recipe
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EmojiTitleRow(
                emoji = r.emoji,
                title = r.title,
                subtitle = "${r.minutes} min · ${r.difficulty} · ${r.cuisine}"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MatchBadge(match)
                Text(
                    "💪 ${r.proteinPerServing.toInt()}g protein · 🔥 ${r.caloriesPerServing.toInt()} kcal",
                    style = MaterialTheme.typography.bodySmall
                )
                if (match.usesExpiringSoon) {
                    Text("⏰ uses expiring food", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (match.missing.isNotEmpty()) {
                Text(
                    "Missing: " + match.missing.joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                )
            }
        }
    }
}
