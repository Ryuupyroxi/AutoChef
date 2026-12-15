package com.autochef.app.data.remote

import com.autochef.app.domain.DietType
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.Nutrition
import com.autochef.app.domain.Recipe
import com.autochef.app.domain.RecipeIngredient
import com.autochef.app.domain.StorageZone
import com.autochef.app.data.remote.MiniJson.arr
import com.autochef.app.data.remote.MiniJson.bool
import com.autochef.app.data.remote.MiniJson.dbl
import com.autochef.app.data.remote.MiniJson.int
import com.autochef.app.data.remote.MiniJson.obj
import com.autochef.app.data.remote.MiniJson.str
import com.autochef.app.data.remote.MiniJson.stringList

/**
 * Phase 5 — dependency-free JSON parsing for remote recipe/product payloads.
 *
 * Auto Chef deliberately avoids adding a serialization/network stack just to
 * make this seam testable. This small parser handles the JSON shapes used by
 * [RecipeApi]/[ProductApi] and by local backup import. It is not a general
 * replacement for production JSON libraries, but it is deterministic and
 * fully unit-testable with kotlinc.
 */
internal object MiniJson {
    sealed interface Value {
        data class Obj(val fields: Map<String, Value>) : Value
        data class Arr(val items: List<Value>) : Value
        data class Str(val value: String) : Value
        data class Num(val value: Double) : Value
        data class Bool(val value: Boolean) : Value
        data object Null : Value
    }

    fun parse(text: String): Value {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWs()
        if (!parser.atEnd()) throw IllegalArgumentException("Trailing content after JSON value")
        return value
    }

    private class Parser(private val text: String) {
        private var i = 0

        fun parseValue(): Value {
            skipWs()
            if (i >= text.length) error("Unexpected end of JSON")
            return when (text[i]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> Value.Str(parseString())
                't' -> { expect("true"); Value.Bool(true) }
                'f' -> { expect("false"); Value.Bool(false) }
                'n' -> { expect("null"); Value.Null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Value.Obj {
            expectChar('{')
            val fields = linkedMapOf<String, Value>()
            skipWs()
            if (peek() == '}') { i++; return Value.Obj(fields) }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs(); expectChar(':')
                fields[key] = parseValue()
                skipWs()
                when (nextChar()) {
                    ',' -> continue
                    '}' -> return Value.Obj(fields)
                    else -> error("Expected ',' or '}' in JSON object at $i")
                }
            }
        }

        private fun parseArray(): Value.Arr {
            expectChar('[')
            val items = mutableListOf<Value>()
            skipWs()
            if (peek() == ']') { i++; return Value.Arr(items) }
            while (true) {
                items += parseValue()
                skipWs()
                when (nextChar()) {
                    ',' -> continue
                    ']' -> return Value.Arr(items)
                    else -> error("Expected ',' or ']' in JSON array at $i")
                }
            }
        }

        private fun parseString(): String {
            expectChar('"')
            val out = StringBuilder()
            while (i < text.length) {
                val c = text[i++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= text.length) error("Unterminated JSON escape")
                        when (val e = text[i++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > text.length) error("Invalid unicode escape")
                                val hex = text.substring(i, i + 4); i += 4
                                out.append(hex.toInt(16).toChar())
                            }
                            else -> error("Invalid JSON escape: \\$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
            error("Unterminated JSON string")
        }

        private fun parseNumber(): Value.Num {
            val start = i
            if (peek() == '-') i++
            while (i < text.length && text[i].isDigit()) i++
            if (peek() == '.') { i++; while (i < text.length && text[i].isDigit()) i++ }
            if (peek() == 'e' || peek() == 'E') {
                i++
                if (peek() == '-' || peek() == '+') i++
                while (i < text.length && text[i].isDigit()) i++
            }
            val raw = text.substring(start, i)
            return Value.Num(raw.toDoubleOrNull() ?: error("Invalid JSON number at $start"))
        }

        private fun expect(raw: String) { if (!text.startsWith(raw, i)) error("Expected $raw at $i"); i += raw.length }
        private fun expectChar(c: Char) { skipWs(); if (peek() != c) error("Expected '$c' at $i"); i++ }
        private fun nextChar(): Char = if (i < text.length) text[i++] else '\u0000'
        private fun peek(): Char = if (i < text.length) text[i] else '\u0000'
        fun skipWs() { while (i < text.length && text[i].isWhitespace()) i++ }
        fun atEnd(): Boolean = i >= text.length
    }

    // ---- Typed accessors (remote/backup payloads fail closed, never fabricate) ----

    fun Map<String, Value>.obj(key: String): Map<String, Value> =
        (this[key] as? Value.Obj)?.fields ?: emptyMap()

    fun Map<String, Value>.str(key: String): String =
        (this[key] as? Value.Str)?.value ?: ""

    fun Map<String, Value>.strOrNull(key: String): String? =
        (this[key] as? Value.Str)?.value?.takeIf { it.isNotBlank() }

    fun Map<String, Value>.dbl(key: String, default: Double = 0.0): Double =
        (this[key] as? Value.Num)?.value ?: default

    fun Map<String, Value>.int(key: String, default: Int = 0): Int =
        ((this[key] as? Value.Num)?.value ?: default.toDouble()).toInt()

    fun Map<String, Value>.bool(key: String, default: Boolean = false): Boolean =
        (this[key] as? Value.Bool)?.value ?: default

    fun Map<String, Value>.arr(key: String): List<Value> =
        (this[key] as? Value.Arr)?.items ?: emptyList()

    fun Map<String, Value>.stringList(key: String): List<String> =
        arr(key).mapNotNull { (it as? Value.Str)?.value }

    // ---- Encoding (backup export; compact and stable) ----

    fun escape(s: String): String = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
        }
    }

    fun quoted(s: String): String = "\"${escape(s)}\""
}

/** A barcode product proposal. Nothing is saved until Senpai confirms it. */
data class RemoteProduct(
    val barcode: String,
    val name: String,
    val brand: String = "",
    val emoji: String = "🔢",
    val category: ItemCategory = ItemCategory.OTHER,
    val zone: StorageZone = StorageZone.PANTRY,
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val confidence: Double = 0.85,
    val sourceLabel: String = ""
)

/**
 * Remote recipe seam. The repository merges remote results with offline seed
 * recipes and always falls back to seed data when the network/API fails.
 */
interface RecipeApi {
    suspend fun fetchRecipes(query: String = ""): List<Recipe>
}

/** Barcode product seam (Open Food Facts is the first implementation). */
interface ProductApi {
    suspend fun lookupBarcode(barcode: String): RemoteProduct?
}

/**
 * Parses a permissive recipe-feed JSON document into Auto Chef [Recipe]s.
 *
 * Accepted array locations, in order: top-level array, `recipes`, `results`,
 * `hits[].recipe`, or `meals` (TheMealDB-like). Malformed entries are skipped
 * rather than aborting the whole feed; fully remote recipes without stable
 * ids/titles are rejected.
 */
object RemoteRecipeParser {

