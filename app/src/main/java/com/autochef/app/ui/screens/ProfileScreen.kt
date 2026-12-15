package com.autochef.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.DietType
import com.autochef.app.domain.FitnessGoal
import com.autochef.app.domain.UserProfile
import com.autochef.app.ui.components.SectionTitle

@Composable
fun ProfileScreen(
    state: AutoChefUiState,
    onSaveProfile: (UserProfile) -> Unit
) {
    val profile = state.profile
    var diet by remember(profile.diet) { mutableStateOf(profile.diet) }
    var goal by remember(profile.goal) { mutableStateOf(profile.goal) }
    var calories by remember(profile.dailyCalorieTarget) { mutableStateOf(profile.dailyCalorieTarget.toString()) }
    var protein by remember(profile.dailyProteinTargetG) { mutableStateOf(profile.dailyProteinTargetG.toString()) }
    var showFitness by remember(profile.showFitnessTab) { mutableStateOf(profile.showFitnessTab) }
    var allergies by remember(profile.allergies) { mutableStateOf(profile.allergies.joinToString(", ")) }
    var dislikes by remember(profile.dislikes) { mutableStateOf(profile.dislikes.joinToString(", ")) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("👤 Your profile", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Auto Chef uses this to filter recipes and nudge suggestions toward your goals.",
            style = MaterialTheme.typography.bodyMedium
        )

        SectionTitle("🥗 Diet preference")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DietType.entries.forEach { d ->
                FilterChip(selected = diet == d, onClick = { diet = d }, label = { Text(d.label) })
            }
        }

        SectionTitle("🏋️ Fitness goal")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FitnessGoal.entries.forEach { g ->
                FilterChip(selected = goal == g, onClick = { goal = g }, label = { Text(g.label) })
            }
        }
        Text(
            when (goal) {
                FitnessGoal.MUSCLE_GAIN, FitnessGoal.ENDURANCE ->
                    "We’ll favour recipes with ≥25g protein per serving."
                FitnessGoal.FAT_LOSS ->
                    "We’ll cap suggested meals near your per-meal calorie budget."
                else -> "Balanced picks — no hard nutrition limits."
            },
            style = MaterialTheme.typography.bodySmall
        )

        OutlinedTextField(
            value = protein,
            onValueChange = { protein = it.filter { c -> c.isDigit() } },
            label = { Text("Daily protein target (g)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        SectionTitle("🏋️ Fitness tab")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Show Fitness tab", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Off = the 🏋️ tab, fitness filters and Home stats all disappear. Your data stays saved; flip back anytime.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = showFitness, onCheckedChange = { showFitness = it })
        }

        OutlinedTextField(
            value = calories,
            onValueChange = { calories = it.filter { c -> c.isDigit() } },
            label = { Text("Daily calorie target (kcal)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = allergies,
            onValueChange = { allergies = it },
            label = { Text("Allergies (comma separated, e.g. peanuts, shellfish)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = dislikes,
            onValueChange = { dislikes = it },
            label = { Text("Dislikes (comma separated)") },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Allergies & dislikes immediately hide recipes containing them.",
            style = MaterialTheme.typography.bodySmall
        )

        Button(
            onClick = {
                onSaveProfile(
                    profile.copy(
                        diet = diet,
                        goal = goal,
                        dailyCalorieTarget = calories.toIntOrNull()?.takeIf { it in 800..6000 } ?: 2000,
                        dailyProteinTargetG = protein.toIntOrNull()?.takeIf { it in 10..400 } ?: 80,
                        showFitnessTab = showFitness,
                        allergies = allergies.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet(),
                        dislikes = dislikes.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save profile ✓") }
    }
}
