package com.autochef.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.FitnessGoal
import com.autochef.app.ui.components.MatchBadge
import com.autochef.app.ui.components.SectionTitle

/**
 * Fitness tab — lives entirely behind [UserProfile.showFitnessTab].
 * When Senpai hides it, MainActivity removes the tab and this screen is
 * never composed. [onHideFitness] offers a one-tap opt-out from here too.
 *
 * MVP data: today's totals come from meals cooked this session (honest
 * "so far" math, not fabricated history). The matching recipes are real
 * goal-filtered picks from the same RecipeMatcher the Recipes tab uses.
 */
@Composable
fun FitnessScreen(
    state: AutoChefUiState,
    onOpenRecipe: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onHideFitness: () -> Unit
) {
    val profile = state.profile
    val goalPicks = state.matches
        .filter { m ->
            val ps = m.recipe.proteinPerServing
            val kc = m.recipe.caloriesPerServing
            when (profile.goal) {
                FitnessGoal.MUSCLE_GAIN, FitnessGoal.ENDURANCE -> ps >= 25
                FitnessGoal.FAT_LOSS -> kc <= profile.perMealBudget
                else -> true
            }
        }
        .take(6)

    val logged = state.todayMeals
    val kcal = state.kcalToday
    val protein = state.proteinToday
    val stats = state.kitchenStats

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("🏋️ Fitness kitchen", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Goal: ${profile.goal.label} · ${profile.diet.label} · cooking your way, one plate at a time.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Today so far (from meals you cooked here)", style = MaterialTheme.typography.titleSmall)
                    ProgressRow(
                        label = "Calories",
                        valueText = "${kcal.toInt()} / ${profile.dailyCalorieTarget} kcal",
                        fraction = if (profile.dailyCalorieTarget > 0) kcal / profile.dailyCalorieTarget else 0.0
                    )
                    ProgressRow(
                        label = "Protein",
                        valueText = "${protein.toInt()}g / ${profile.effectiveProteinTargetG}g",
                        fraction = if (profile.effectiveProteinTargetG > 0) protein / profile.effectiveProteinTargetG else 0.0
                    )
                    Text(
                        if (logged.isEmpty())
                            "No meals logged yet today — cook something below and it lands here automatically. Senpai, even a 10-minute omelette counts! 🍳"
                        else
                            "Logged ${logged.size} meal(s) today. ${encouragement(profile.goal, kcal, protein, profile)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🔥 Cook streaks & kitchen history", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Current streak: ${stats.currentCookStreakDays} day(s) · Longest: ${stats.longestCookStreakDays} · Cooks (30d): ${stats.cooksLast30Days}/${stats.totalCooks} total",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (stats.wasteEventsLast30Days > 0) {
                        Text(
                            "Waste (30d): ${stats.wasteEventsLast30Days} event(s) · " +
                                stats.wasteByReason.entries.joinToString(", ") { "${it.key.label}: ${it.value}" } +
                                if (stats.topWastedNames.isNotEmpty()) " · Most wasted: " + stats.topWastedNames.joinToString(", ") { "${it.first} ×${it.second}" } else "",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text("No waste logged in the last 30 days — sugoi, Senpai! 💚", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (logged.isNotEmpty()) {
            item { SectionTitle("🍽️ Today's cooked meals") }
            items(logged, key = { "today-${it.recipe.id}" }) { m ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${m.recipe.emoji} ${m.recipe.title}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "🔥 ${m.recipe.caloriesPerServing.toInt()} kcal · 💪 ${m.recipe.proteinPerServing.toInt()}g protein",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item { SectionTitle("🎯 Best picks for your goal") }
        if (goalPicks.isEmpty()) {
            item {
                Text(
                    "No recipes hit your ${profile.goal.label} target with the current filters. " +
                        "Loosen filters on the Recipes tab or add protein staples to your kitchen.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        items(goalPicks, key = { "goal-${it.recipe.id}" }) { match ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${match.recipe.emoji} ${match.recipe.title}", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MatchBadge(match)
                        Text(
                            "💪 ${match.recipe.proteinPerServing.toInt()}g · 🔥 ${match.recipe.caloriesPerServing.toInt()} kcal/serving",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(onClick = { onOpenRecipe(match.recipe.id) }) { Text("View recipe") }
                }
            }
        }

        item { Spacer(Modifier.height(4.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenProfile, modifier = Modifier.weight(1f)) {
                    Text("⚙️ My goal & targets")
                }
                OutlinedButton(onClick = onHideFitness, modifier = Modifier.weight(1f)) {
                    Text("🙈 Hide fitness tab")
                }
            }
            Text(
                "Changed your mind? Re-enable anytime in Profile → “Show Fitness tab”. " +
                    "Hidden = the tab, fitness filters and stats all disappear. Your data stays saved.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ProgressRow(label: String, valueText: String, fraction: Double) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(valueText, style = MaterialTheme.typography.bodyMedium)
        }
        LinearProgressIndicator(
            progress = { fraction.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun encouragement(
    goal: FitnessGoal, kcal: Double, protein: Double,
    profile: com.autochef.app.domain.UserProfile
): String = when (goal) {
    FitnessGoal.MUSCLE_GAIN, FitnessGoal.ENDURANCE ->
        if (protein >= profile.effectiveProteinTargetG * 0.8) "Protein target nearly crushed — sugoi, Senpai! 💪"
        else "Keep stacking protein-rich meals — you're building something. 🔨"
    FitnessGoal.FAT_LOSS ->
        if (kcal <= profile.dailyCalorieTarget) "Under budget and still fed? That's the whole game. 🔥"
        else "Over a bit today — tomorrow's a fresh budget, no guilt-trip from me. 🌱"
    else -> "Balanced plate, balanced day. Keep cooking what you have! 🍳"
}
