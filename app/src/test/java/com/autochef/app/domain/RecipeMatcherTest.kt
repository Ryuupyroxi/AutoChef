package com.autochef.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * JVM unit tests for the pure-Kotlin match engine (CI: testDebugUnitTest).
 * No Android dependencies — these run anywhere kotlinc + JUnit do.
 */
class RecipeMatcherTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 15)

    private fun item(name: String, qty: Double = 1.0, daysUntilExpiry: Long? = null) = FoodItem(
        name = name, quantity = qty,
        expiryEpochDay = daysUntilExpiry?.let { today.plusDays(it).toEpochDay() }
    )

    private fun recipe(
        id: String = "r1", minutes: Int = 20, difficulty: String = "Easy",
        ingredients: List<RecipeIngredient>,
        nutrition: Nutrition = Nutrition(600.0, 40.0, 50.0, 20.0, 5.0), // 300kcal/20g protein per serving @2
        servings: Int = 2,
        diets: Set<DietType> = emptySet()
    ) = Recipe(
        id = id, title = "Test $id", minutes = minutes, servings = servings,
        difficulty = difficulty, ingredients = ingredients, nutrition = nutrition, diets = diets
    )

    // ---- name matching ----

    @Test fun tokens_singularizes() {
        assertTrue(RecipeMatcher.tokens("Tomatoes").contains("tomato"))
        assertTrue(RecipeMatcher.tokens("Berries").contains("berry"))
        assertTrue(RecipeMatcher.tokens("Peaches").contains("peach"))
    }

    @Test fun namesMatch_eggDoesNotMatchEggplant() {
        assertFalse(RecipeMatcher.namesMatch("egg", "eggplant"))
        assertTrue(RecipeMatcher.namesMatch("eggs", "egg"))
    }

    @Test fun namesMatch_pluralsAndSynonyms() {
        assertTrue(RecipeMatcher.namesMatch("tomatoes", "Tomato"))
        assertTrue(RecipeMatcher.namesMatch("Heavy cream", "cream"))
        assertTrue(RecipeMatcher.namesMatch("Green onions", "scallions"))
        assertTrue(RecipeMatcher.namesMatch("yogurt", "yoghurt"))
    }

    @Test fun namesMatch_unrelated() {
        assertFalse(RecipeMatcher.namesMatch("milk", "bread"))
        assertFalse(RecipeMatcher.namesMatch("chicken breast", "beef steak"))
    }

    // ---- scoring ----

    @Test fun score_fullCoverage() {
        val r = recipe(ingredients = listOf(
            RecipeIngredient("Eggs"), RecipeIngredient("Milk"), RecipeIngredient("Butter")
        ))
        val m = RecipeMatcher.matchRecipes(listOf(r), listOf(item("eggs"), item("milk"), item("butter")),
            RecipeFilter(), today).single()
        assertEquals(1.0, m.score, 0.001)
        assertEquals(3, m.have.size); assertEquals(0, m.missing.size)
    }

    @Test fun score_optionalWeightsQuarter() {
        // 2 required have=2.0, 1 optional missing=0.25 → 2/2.25 = 0.888…
        val r = recipe(ingredients = listOf(
            RecipeIngredient("Eggs"), RecipeIngredient("Milk"),
            RecipeIngredient("Saffron", optional = true)
        ))
        val m = RecipeMatcher.matchRecipes(listOf(r), listOf(item("eggs"), item("milk")),
            RecipeFilter(), today).single()
        assertEquals(2.0 / 2.25, m.score, 0.001)
        assertEquals(1, m.missing.size)
    }

    @Test fun expiredItemsNeverCount() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Milk")))
        val m = RecipeMatcher.matchRecipes(listOf(r),
            listOf(item("milk", daysUntilExpiry = -1)), RecipeFilter(), today).single()
        assertEquals(0.0, m.score, 0.001)
        assertEquals(1, m.missing.size)
    }

    @Test fun zeroQuantityNeverCounts() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Milk")))
        val m = RecipeMatcher.matchRecipes(listOf(r), listOf(item("milk", qty = 0.0)),
            RecipeFilter(), today).single()
        assertEquals(0, m.have.size)
    }

    @Test fun usesExpiringSoonFlag() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Spinach")))
        val m = RecipeMatcher.matchRecipes(listOf(r),
            listOf(item("spinach", daysUntilExpiry = 2)), RecipeFilter(), today).single()
        assertTrue(m.usesExpiringSoon)
        val m2 = RecipeMatcher.matchRecipes(listOf(r),
            listOf(item("spinach", daysUntilExpiry = 30)), RecipeFilter(), today).single()
        assertFalse(m2.usesExpiringSoon)
    }

    // ---- filters ----

    @Test fun filter_diet() {
        val vegan = recipe(id = "v", diets = setOf(DietType.VEGAN),
            ingredients = listOf(RecipeIngredient("Tofu")))
        val keto = recipe(id = "k", diets = setOf(DietType.KETO),
            ingredients = listOf(RecipeIngredient("Beef")))
        val inv = listOf(item("tofu"), item("beef"))
        val out = RecipeMatcher.matchRecipes(listOf(vegan, keto), inv,
            RecipeFilter(diet = DietType.VEGAN), today)
        assertEquals(listOf("v"), out.map { it.recipe.id })
    }

    @Test fun filter_maxMinutesAndReadyOnly() {
        val quick = recipe(id = "q", minutes = 10, ingredients = listOf(RecipeIngredient("Eggs")))
        val slow = recipe(id = "s", minutes = 90, ingredients = listOf(RecipeIngredient("Eggs")))
        val inv = listOf(item("eggs"))
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(quick, slow), inv,
            RecipeFilter(maxMinutes = 30), today).size)
        assertEquals(2, RecipeMatcher.matchRecipes(listOf(quick, slow), inv,
            RecipeFilter(readyToCookOnly = true), today).size)
        assertEquals(0, RecipeMatcher.matchRecipes(listOf(quick), emptyList(),
            RecipeFilter(readyToCookOnly = true), today).size)
    }

    @Test fun filter_proteinAndCalories() {
        // nutrition above = 300 kcal / 20g protein per serving
        val r = recipe(ingredients = listOf(RecipeIngredient("Eggs")))
        val inv = listOf(item("eggs"))
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(minProteinPerServing = 20.0), today).size)
        assertEquals(0, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(minProteinPerServing = 21.0), today).size)
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(maxCaloriesPerServing = 300.0), today).size)
        assertEquals(0, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(maxCaloriesPerServing = 299.0), today).size)
    }

    @Test fun filter_searchAndExclude() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Peanuts"), RecipeIngredient("Eggs")))
        val inv = listOf(item("eggs"))
        assertEquals(0, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(excludeIngredients = setOf("peanuts")), today).size)
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(searchText = "egg"), today).size)
        assertEquals(0, RecipeMatcher.matchRecipes(listOf(r), inv,
            RecipeFilter(searchText = "zzz-nope"), today).size)
    }

    // ---- sorts ----

    @Test fun sort_bestMatchThenQuickest() {
        val full = recipe(id = "full", minutes = 50, ingredients = listOf(RecipeIngredient("Eggs")))
        val half = recipe(id = "half", minutes = 5, ingredients = listOf(
            RecipeIngredient("Eggs"), RecipeIngredient("Milk")))
        val out = RecipeMatcher.matchRecipes(listOf(half, full), listOf(item("eggs")),
            RecipeFilter(sort = RecipeSort.BEST_MATCH), today)
        assertEquals("full", out[0].recipe.id)
        val quick = RecipeMatcher.matchRecipes(listOf(full, half), listOf(item("eggs")),
            RecipeFilter(sort = RecipeSort.QUICKEST), today)
        assertEquals("half", quick[0].recipe.id)
    }

    @Test fun sort_highestProtein() {
        val low = recipe(id = "low", nutrition = Nutrition(600.0, 20.0, 0.0, 0.0, 0.0),
            ingredients = listOf(RecipeIngredient("Eggs")))
        val high = recipe(id = "high", nutrition = Nutrition(600.0, 100.0, 0.0, 0.0, 0.0),
            ingredients = listOf(RecipeIngredient("Eggs")))
        val out = RecipeMatcher.matchRecipes(listOf(low, high), listOf(item("eggs")),
            RecipeFilter(sort = RecipeSort.HIGHEST_PROTEIN), today)
        assertEquals("high", out[0].recipe.id)
    }

    // ---- profile → filter (the fitness gate) ----

    @Test fun filterFromProfile_fatLossCapsCalories() {
        val p = UserProfile(goal = FitnessGoal.FAT_LOSS, dailyCalorieTarget = 1800,
            allergies = setOf("peanuts"))
        val f = RecipeMatcher.filterFromProfile(p)
        assertEquals(600.0, f.maxCaloriesPerServing, 0.001) // 1800/3
        assertTrue(f.excludeIngredients.contains("peanuts"))
    }

    @Test fun filterFromProfile_muscleGainProteinFloor() {
        val p = UserProfile(goal = FitnessGoal.MUSCLE_GAIN)
        assertEquals(25.0, RecipeMatcher.filterFromProfile(p).minProteinPerServing, 0.001)
        assertTrue(UserProfile(goal = FitnessGoal.BALANCED).showFitnessTab)
    }

    // ---- shopping engine ----

    @Test fun shopping_mergesDuplicatesByNormalizedNameAndUnit() {
        val missing = listOf(
            RecipeIngredient("Tomatoes", 2.0, "pc"),
            RecipeIngredient("tomato", 1.0, "pc"),
            RecipeIngredient("Milk", 1.0, "L"),
            RecipeIngredient("Milk", 2.0, "L")
        )
        val items = ShoppingListEngine.itemsFromMissing(missing, "Tacos")
        assertEquals(2, items.size)
        val tomato = items.first { it.unit == "pc" }
        assertEquals(3.0, tomato.quantity, 0.001)
        val milk = items.first { it.unit == "L" }
        assertEquals(3.0, milk.quantity, 0.001)
        assertEquals("Tacos", milk.sourceRecipe)
    }

    // ---- Phase 3: canonical taxonomy + unit conversion ----

    @Test fun taxonomy_canonicalAndDisplay() {
        assertEquals("chicken breast", IngredientTaxonomy.canonicalKey("Chicken"))
        assertEquals("chicken breast", IngredientTaxonomy.canonicalKey("Chicken Breasts"))
        assertEquals("heavy cream", IngredientTaxonomy.canonicalKey("Whipping cream"))
        assertEquals("egg", IngredientTaxonomy.canonicalKey("Eggs"))
        assertEquals("Egg", IngredientTaxonomy.canonicalName("eggs"))
        assertEquals(null, IngredientTaxonomy.canonicalKey("Saffron threads"))
    }

    @Test fun units_sameFamilyConversions() {
        assertEquals(1000.0, IngredientTaxonomy.convert(1.0, "kg", "g")!!, 0.001)
        assertEquals(1000.0, IngredientTaxonomy.convert(1.0, "L", "ml")!!, 0.001)
        assertEquals(240.0, IngredientTaxonomy.convert(1.0, "cup", "ml")!!, 0.001)
        assertEquals(15.0, IngredientTaxonomy.convert(1.0, "tbsp", "ml")!!, 0.001)
        assertEquals(3.0, IngredientTaxonomy.convert(3.0, "pc", "pc")!!, 0.001)
        assertEquals(null, IngredientTaxonomy.convert(1.0, "pc", "g", "milk"))
    }

    @Test fun units_crossFamilyUsesDensity() {
        // 1 cup milk ≈ 240 ml × 1.03 g/ml ≈ 247 g
        assertEquals(247.2, IngredientTaxonomy.convert(1.0, "cup", "g", "milk")!!, 0.5)
        assertEquals(null, IngredientTaxonomy.convert(1.0, "cup", "g"))
        assertTrue(IngredientTaxonomy.covers(1.0, "L", 1.0, "cup", "milk"))
        assertFalse(IngredientTaxonomy.covers(1.0, "pc", 1.0, "cup", "milk"))
    }

    @Test fun match_quantityCoveredAcrossUnits() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Milk", 1.0, "cup")))
        val m = RecipeMatcher.matchRecipes(listOf(r), listOf(item("Milk", qty = 1.0)), RecipeFilter(), today)
        // inventory item() defaults to "pc" → count cannot cover a cup → missing
        assertEquals(0, m.single().have.size)
        val m2 = RecipeMatcher.matchRecipes(listOf(r),
            listOf(FoodItem(name = "Milk", quantity = 1.0, unit = "L")), RecipeFilter(), today)
        assertEquals(1, m2.single().have.size)
    }

    @Test fun match_quantityShortfallIsMissing() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Rice", 500.0, "g")))
        val short = FoodItem(name = "Rice", quantity = 0.4, unit = "kg")
        val enough = FoodItem(name = "Rice", quantity = 0.6, unit = "kg")
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(r), listOf(short), RecipeFilter(), today).single().missing.size)
        assertEquals(1, RecipeMatcher.matchRecipes(listOf(r), listOf(enough), RecipeFilter(), today).single().have.size)
    }

    @Test fun match_unknownIngredientPresenceFallback() {
        val r = recipe(ingredients = listOf(RecipeIngredient("Saffron")))
        val m = RecipeMatcher.matchRecipes(listOf(r), listOf(item("saffron")), RecipeFilter(), today)
        assertEquals(1, m.single().have.size)
    }

    @Test fun shopping_mergesAcrossSameFamilyUnits() {
        val items = ShoppingListEngine.itemsFromMissing(listOf(
            RecipeIngredient("Milk", 500.0, "ml"),
            RecipeIngredient("Milk", 0.5, "L"),
            RecipeIngredient("Milk", 1.0, "pc")
        ), "Test")
        // ml+L merge into 1000 ml; pc stays separate (different family)
        assertEquals(2, items.size)
        val volume = items.first { it.unit == "ml" }
        assertEquals(1000.0, volume.quantity, 0.001)
        assertEquals("Milk", volume.name)
    }

    @Test fun shopping_mergeKeepsExistingAndSums() {
        val existing = listOf(PreparedShoppingItem("Milk", "🥛", 1.0, "L", "Old recipe"))
        val incoming = listOf(PreparedShoppingItem("Milk", "🥛", 2.0, "L", "New recipe"))
        val merged = ShoppingListEngine.merge(existing, incoming)
        assertEquals(1, merged.size)
        assertEquals(3.0, merged[0].quantity, 0.001)
    }
}