    fun parseRecipes(json: String): List<Recipe> {
        val root = runCatching { MiniJson.parse(json) }.getOrNull() ?: return emptyList()
        val entries: List<Map<String, MiniJson.Value>> = when (root) {
            is MiniJson.Value.Arr -> root.items.mapNotNull { (it as? MiniJson.Value.Obj)?.fields }
            is MiniJson.Value.Obj -> {
                val f = root.fields
                listOf("recipes", "results", "meals").firstOrNull { f.containsKey(it) }
                    ?.let { key -> (f[key] as? MiniJson.Value.Arr)?.items.orEmpty() }
                    ?.mapNotNull { item ->
                        val obj = (item as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
                        obj["recipe"]?.let { (it as? MiniJson.Value.Obj)?.fields } ?: obj
                    }
                    ?: listOf(f)
            }
            else -> emptyList()
        }

        return entries.mapNotNull { fields -> parseRecipe(fields) }.distinctBy { it.id }
    }

    private fun parseRecipe(f: Map<String, MiniJson.Value>): Recipe? {
        // Tolerate common nested shapes: nutrition inside `nutrition`, nutrients.
        val title = f.str("title").ifBlank { f.str("name") }.ifBlank { f.str("strMeal") }
        if (title.isBlank()) return null
        val id = f.str("id").ifBlank { f.str("idMeal") }.ifBlank {
            "remote-" + title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        }
        if (id.isBlank()) return null

        val ingredientsRaw = listOf("ingredients", "ingredientList", "strIngredients")
            .flatMap { key -> f.arr(key) }
        val ingredients = ingredientsRaw.mapNotNull { v ->
            when (v) {
                is MiniJson.Value.Obj -> {
                    val name = v.fields.str("name").ifBlank { v.fields.str("ingredient") }
                    if (name.isBlank()) null else RecipeIngredient(
                        name = name,
                        quantity = v.fields.dbl("quantity", v.fields.dbl("amount", 1.0)).takeIf { it > 0 } ?: 1.0,
                        unit = v.fields.str("unit").ifBlank { "pc" },
                        optional = v.fields.bool("optional"),
                        emoji = v.fields.str("emoji").ifBlank { "🥫" }
                    )
                }
                is MiniJson.Value.Str -> v.value.takeIf { it.isNotBlank() }?.let {
                    RecipeIngredient(name = it, emoji = "🥫")
                }
                else -> null
            }
        }
        if (ingredients.isEmpty()) return null

        val n = f.obj("nutrition").ifEmpty { f.obj("nutrients") }
        val nutrition = Nutrition(
            caloriesKcal = n.dbl("caloriesKcal", n.dbl("calories", n.dbl("energyKcal"))),
            proteinG = n.dbl("proteinG", n.dbl("protein")),
            carbsG = n.dbl("carbsG", n.dbl("carbohydrates")),
            fatG = n.dbl("fatG", n.dbl("fat")),
            fiberG = n.dbl("fiberG", n.dbl("fiber"))
        )
        val diets = f.stringList("diets").mapNotNull { raw ->
            DietType.entries.firstOrNull { it.name.equals(raw.trim(), true) || it.label.equals(raw.trim(), true) }
        }.toSet()

        return Recipe(
            id = id,
            title = title,
            emoji = f.str("emoji").ifBlank { "🍽️" },
            description = f.str("description"),
            minutes = f.int("minutes", f.int("readyInMinutes", 30)).coerceAtLeast(1),
            servings = f.int("servings", 2).coerceAtLeast(1),
            difficulty = f.str("difficulty").ifBlank { "Easy" },
            cuisine = f.str("cuisine").ifBlank { "Remote" },
            ingredients = ingredients,
            steps = f.stringList("steps"),
            nutrition = nutrition,
            diets = diets,
            tags = f.stringList("tags").toSet()
        )
    }
}

/**
 * Parses an Open Food Facts product payload.
 *
 * Expected: {"status":1,"product":{"product_name":...,"brands":...,
 * "categories_tags":[...],"quantity":...}} — missing/unknown products
 * return null so the caller can fall back to the existing barcode stub.
 */
object OpenFoodFactsParser {

