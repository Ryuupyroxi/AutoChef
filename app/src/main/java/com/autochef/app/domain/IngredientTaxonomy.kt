package com.autochef.app.domain

/**
 * Phase 3 — canonical ingredient taxonomy + unit conversion (pure Kotlin, JVM-testable).
 *
 * One canonical identity per ingredient ("chicken breast") regardless of how a
 * recipe or an inventory row spelled it ("Chicken Breasts", "chicken", "poulet…").
 * Names outside the table fall back to RecipeMatcher token matching, so unknown
 * ingredients behave exactly as before this layer existed.
 *
 * Units convert to grams (weight) or millilitres (volume) when a density is
 * known; count units (pc, pack, bulb, slices…) only convert within themselves.
 * When a required quantity cannot be covered by convertible stock, matchRecipes
 * falls back to presence-only compatibility (the pre-Phase-3 behaviour) instead
 * of failing the ingredient — see RecipeMatcher.evaluate.
 */
enum class UnitFamily { WEIGHT, VOLUME, COUNT }

object IngredientTaxonomy {

    /** Canonical key → display name + aliases (all matched case-insensitively, plurals folded). */
    private val CANONICAL: Map<String, Pair<String, Set<String>>> = linkedMapOf(
        "egg" to ("Egg" to setOf("egg", "eggs")),
        "milk" to ("Milk" to setOf("milk", "whole milk", "2% milk")),
        "butter" to ("Butter" to setOf("butter", "unsalted butter")),
        "chicken breast" to ("Chicken breast" to setOf("chicken breast", "chicken breasts", "chicken")),
        "ground beef" to ("Ground beef" to setOf("ground beef", "beef mince", "minced beef", "beef")),
        "cheddar cheese" to ("Cheddar cheese" to setOf("cheddar cheese", "cheddar")),
        "cheese" to ("Cheese" to setOf("cheese")),
        "tomato" to ("Tomato" to setOf("tomato", "tomatoes")),
        "onion" to ("Onion" to setOf("onion", "onions", "yellow onion")),
        "garlic" to ("Garlic" to setOf("garlic")),
        "olive oil" to ("Olive oil" to setOf("olive oil")),
        "rice" to ("Rice" to setOf("rice", "white rice", "jasmine rice")),
        "pasta" to ("Pasta" to setOf("pasta", "spaghetti", "penne")),
        "salt" to ("Salt" to setOf("salt", "sea salt", "table salt")),
        "black pepper" to ("Black pepper" to setOf("black pepper", "pepper")),
        "spinach" to ("Spinach" to setOf("spinach", "baby spinach")),
        "lemon" to ("Lemon" to setOf("lemon", "lemons")),
        "lime" to ("Lime" to setOf("lime", "limes")),
        "heavy cream" to ("Heavy cream" to setOf("heavy cream", "whipping cream", "cream")),
        "parmesan" to ("Parmesan" to setOf("parmesan", "parmesan cheese")),
        "soy sauce" to ("Soy sauce" to setOf("soy sauce")),
        "carrot" to ("Carrot" to setOf("carrot", "carrots")),
        "potato" to ("Potato" to setOf("potato", "potatoes")),
        "tofu" to ("Tofu" to setOf("tofu")),
        "bread" to ("Bread" to setOf("bread")),
        "avocado" to ("Avocado" to setOf("avocado", "avocados")),
        "salmon" to ("Salmon" to setOf("salmon", "salmon fillet", "salmon fillets")),
        "greek yogurt" to ("Greek yogurt" to setOf("greek yogurt", "greek yoghurt", "yogurt", "yoghurt")),
        "banana" to ("Banana" to setOf("banana", "bananas")),
        "quinoa" to ("Quinoa" to setOf("quinoa")),
        "sesame oil" to ("Sesame oil" to setOf("sesame oil")),
        "green onion" to ("Green onion" to setOf("green onion", "green onions", "scallion", "scallions", "spring onion")),
        "coconut milk" to ("Coconut milk" to setOf("coconut milk")),
        "hummus" to ("Hummus" to setOf("hummus")),
        "flour" to ("Flour" to setOf("flour")),
        "sugar" to ("Sugar" to setOf("sugar"))
    )

    private val ALIASES: Map<String, String> =
        CANONICAL.entries.flatMap { (key, spec) -> spec.second.map { alias -> alias to key } }.toMap()

    /** Canonical key for a raw name, or null when the ingredient is not in the table. */
    fun canonicalKey(name: String): String? {
        val normalized = name.lowercase().trim().replace(Regex("\\s+"), " ")
        ALIASES[normalized]?.let { return it }
        // plural-tolerant pass: try singular, then each trailing-word singular
        val singular = normalized.removeSuffix("es").removeSuffix("s")
        ALIASES[singular]?.let { return it }
        val words = normalized.split(" ")
        val rebuilt = words.dropLast(1) + words.last().removeSuffix("es").removeSuffix("s")
        return ALIASES[rebuilt.joinToString(" ")]
    }

    fun canonicalName(name: String): String =
        canonicalKey(name)?.let { CANONICAL[it]?.first } ?: name.trim()

    /** Approximate density in g/ml for canonical keys (only where conversion needs it). */
    private val DENSITY_G_PER_ML: Map<String, Double> = mapOf(
        "milk" to 1.03, "heavy cream" to 0.98, "olive oil" to 0.91, "sesame oil" to 0.92,
        "soy sauce" to 1.15, "coconut milk" to 1.02, "greek yogurt" to 1.05, "hummus" to 1.0,
        "rice" to 0.85, "flour" to 0.52, "sugar" to 0.85, "salt" to 1.2
    )

