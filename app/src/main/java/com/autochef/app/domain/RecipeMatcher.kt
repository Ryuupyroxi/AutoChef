package com.autochef.app.domain

import java.time.LocalDate

/**
 * Pure-Kotlin matching engine (no Android deps → unit-testable on the JVM).
 *
 * MVP name matching is heuristic: tokenize → singularize → synonym-expand →
 * token-set intersection. Known limitation: quantity/unit compatibility is not
 * fully modeled (having "1 pc" of milk counts as having milk). Phase 3 adds a
 * canonical ingredient taxonomy with unit conversion.
 */
object RecipeMatcher {

    private val SYNONYMS: Map<String, Set<String>> = mutableMapOf<String, Set<String>>().apply {
        fun link(vararg names: String) {
            val set = names.toSet()
            names.forEach { put(it, set) }
        }
        link("cream", "heavy cream", "whipping cream")
        link("scallion", "green onion", "spring onion")
        link("cilantro", "coriander leaves")
        link("courgette", "zucchini")
        link("aubergine", "eggplant")
        link("garbanzo", "chickpea", "chickpeas")
        link("ground beef", "beef mince", "minced beef")
        link("powdered sugar", "confectioners sugar", "icing sugar")
        link("capsicum", "bell pepper", "sweet pepper")
        link("yoghurt", "yogurt")
        link("tinned", "canned")
    }

    private val STOPWORDS = setOf(
        "fresh", "organic", "large", "small", "medium", "whole", "finely", "chopped",
        "sliced", "diced", "minced", "grated", "peeled", "raw", "cooked", "frozen",
        "canned", "tinned", "dried", "ground", "boneless", "skinless", "baby", "of", "a", "an"
    )

    private fun singularize(word: String): String = when {
        word.endsWith("ies") && word.length > 3 -> word.dropLast(3) + "y"   // berries -> berry
        word.endsWith("oes") -> word.dropLast(2)                            // tomatoes -> tomato
        word.endsWith("sses") -> word.dropLast(2)                           // glasses -> glass
        word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes") || word.endsWith("zes") ->
            word.dropLast(2)                                                // peaches -> peach
        word.endsWith("s") && !word.endsWith("ss") && word.length > 2 -> word.dropLast(1)
        else -> word
    }