    fun parseProduct(json: String, barcode: String): RemoteProduct? {
        val root = (runCatching { MiniJson.parse(json) }.getOrNull() as? MiniJson.Value.Obj)?.fields
            ?: return null
        if (root.int("status", 0) != 1) return null
        val p = root.obj("product")
        if (p.isEmpty()) return null

        val name = p.str("product_name").ifBlank { p.str("product_name_en") }
            .ifBlank { p.str("generic_name") }.ifBlank { p.str("short_name") }
        if (name.isBlank()) return null

        val brand = p.str("brands").substringBefore(',').trim()
        val categoryTag = p.stringList("categories_tags").firstOrNull().orEmpty()
        val categoryText = (p.stringList("categories").firstOrNull().orEmpty() + " " + categoryTag)
            .lowercase()
        val category = when {
            "dair" in categoryText || "milk" in categoryText || "cheese" in categoryText -> ItemCategory.DAIRY
            "meat" in categoryText || "fish" in categoryText || "poultry" in categoryText -> ItemCategory.PROTEIN
            "fruit" in categoryText || "vegetable" in categoryText || "produce" in categoryText -> ItemCategory.PRODUCE
            "drink" in categoryText || "beverage" in categoryText || "juice" in categoryText ||
                "plant-based" in categoryText -> ItemCategory.BEVERAGES
            "snack" in categoryText || "biscuit" in categoryText || "chocolate" in categoryText -> ItemCategory.SNACKS
            "frozen" in categoryText -> ItemCategory.FROZEN
            "spice" in categoryText || "sauce" in categoryText || "condiment" in categoryText -> ItemCategory.PANTRY
            "cereal" in categoryText || "pasta" in categoryText || "rice" in categoryText || "bread" in categoryText -> ItemCategory.GRAINS
            else -> ItemCategory.OTHER
        }
        val zone = when (category) {
            ItemCategory.DAIRY, ItemCategory.PROTEIN, ItemCategory.PRODUCE -> StorageZone.FRIDGE
            ItemCategory.FROZEN -> StorageZone.FREEZER
            else -> StorageZone.PANTRY
        }
        val quantityText = p.str("quantity")
        val unit = when {
            Regex("\\bkg\\b", RegexOption.IGNORE_CASE).containsMatchIn(quantityText) -> "kg"
            Regex("\\bg\\b", RegexOption.IGNORE_CASE).containsMatchIn(quantityText) -> "g"
            Regex("\\bl\\b", RegexOption.IGNORE_CASE).containsMatchIn(quantityText) -> "L"
            Regex("\\bml\\b", RegexOption.IGNORE_CASE).containsMatchIn(quantityText) -> "ml"
            else -> "pc"
        }

        return RemoteProduct(
            barcode = barcode,
            name = name,
            brand = brand,
            emoji = "🔢",
            category = category,
            zone = zone,
            quantity = 1.0,
            unit = unit,
            confidence = 0.85,
            sourceLabel = "Open Food Facts"
        )
    }
}
