package com.autochef.app.domain

/** Storage zones a food item can live in. */
enum class StorageZone(val label: String) {
    FRIDGE("Fridge"),
    FREEZER("Freezer"),
    PANTRY("Pantry"),
    CABINET("Cabinet"),
    COUNTER("Counter")
}

enum class ItemCategory(val label: String) {
    PRODUCE("Produce"),
    PROTEIN("Protein"),
    DAIRY("Dairy"),
    GRAINS("Grains"),
    PANTRY("Pantry"),
    SPICES("Spices"),
    FROZEN("Frozen"),
    BEVERAGES("Beverages"),
    SNACKS("Snacks"),
    OTHER("Other")
}

enum class ItemSource(val label: String) {
    MANUAL("Manual"),
    PHOTO("📷 Photo scan"),
    BARCODE("🔢 Barcode"),
    SHOPPING("🛒 Shopping list")
}

data class FoodItem(
    val id: Long = 0,
    val name: String,
    val emoji: String = "🥫",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val category: ItemCategory = ItemCategory.OTHER,
    val zone: StorageZone = StorageZone.PANTRY,
    val expiryEpochDay: Long? = null,
    val source: ItemSource = ItemSource.MANUAL,
    val confidence: Double? = null, // 0..1 from photo detection
    val notes: String = ""
)

enum class DietType(val label: String) {
    ANY("Any"),
    VEGETARIAN("Vegetarian"),
    VEGAN("Vegan"),
    GLUTEN_FREE("Gluten-Free"),
    KETO("Keto"),
    PALEO("Paleo"),
    HIGH_PROTEIN("High-Protein"),
    LOW_CARB("Low-Carb"),
    MEDITERRANEAN("Mediterranean")
}

enum class FitnessGoal(val label: String) {
    BALANCED("Balanced"),
    MUSCLE_GAIN("Muscle Gain"),
    FAT_LOSS("Fat Loss"),
    MAINTENANCE("Maintenance"),
    ENDURANCE("Endurance")
}

data class UserProfile(
    val diet: DietType = DietType.ANY,
    val goal: FitnessGoal = FitnessGoal.BALANCED,
    val dailyCalorieTarget: Int = 2000,
    val dailyProteinTargetG: Int = 80,
    val allergies: Set<String> = emptySet(),
    val dislikes: Set<String> = emptySet(),
    /** Senpai: fitness stuff lives on its own tab; hide it entirely if unused. */
    val showFitnessTab: Boolean = true
) {
    /** Calories allowed for one of three meals today. */
    val perMealBudget: Int get() = (dailyCalorieTarget / 3).coerceIn(300, 1200)
    val minProteinPerServing: Int get() = when (goal) {
        FitnessGoal.MUSCLE_GAIN, FitnessGoal.ENDURANCE -> 25
        else -> 0
    }
    val maxCaloriesPerServing: Int get() = when (goal) {
        FitnessGoal.FAT_LOSS -> perMealBudget
        else -> Int.MAX_VALUE
    }
    /** Effective daily protein target: explicit field, floored by goal. */
    val effectiveProteinTargetG: Int get() = maxOf(dailyProteinTargetG, when (goal) {
        FitnessGoal.MUSCLE_GAIN -> 140
        FitnessGoal.ENDURANCE -> 110
        FitnessGoal.FAT_LOSS -> 100
        else -> 50
    })
}

data class Nutrition(
    val caloriesKcal: Double = 0.0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    val fiberG: Double = 0.0
) {
    fun perServing(servings: Int): Nutrition {
        val s = servings.coerceAtLeast(1).toDouble()
        return Nutrition(caloriesKcal / s, proteinG / s, carbsG / s, fatG / s, fiberG / s)
    }
}

data class RecipeIngredient(
    val name: String,
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val optional: Boolean = false,
    val emoji: String = "🥫"
)

data class Recipe(
    val id: String,
    val title: String,
    val emoji: String = "🍽️",
    val description: String = "",
    val minutes: Int = 30,
    val servings: Int = 2,
    val difficulty: String = "Easy",
    val cuisine: String = "Home",
    val ingredients: List<RecipeIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val nutrition: Nutrition = Nutrition(),
    val diets: Set<DietType> = emptySet(),
    val tags: Set<String> = emptySet()
) {
    val proteinPerServing: Double get() = nutrition.perServing(servings).proteinG
    val caloriesPerServing: Double get() = nutrition.perServing(servings).caloriesKcal
}

data class RecipeMatch(
    val recipe: Recipe,
    val have: List<RecipeIngredient>,
    val missing: List<RecipeIngredient>,
    /** 0..1 weighted coverage. */
    val score: Double,
    val usesExpiringSoon: Boolean = false
) {
    val percent: Int get() = (score * 100).toInt().coerceIn(0, 100)
}

enum class RecipeSort(val label: String) {
    BEST_MATCH("Best match"),
    FEWEST_MISSING("Fewest missing"),
    QUICKEST("Quickest"),
    HIGHEST_PROTEIN("Highest protein"),
    LOWEST_CALORIES("Lowest calories"),
    EASIEST("Easiest"),
    EXPIRING_SOON("Uses expiring soon")
}

data class RecipeFilter(
    val diet: DietType = DietType.ANY,
    val maxMinutes: Int = Int.MAX_VALUE,
    val maxMissing: Int = Int.MAX_VALUE,
    val minProteinPerServing: Double = 0.0,
    val maxCaloriesPerServing: Double = Double.MAX_VALUE,
    val searchText: String = "",
    val excludeIngredients: Set<String> = emptySet(),
    val readyToCookOnly: Boolean = false,
    val sort: RecipeSort = RecipeSort.BEST_MATCH
)

/** A proposed ingredient coming out of photo/barcode detection, awaiting user confirmation. */
data class DetectedIngredient(
    val name: String,
    val emoji: String = "🥫",
    val confidence: Double = 0.5,
    val category: ItemCategory = ItemCategory.OTHER,
    val zone: StorageZone = StorageZone.PANTRY,
    val source: ItemSource = ItemSource.PHOTO,
    val rawLabel: String = "",
    /** Expiry proposed from label OCR (epoch day) — editable in confirm UI before save. */
    val expiryEpochDay: Long? = null,
    /** Raw date text the proposal came from, shown as a caption in confirm UI. */
    val expiryRaw: String = ""
)