    /** Normalized token set for a name, synonyms expanded. */
    fun tokens(name: String): Set<String> {
        val base = name.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in STOPWORDS }
            .map { singularize(it) }
            .toSet()
        val out = mutableSetOf<String>()
        out += base
        // expand multi-word synonyms against the raw phrase
        val phrase = base.sorted().joinToString(" ")
        SYNONYMS.forEach { (key, syns) ->
            if (name.lowercase().contains(key)) out += syns.flatMap { it.split(" ") }.map { singularize(it) }
            if (phrase.contains(key)) out += syns.flatMap { it.split(" ") }.map { singularize(it) }
        }
        return out
    }

    fun namesMatch(a: String, b: String): Boolean {
        val ta = tokens(a); val tb = tokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        // "egg" must not match "eggplant": require a full token on both sides.
        return ta.intersect(tb).any { it.length >= 3 }
    }

    fun normalizeName(name: String): String =
        tokens(name).sorted().joinToString(" ")

    /** Score every recipe against [inventory]; expired items (expiry before today) never count. */
    fun matchRecipes(
        recipes: List<Recipe>,
        inventory: List<FoodItem>,
        filter: RecipeFilter,
        today: LocalDate = LocalDate.now()
    ): List<RecipeMatch> {
        val usable = inventory.filter { item ->
            item.quantity > 0 && (item.expiryEpochDay == null || item.expiryEpochDay >= today.toEpochDay())
        }
        val expiringNames = usable
            .filter { it.expiryEpochDay != null && it.expiryEpochDay <= today.plusDays(3).toEpochDay() }
            .map { it.name }

        val matches = recipes.mapNotNull { recipe -> evaluate(recipe, usable, expiringNames) }
        return matches.filter { passes(it, filter) }.sortedWith(sortComparator(filter.sort))
    }

    private fun evaluate(
        recipe: Recipe,
        usable: List<FoodItem>,
        expiringNames: List<String>
    ): RecipeMatch {
        val have = mutableListOf<RecipeIngredient>()
        val missing = mutableListOf<RecipeIngredient>()
        recipe.ingredients.forEach { ing ->
            val found = usable.any { namesMatch(it.name, ing.name) }
            (if (found) have else missing).add(ing)
        }
        var earned = 0.0; var possible = 0.0
        recipe.ingredients.forEach { ing ->
            val w = if (ing.optional) 0.25 else 1.0
            possible += w
            if (have.contains(ing)) earned += w
        }
        val score = if (possible == 0.0) 0.0 else earned / possible
        val usesExpiring = have.any { h -> expiringNames.any { e -> namesMatch(e, h.name) } }
        return RecipeMatch(recipe, have, missing, score, usesExpiring)
    }

    private fun passes(m: RecipeMatch, f: RecipeFilter): Boolean {
        val r = m.recipe
        if (f.diet != DietType.ANY && f.diet !in r.diets) return false
        if (r.minutes > f.maxMinutes) return false
        if (m.missing.size > f.maxMissing) return false
        if (r.proteinPerServing < f.minProteinPerServing) return false
        if (r.caloriesPerServing > f.maxCaloriesPerServing) return false
        if (f.readyToCookOnly && m.score < 0.999) return false
        if (f.searchText.isNotBlank()) {
            val q = f.searchText.lowercase()
            val hay = (r.title + " " + r.cuisine + " " + r.ingredients.joinToString(" ") { it.name }).lowercase()
            if (!hay.contains(q)) return false
        }
        if (f.excludeIngredients.isNotEmpty()) {
            val hit = r.ingredients.any { ing ->
                f.excludeIngredients.any { ex -> namesMatch(ex, ing.name) }
            }
            if (hit) return false
        }
        return true
    }

    private fun sortComparator(sort: RecipeSort): Comparator<RecipeMatch> = when (sort) {
        RecipeSort.BEST_MATCH -> compareByDescending<RecipeMatch> { it.score }
            .thenBy { it.missing.size }.thenBy { it.recipe.minutes }
        RecipeSort.FEWEST_MISSING -> compareBy<RecipeMatch> { it.missing.size }
            .thenByDescending { it.score }
        RecipeSort.QUICKEST -> compareBy<RecipeMatch> { it.recipe.minutes }
            .thenByDescending { it.score }
        RecipeSort.HIGHEST_PROTEIN -> compareByDescending<RecipeMatch> { it.recipe.proteinPerServing }
        RecipeSort.LOWEST_CALORIES -> compareBy<RecipeMatch> { it.recipe.caloriesPerServing }
        RecipeSort.EASIEST -> compareBy<RecipeMatch> { difficultyRank(it.recipe.difficulty) }
            .thenBy { it.recipe.minutes }
        RecipeSort.EXPIRING_SOON -> compareByDescending<RecipeMatch> { if (it.usesExpiringSoon) 1 else 0 }
            .thenByDescending { it.score }
    }

    private fun difficultyRank(d: String): Int = when (d.lowercase()) {
        "easy" -> 0; "medium" -> 1; "hard" -> 2; else -> 3
    }

    /** Convert the user's profile into default filter constraints. */
    fun filterFromProfile(p: UserProfile): RecipeFilter = RecipeFilter(
        diet = p.diet,
        minProteinPerServing = p.minProteinPerServing.toDouble(),
        maxCaloriesPerServing = if (p.maxCaloriesPerServing == Int.MAX_VALUE) Double.MAX_VALUE
        else p.maxCaloriesPerServing.toDouble(),
        excludeIngredients = p.allergies + p.dislikes
    )
}

/** Shopping-list merge logic (prefixed to stay framework-free). */
object ShoppingListEngine {

    /** Convert missing recipe ingredients into shopping items, merging normalized duplicates. */
    fun itemsFromMissing(missing: List<RecipeIngredient>, sourceRecipe: String?): List<PreparedShoppingItem> {
        val byKey = linkedMapOf<String, PreparedShoppingItem>()
        missing.forEach { ing ->
            val key = RecipeMatcher.normalizeName(ing.name) + "|" + ing.unit.lowercase()
            val existing = byKey[key]
            byKey[key] = if (existing == null) {
                PreparedShoppingItem(ing.name, ing.emoji, ing.quantity, ing.unit, sourceRecipe)
            } else {
                existing.copy(quantity = existing.quantity + ing.quantity)
            }
        }
        return byKey.values.toList()
    }

    /** Merge a new batch into an existing list, summing quantities for normalized name+unit matches. */
    fun merge(existing: List<PreparedShoppingItem>, incoming: List<PreparedShoppingItem>): List<PreparedShoppingItem> {
        val byKey = linkedMapOf<String, PreparedShoppingItem>()
        (existing + incoming).forEach { item ->
            val key = RecipeMatcher.normalizeName(item.name) + "|" + item.unit.lowercase()
            val prev = byKey[key]
            byKey[key] = if (prev == null) item
            else prev.copy(quantity = prev.quantity + item.quantity, sourceRecipe = prev.sourceRecipe ?: item.sourceRecipe)
        }
        return byKey.values.toList()
    }
}

data class PreparedShoppingItem(
    val name: String,
    val emoji: String = "🛒",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val sourceRecipe: String? = null
)
