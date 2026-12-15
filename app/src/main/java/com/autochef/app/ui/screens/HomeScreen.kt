package com.autochef.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.RecipeMatch
import com.autochef.app.ui.components.MatchBadge
import com.autochef.app.ui.components.SectionTitle
import com.autochef.app.ui.components.StatCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    state: AutoChefUiState,
    onOpenRecipes: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenRecipe: (String) -> Unit,
    onAddFood: () -> Unit,
    onOpenFitness: () -> Unit = {}
) {
    val topMatch = state.matches.firstOrNull { it.score > 0 }
    val fmt = DateTimeFormatter.ofPattern("MMM d")
    // Fitness stat only when the tab is enabled (Senpai: hideable dogfood).
    val showFitnessStat = state.profile.showFitnessTab
    val kcalToday = state.todayMeals.sumOf { it.recipe.caloriesPerServing }
    val proteinToday = state.todayMeals.sumOf { it.recipe.proteinPerServing }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("👋 Hey, hungry?", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Let's turn what's in your kitchen into dinner.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    title = "IN STOCK",
                    value = "${state.inventory.size}",
                    subtitle = "items tracked",
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "EXPIRING SOON",
                    value = "${state.expiringSoon.size}",
                    subtitle = "use within 3 days",
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "READY TO COOK",
                    value = "${state.readyToCookCount}",
                    subtitle = "recipes at 100%",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (showFitnessStat) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenFitness)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("🏋️ Fitness today", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "🔥 ${kcalToday.toInt()} / ${state.profile.dailyCalorieTarget} kcal   ·   💪 ${proteinToday.toInt()}g / ${state.profile.effectiveProteinTargetG}g protein",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Tap for goal picks →",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
        if (state.expiringSoon.isNotEmpty()) {
            item { SectionTitle("⏰ Use these before they go bad") }
            items(state.expiringSoon, key = { "exp-${it.id}" }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${item.emoji} ${item.name}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            item.expiryEpochDay?.let { "by ${fmt.format(LocalDate.ofEpochDay(it))}" } ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        if (topMatch != null) {
            item { SectionTitle("🍽️ Cook tonight") }
            item {
                TopMatchCard(match = topMatch, onClick = { onOpenRecipe(topMatch.recipe.id) })
            }
        }
        item { SectionTitle("Quick actions") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onOpenRecipes, modifier = Modifier.weight(1f)) { Text("Find recipes") }
                OutlinedButton(onClick = onOpenInventory, modifier = Modifier.weight(1f)) { Text("My kitchen") }
            }
        }
        item {
            OutlinedButton(onClick = onAddFood, modifier = Modifier.fillMaxWidth()) {
                Text("📷 Scan fridge or add an item")
            }
        }
        item {
            Text(
                "Tip: recipes ranked Best match use what you already own first — less waste, fewer trips to the store.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun TopMatchCard(match: RecipeMatch, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${match.recipe.emoji} ${match.recipe.title}", style = MaterialTheme.typography.titleLarge)
            Text(
                "${match.recipe.minutes} min · ${match.recipe.difficulty} · ${match.recipe.cuisine}",
                style = MaterialTheme.typography.bodySmall
            )
            MatchBadge(match)
            if (match.missing.isNotEmpty()) {
                Text(
                    "Missing: " + match.missing.joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
