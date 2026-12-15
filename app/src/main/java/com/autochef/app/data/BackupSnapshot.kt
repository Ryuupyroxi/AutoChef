package com.autochef.app.data

import com.autochef.app.data.repository.ShoppingItem
import com.autochef.app.data.repository.ShoppingList
import com.autochef.app.domain.CookEvent
import com.autochef.app.domain.DietType
import com.autochef.app.domain.FitnessGoal
import com.autochef.app.domain.FoodItem
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.ItemSource
import com.autochef.app.domain.StorageZone
import com.autochef.app.domain.UserProfile
import com.autochef.app.domain.WasteEvent
import com.autochef.app.domain.WasteReason
import com.autochef.app.data.remote.MiniJson
import com.autochef.app.data.remote.MiniJson.arr
import com.autochef.app.data.remote.MiniJson.bool
import com.autochef.app.data.remote.MiniJson.dbl
import com.autochef.app.data.remote.MiniJson.int
import com.autochef.app.data.remote.MiniJson.obj
import com.autochef.app.data.remote.MiniJson.quoted
import com.autochef.app.data.remote.MiniJson.str
import com.autochef.app.data.remote.MiniJson.strOrNull

/**
 * Phase 5 — portable, versioned local backup snapshot.
 *
 * Format v1 stores the profile and every user-owned collection in one JSON
 * document. IDs are preserved only as opaque restore hints in the export;
 * repository import remaps shopping-list IDs because Room owns new row ids.
 * Unknown enum values restore safely to OTHER/ANY/BALANCED rather than
 * crashing a Senpai rescue operation.
 */
data class BackupSnapshot(
    val version: Int = CURRENT_VERSION,
    val exportedAtEpochDay: Long,
    val profile: UserProfile,
    val inventory: List<FoodItem>,
    val shoppingLists: List<ShoppingList>,
    val shoppingItems: List<ShoppingItem>,
    val cookEvents: List<CookEvent>,
    val wasteEvents: List<WasteEvent>
) {
    companion object { const val CURRENT_VERSION = 1 }
}

object BackupCodec {

    fun encode(snapshot: BackupSnapshot): String {
        val p = snapshot.profile
        val profile = listOf(
            "\"diet\":${quoted(p.diet.name)}",
            "\"goal\":${quoted(p.goal.name)}",
            "\"dailyCalorieTarget\":${p.dailyCalorieTarget}",
            "\"dailyProteinTargetG\":${p.dailyProteinTargetG}",
            "\"allergies\":[${p.allergies.sorted().joinToString(",") { quoted(it) }}]",
            "\"dislikes\":[${p.dislikes.sorted().joinToString(",") { quoted(it) }}]",
            "\"showFitnessTab\":${p.showFitnessTab}"
        ).joinToString(",")

        val inventory = snapshot.inventory.joinToString(",") { item ->
            listOf(
                "\"id\":${item.id}",
                "\"name\":${quoted(item.name)}",
                "\"emoji\":${quoted(item.emoji)}",
                "\"quantity\":${num(item.quantity)}",
                "\"unit\":${quoted(item.unit)}",
                "\"category\":${quoted(item.category.name)}",
                "\"zone\":${quoted(item.zone.name)}",
                "\"expiryEpochDay\":${item.expiryEpochDay?.toString() ?: "null"}",
                "\"source\":${quoted(item.source.name)}",
                "\"confidence\":${item.confidence?.let { num(it) } ?: "null"}",
                "\"notes\":${quoted(item.notes)}"
            ).joinToString(",", "{", "}")
        }
        val lists = snapshot.shoppingLists.joinToString(",") { list ->
            "{\"id\":${list.id},\"name\":${quoted(list.name)}}"
        }
        val items = snapshot.shoppingItems.joinToString(",") { item ->
            listOf(
                "\"id\":${item.id}",
                "\"listId\":${item.listId}",
                "\"name\":${quoted(item.name)}",
                "\"emoji\":${quoted(item.emoji)}",
                "\"quantity\":${num(item.quantity)}",
                "\"unit\":${quoted(item.unit)}",
                "\"checked\":${item.checked}",
                "\"sourceRecipe\":${item.sourceRecipe?.let { quoted(it) } ?: "null"}"
            ).joinToString(",", "{", "}")
        }
        val cooks = snapshot.cookEvents.joinToString(",") { c ->
            listOf(
                "\"id\":${c.id}",
                "\"recipeId\":${quoted(c.recipeId)}",
                "\"recipeTitle\":${quoted(c.recipeTitle)}",
                "\"emoji\":${quoted(c.emoji)}",
                "\"epochDay\":${c.epochDay}",
                "\"kcalPerServing\":${num(c.kcalPerServing)}",
                "\"proteinPerServingG\":${num(c.proteinPerServingG)}",
                "\"servings\":${c.servings}",
                "\"usedExpiringSoon\":${c.usedExpiringSoon}"
            ).joinToString(",", "{", "}")
        }
        val wastes = snapshot.wasteEvents.joinToString(",") { w ->
            listOf(
                "\"id\":${w.id}",
                "\"itemName\":${quoted(w.itemName)}",
                "\"emoji\":${quoted(w.emoji)}",
                "\"quantity\":${num(w.quantity)}",
                "\"unit\":${quoted(w.unit)}",
                "\"category\":${quoted(w.category)}",
                "\"epochDay\":${w.epochDay}",
                "\"reason\":${quoted(w.reason.name)}"
            ).joinToString(",", "{", "}")
        }

        return "{" +
            "\"app\":\"AutoChef\"," +
            "\"version\":${snapshot.version}," +
            "\"exportedAtEpochDay\":${snapshot.exportedAtEpochDay}," +
            "\"profile\":{$profile}," +
            "\"inventory\":[$inventory]," +
            "\"shoppingLists\":[$lists]," +
            "\"shoppingItems\":[$items]," +
            "\"cookEvents\":[$cooks]," +
            "\"wasteEvents\":[$wastes]" +
            "}"
    }