    /** Multipliers to the family base (g for WEIGHT, ml for VOLUME, pc for COUNT). */
    private val TO_BASE: Map<String, Pair<UnitFamily, Double>> = mapOf(
        "g" to (UnitFamily.WEIGHT to 1.0), "gram" to (UnitFamily.WEIGHT to 1.0), "grams" to (UnitFamily.WEIGHT to 1.0),
        "kg" to (UnitFamily.WEIGHT to 1000.0), "kilogram" to (UnitFamily.WEIGHT to 1000.0),
        "mg" to (UnitFamily.WEIGHT to 0.001), "oz" to (UnitFamily.WEIGHT to 28.3495),
        "lb" to (UnitFamily.WEIGHT to 453.592), "lbs" to (UnitFamily.WEIGHT to 453.592),
        "ml" to (UnitFamily.VOLUME to 1.0), "milliliter" to (UnitFamily.VOLUME to 1.0),
        "l" to (UnitFamily.VOLUME to 1000.0), "liter" to (UnitFamily.VOLUME to 1000.0),
        "tsp" to (UnitFamily.VOLUME to 5.0), "teaspoon" to (UnitFamily.VOLUME to 5.0),
        "tbsp" to (UnitFamily.VOLUME to 15.0), "tablespoon" to (UnitFamily.VOLUME to 15.0),
        "cup" to (UnitFamily.VOLUME to 240.0), "cups" to (UnitFamily.VOLUME to 240.0),
        "pc" to (UnitFamily.COUNT to 1.0), "pcs" to (UnitFamily.COUNT to 1.0),
        "piece" to (UnitFamily.COUNT to 1.0), "pieces" to (UnitFamily.COUNT to 1.0),
        "pack" to (UnitFamily.COUNT to 1.0), "packs" to (UnitFamily.COUNT to 1.0),
        "bulb" to (UnitFamily.COUNT to 1.0), "bulbs" to (UnitFamily.COUNT to 1.0),
        "slice" to (UnitFamily.COUNT to 1.0), "slices" to (UnitFamily.COUNT to 1.0),
        "can" to (UnitFamily.COUNT to 1.0), "cans" to (UnitFamily.COUNT to 1.0),
        "bag" to (UnitFamily.COUNT to 1.0), "bags" to (UnitFamily.COUNT to 1.0),
        "bottle" to (UnitFamily.COUNT to 1.0), "bottles" to (UnitFamily.COUNT to 1.0),
        "head" to (UnitFamily.COUNT to 1.0), "heads" to (UnitFamily.COUNT to 1.0),
        "pinch" to (UnitFamily.COUNT to 1.0), "pinches" to (UnitFamily.COUNT to 1.0),
        "leaf" to (UnitFamily.COUNT to 1.0), "leaves" to (UnitFamily.COUNT to 1.0)
    )

    private fun normalizeUnit(unit: String): String =
        unit.lowercase().trim().trimEnd('.')

    fun familyOf(unit: String): UnitFamily? = TO_BASE[normalizeUnit(unit)]?.first

    /** Convert [qty][unit] into the family base (g, ml, or pc). Null when the unit is unknown. */
    fun toBase(qty: Double, unit: String): Double? =
        TO_BASE[normalizeUnit(unit)]?.let { qty * it.second }

    /** Same-family conversions are exact; cross-family needs a density for [canonical]. */
    fun convert(qty: Double, from: String, to: String, canonical: String? = null): Double? {
        val fromNorm = normalizeUnit(from); val toNorm = normalizeUnit(to)
        if (fromNorm == toNorm) return qty
        val fromBase = TO_BASE[fromNorm] ?: return null
        val toBase = TO_BASE[toNorm] ?: return null
        val baseQty = qty * fromBase.second
        if (fromBase.first == toBase.first) return baseQty / toBase.second
        val density = canonical?.let { DENSITY_G_PER_ML[it] } ?: return null
        return when {
            fromBase.first == UnitFamily.WEIGHT && toBase.first == UnitFamily.VOLUME -> baseQty / density / toBase.second
            fromBase.first == UnitFamily.VOLUME && toBase.first == UnitFamily.WEIGHT -> baseQty * density / toBase.second
            else -> null
        }
    }

    /** Convert a quantity into grams where possible; null for pure counts / unknown combos. */
    fun toGrams(qty: Double, unit: String, canonical: String?): Double? {
        val norm = normalizeUnit(unit)
        TO_BASE[norm]?.let { (fam, mult) ->
            return when (fam) {
                UnitFamily.WEIGHT -> qty * mult
                UnitFamily.VOLUME -> canonical?.let { DENSITY_G_PER_ML[it] }?.let { qty * mult * it }
                UnitFamily.COUNT -> null
            }
        }
        return null
    }

    /** Convert a quantity into millilitres where possible; null for pure counts / unknown combos. */
    fun toMl(qty: Double, unit: String, canonical: String?): Double? {
        val norm = normalizeUnit(unit)
        TO_BASE[norm]?.let { (fam, mult) ->
            return when (fam) {
                UnitFamily.VOLUME -> qty * mult
                UnitFamily.WEIGHT -> canonical?.let { DENSITY_G_PER_ML[it] }?.let { qty * mult / it }
                UnitFamily.COUNT -> null
            }
        }
        return null
    }

    /** True when [requiredQty][requiredUnit] is covered by [availableQty][availableUnit] for [canonical]. */
    fun covers(availableQty: Double, availableUnit: String, requiredQty: Double, requiredUnit: String, canonical: String?): Boolean {
        val converted = convert(availableQty, availableUnit, requiredUnit, canonical) ?: return false
        return converted + 1e-9 >= requiredQty
    }
}
