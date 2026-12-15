package com.autochef.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

@Composable
fun RecipeDetailScreen(
    state: AutoChefUiState,
    match: RecipeMatch,
    onBack: () -> Unit,
    onAddMissing: () -> Unit,
    onCook: () -> Unit
) {
    val r = match.recipe
    val perServing = r.nutrition.perServing(r.servings)
    val defaultList = state.shoppingLists.firstOrNull()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OutlinedButton(onClick = onBack) { Text("← Back to recipes") }
        Text("${r.emoji} ${r.title}", style = MaterialTheme.typography.headlineMedium)
        if (r.description.isNotBlank()) {
            Text(r.description, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MatchBadge(match)
            Text(
                "⏱ ${r.minutes} min · 🍽 ${r.servings} servings · ${r.difficulty} · ${r.cuisine}",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (r.diets.isNotEmpty()) {
            Text(
                "Diets: " + r.diets.joinToString(", ") { it.label },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Nutrition per serving", style = MaterialTheme.typography.titleSmall)
                Text(
                    "🔥 ${perServing.caloriesKcal.toInt()} kcal   💪 ${perServing.proteinG.toInt()}g protein   " +
                        "🍞 ${perServing.carbsG.toInt()}g carbs   🧈 ${perServing.fatG.toInt()}g fat   🌾 ${perServing.fiberG.toInt()}g fiber",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        SectionTitle("Ingredients — what you have")
        match.have.forEach { ing ->
            Text("✅ ${ing.emoji} ${ing.name} — ${formatQty(ing.quantity)} ${ing.unit}${if (ing.optional) " (optional)" else ""}",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (match.missing.isNotEmpty()) {
            SectionTitle("🛒 Still need")
            match.missing.forEach { ing ->
                Text("⬜ ${ing.emoji} ${ing.name} — ${formatQty(ing.quantity)} ${ing.unit}${if (ing.optional) " (optional)" else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
        } else {
            Text("🎉 You have everything! Nothing missing.", style = MaterialTheme.typography.bodyMedium)
        }

        SectionTitle("Steps")
        r.steps.forEachIndexed { idx, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${idx + 1}.", style = MaterialTheme.typography.titleSmall)
                Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }

        if (match.missing.isNotEmpty() && defaultList != null) {
            Button(onClick = onAddMissing, modifier = Modifier.fillMaxWidth()) {
                Text("🛒 Add ${match.missing.size} missing to “${defaultList.name}”")
            }
        }
        Button(onClick = onCook, modifier = Modifier.fillMaxWidth()) {
            Text("🍳 Cook it — update my inventory")
        }
    }
}