    fun decode(json: String): BackupSnapshot {
        val root = (MiniJson.parse(json) as? MiniJson.Value.Obj)?.fields
            ?: throw IllegalArgumentException("Backup root must be a JSON object")
        if (root.str("app") != "AutoChef") throw IllegalArgumentException("Not an Auto Chef backup")
        val version = root.int("version", 0)
        if (version != BackupSnapshot.CURRENT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version: $version")
        }

        val pf = root.obj("profile")
        val profile = UserProfile(
            diet = enumOr(pf.str("diet"), DietType.ANY),
            goal = enumOr(pf.str("goal"), FitnessGoal.BALANCED),
            dailyCalorieTarget = pf.int("dailyCalorieTarget", 2000).coerceIn(500, 20000),
            dailyProteinTargetG = pf.int("dailyProteinTargetG", 80).coerceIn(0, 2000),
            allergies = pf.arr("allergies").mapNotNull { (it as? MiniJson.Value.Str)?.value }
                .filter { it.isNotBlank() }.toSet(),
            dislikes = pf.arr("dislikes").mapNotNull { (it as? MiniJson.Value.Str)?.value }
                .filter { it.isNotBlank() }.toSet(),
            showFitnessTab = pf.bool("showFitnessTab", true)
        )

        val inventory = root.arr("inventory").mapNotNull { v ->
            val f = (v as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
            val name = f.str("name").trim()
            if (name.isBlank()) null else FoodItem(
                id = f.long("id"),
                name = name,
                emoji = f.str("emoji").ifBlank { "🥫" },
                quantity = f.dbl("quantity", 1.0).coerceAtLeast(0.0),
                unit = f.str("unit").ifBlank { "pc" },
                category = enumOr(f.str("category"), ItemCategory.OTHER),
                zone = enumOr(f.str("zone"), StorageZone.PANTRY),
                expiryEpochDay = f["expiryEpochDay"]?.let {
                    (it as? MiniJson.Value.Num)?.value?.toLong()
                },
                source = enumOr(f.str("source"), ItemSource.MANUAL),
                confidence = (f["confidence"] as? MiniJson.Value.Num)?.value?.coerceIn(0.0, 1.0),
                notes = f.str("notes")
            )
        }
        val lists = root.arr("shoppingLists").mapNotNull { v ->
            val f = (v as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
            val name = f.str("name").trim()
            if (name.isBlank()) null else ShoppingList(f.long("id"), name)
        }
        val items = root.arr("shoppingItems").mapNotNull { v ->
            val f = (v as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
            val name = f.str("name").trim()
            if (name.isBlank()) null else ShoppingItem(
                id = f.long("id"), listId = f.long("listId"), name = name,
                emoji = f.str("emoji").ifBlank { "🛒" }, quantity = f.dbl("quantity", 1.0).coerceAtLeast(0.0),
                unit = f.str("unit").ifBlank { "pc" }, checked = f.bool("checked"),
                sourceRecipe = f.strOrNull("sourceRecipe")
            )
        }
        val cooks = root.arr("cookEvents").mapNotNull { v ->
            val f = (v as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
            if (f.str("recipeId").isBlank()) null else CookEvent(
                id = f.long("id"), recipeId = f.str("recipeId"), recipeTitle = f.str("recipeTitle"),
                emoji = f.str("emoji").ifBlank { "🍽️" }, epochDay = f.long("epochDay"),
                kcalPerServing = f.dbl("kcalPerServing"), proteinPerServingG = f.dbl("proteinPerServingG"),
                servings = f.int("servings", 1).coerceAtLeast(1), usedExpiringSoon = f.bool("usedExpiringSoon")
            )
        }
        val wastes = root.arr("wasteEvents").mapNotNull { v ->
            val f = (v as? MiniJson.Value.Obj)?.fields ?: return@mapNotNull null
            if (f.str("itemName").isBlank()) null else WasteEvent(
                id = f.long("id"), itemName = f.str("itemName"), emoji = f.str("emoji").ifBlank { "🥫" },
                quantity = f.dbl("quantity", 1.0).coerceAtLeast(0.0), unit = f.str("unit").ifBlank { "pc" },
                category = f.str("category").ifBlank { "OTHER" }, epochDay = f.long("epochDay"),
                reason = enumOr(f.str("reason"), WasteReason.OTHER)
            )
        }

        return BackupSnapshot(
            version = version,
            exportedAtEpochDay = root.long("exportedAtEpochDay"),
            profile = profile,
            inventory = inventory,
            shoppingLists = lists,
            shoppingItems = items,
            cookEvents = cooks,
            wasteEvents = wastes
        )
    }

    private fun Map<String, MiniJson.Value>.long(key: String): Long = dbl(key).toLong()
    private fun num(v: Double): String =
        if (v.isFinite()) v.toString() else "0.0"
    private inline fun <reified T : Enum<T>> enumOr(raw: String, default: T): T =
        enumValues<T>().firstOrNull { it.name.equals(raw.trim(), true) } ?: default
}
