package com.autochef.app.domain

import java.time.LocalDate

/**
 * Pure-Kotlin matching engine (no Android deps → unit-testable on the JVM).
 *
 * Name matching is canonical-first (IngredientTaxonomy): known ingredients match
 * by canonical identity plus a quantity check in a common unit; anything outside
 * the taxonomy falls back to token/synonym matching (presence-only, as before
 * Phase 3). Quantity/unit compatibility within a family (kg↔g, L↔ml, cup↔tbsp…)
 * and weight↔volume via density now count — having "1 pc" of milk no longer
 * satisfies a recipe that needs a cup.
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
        val consumed = mutableMapOf<Pair<String, String>, Double>()
        recipe.ingredients.forEach { ing ->
            (if (isCovered(ing, usable, consumed)) have else missing).add(ing)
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

    /**
     * Canonical+quantity coverage. Falls back to presence-only when no convertible
     * stock exists for a canonical ingredient (packs of unknown size, counts that
     * cannot convert) — coverage bookkeeping only applies to convertible stock.
     */
    private fun isCovered(
        ing: RecipeIngredient,
        usable: List<FoodItem>,
        consumed: MutableMap<Pair<String, String>, Double>
    ): Boolean {
        val canonical = IngredientTaxonomy.canonicalKey(ing.name)
            ?: return usable.any { namesMatch(it.name, ing.name) }
        val candidates = usable.filter { IngredientTaxonomy.canonicalKey(it.name) == canonical }
        if (candidates.isEmpty()) return false
        val primary = candidates.first()
        val required = ing.quantity
        val requiredBase = baseQuantity(required, ing.unit, canonical)
            ?: return IngredientTaxonomy.covers(primary.quantity, primary.unit, required, ing.unit, canonical)
                      || candidates.any { namesMatch(it.name, ing.name) }
        val key = primary.name.lowercase() to primary.unit.lowercase()
        val used = consumed[key] ?: 0.0
        var totalBase = 0.0
        var anyConvertible = false
        candidates.forEach { item ->
            baseQuantity(item.quantity, item.unit, canonical)?.let { base ->
                anyConvertible = true
                totalBase += base
            }
        }
        if (!anyConvertible) return true
        if (totalBase - used + 1e-9 >= requiredBase) {
            consumed[key] = used + requiredBase
            return true
        }
        return false
    }

    /** Quantity in the ingredient's base unit (g, ml, or pc); grams preferred, then ml, then counts. */
    private fun baseQuantity(qty: Double, unit: String, canonical: String?): Double? =
        IngredientTaxonomy.toGrams(qty, unit, canonical)
            ?: IngredientTaxonomy.toMl(qty, unit, canonical)
            ?: IngredientTaxonomy.toBase(qty, unit)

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

    /**
     * Canonical merge key: canonical identity (or normalized name) + unit
     * family. Same-family units (g/kg, ml/L/cup/tbsp) merge into the first-seen
     * unit via conversion; counts merge only with the same unit. Different
     * families never merge, so "1 L milk" and "1 pc milk" stay separate.
     */
    private fun mergeKey(name: String, unit: String): String {
        val identity = IngredientTaxonomy.canonicalKey(name) ?: RecipeMatcher.normalizeName(name)
        val family = IngredientTaxonomy.familyOf(unit)?.name ?: unit.lowercase()
        return "$identity|$family"
    }

    /** Convert missing recipe ingredients into shopping items, merging canonical duplicates. */
    fun itemsFromMissing(missing: List<RecipeIngredient>, sourceRecipe: String?): List<PreparedShoppingItem> {
        val byKey = linkedMapOf<String, PreparedShoppingItem>()
        missing.forEach { ing ->
            val key = mergeKey(ing.name, ing.unit)
            val existing = byKey[key]
            byKey[key] = if (existing == null) {
                PreparedShoppingItem(IngredientTaxonomy.canonicalName(ing.name), ing.emoji, ing.quantity, ing.unit, sourceRecipe)
            } else {
                val converted = IngredientTaxonomy.convert(ing.quantity, ing.unit, existing.unit,
                    IngredientTaxonomy.canonicalKey(ing.name)) ?: ing.quantity
                existing.copy(quantity = existing.quantity + converted)
            }
        }
        return byKey.values.toList()
    }

    /** Merge a new batch into an existing list, summing canonical name+unit-family matches. */
    fun merge(existing: List<PreparedShoppingItem>, incoming: List<PreparedShoppingItem>): List<PreparedShoppingItem> {
        val byKey = linkedMapOf<String, PreparedShoppingItem>()
        (existing + incoming).forEach { item ->
            val key = mergeKey(item.name, item.unit)
            val prev = byKey[key]
            byKey[key] = if (prev == null) item
            else {
                val converted = IngredientTaxonomy.convert(item.quantity, item.unit, prev.unit,
                    IngredientTaxonomy.canonicalKey(item.name)) ?: item.quantity
                prev.copy(quantity = prev.quantity + converted, sourceRecipe = prev.sourceRecipe ?: item.sourceRecipe)
            }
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
