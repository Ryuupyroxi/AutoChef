package com.autochef.app.domain

/**
 * Phase 4 — kitchen history engine (pure Kotlin, JVM-testable).
 *
 * Everything the streak / waste / expiry-reminder features need as *logic*,
 * with no Android, Room, or WorkManager types, so the whole slice is verified
 * by the local kotlinc + JUnit gate before any Android-only code touches it.
 *
 * Honesty rules (Senpai-locked):
 *  - A "cook" is only ever recorded when the user actually cooks a recipe
 *    (ViewModel.cookRecipe). Streaks come from real cook events, never from
 *    opening the app or logging in.
 *  - A "waste" event is only recorded when the user explicitly marks an item
 *    wasted / discards it as expired. Plain deletes for typos must NOT
 *    silently inflate waste stats.
 *  - Expiry notices are *proposals* to look: they never auto-delete stock.
 */

enum class WasteReason(val label: String) {
    EXPIRED("Expired"),
    SPOILED("Spoiled"),
    STALE("Stale"),
    OVERBOUGHT("Bought too much"),
    DAMAGED("Damaged"),
    OTHER("Other")
}

/** One real cooking event. Nutrition is per-serving (matches Recipe helpers). */
data class CookEvent(
    val id: Long = 0,
    val recipeId: String,
    val recipeTitle: String,
    val emoji: String = "🍽️",
    val epochDay: Long,
    val kcalPerServing: Double = 0.0,
    val proteinPerServingG: Double = 0.0,
    val servings: Int = 1,
    val usedExpiringSoon: Boolean = false
)

/** One explicit waste/discard event for an inventory item. */
data class WasteEvent(
    val id: Long = 0,
    val itemName: String,
    val emoji: String = "🥫",
    val quantity: Double = 1.0,
    val unit: String = "pc",
    val category: String = ItemCategory.OTHER.name,
    val epochDay: Long,
    val reason: WasteReason = WasteReason.OTHER
)

/** An item that wants attention before (or already past) its expiry date. */
data class ExpiryNotice(
    val itemId: Long,
    val itemName: String,
    val emoji: String,
    /** expiryEpochDay - today: negative = overdue, 0 = today, positive = in N days. */
    val daysUntilExpiry: Long
)

/** Aggregated kitchen stats surfaced on Home / Fitness. */
data class KitchenStats(
    /** Consecutive cook days ending today (or yesterday, if today has no cook yet). */
    val currentCookStreakDays: Int = 0,
    val longestCookStreakDays: Int = 0,
    val cooksLast7Days: Int = 0,
    val cooksLast30Days: Int = 0,
    val totalCooks: Int = 0,
    val wasteEventsLast30Days: Int = 0,
    val wasteQuantityLast30Days: Double = 0.0,
    val wasteByReason: Map<WasteReason, Int> = emptyMap(),
    /** (item name, count) most wasted in the last 30 days, max 3. */
    val topWastedNames: List<Pair<String, Int>> = emptyList()
)

object KitchenHistoryEngine {

    private fun cookDays(cooks: List<CookEvent>): List<Long> =
        cooks.map { it.epochDay }.distinct().sorted()

    /**
     * (current, longest) cook streaks in days.
     * Current streak counts back from today when today has a cook, else from
     * yesterday (streak not yet broken — you simply have not cooked *today*),
     * else 0. Multiple cooks on one day count once.
     */
    fun cookStreaks(cooks: List<CookEvent>, todayEpochDay: Long): Pair<Int, Int> {
        val days = cookDays(cooks)
        if (days.isEmpty()) return 0 to 0
        val set = days.toSet()

        var longest = 1
        var run = 1
        for (i in 1 until days.size) {
            if (days[i] == days[i - 1] + 1) {
                run++
                if (run > longest) longest = run
            } else run = 1
        }

        val anchor = when {
            todayEpochDay in set -> todayEpochDay
            (todayEpochDay - 1) in set -> todayEpochDay - 1
            else -> return 0 to longest
        }
        var current = 0
        var d = anchor
        while (d in set) {
            current++
            d--
        }
        return current to longest
    }

    /** Today's per-serving kcal + protein totals from real cook events. */
    fun todayTotals(cooks: List<CookEvent>, todayEpochDay: Long): Pair<Double, Double> {
        val todays = cooks.filter { it.epochDay == todayEpochDay }
        return todays.sumOf { it.kcalPerServing } to todays.sumOf { it.proteinPerServingG }
    }

    fun stats(
        cooks: List<CookEvent>,
        wastes: List<WasteEvent>,
        todayEpochDay: Long
    ): KitchenStats {
        val (current, longest) = cookStreaks(cooks, todayEpochDay)
        val last7Start = todayEpochDay - 6
        val last30Start = todayEpochDay - 29
        val recentWastes = wastes.filter { it.epochDay in last30Start..todayEpochDay }
        val byReason = recentWastes.groupingBy { it.reason }.eachCount()
        val topWasted = recentWastes
            .groupingBy { it.itemName }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .take(3)
            .map { it.key to it.value }
        return KitchenStats(
            currentCookStreakDays = current,
            longestCookStreakDays = longest,
            cooksLast7Days = cooks.count { it.epochDay in last7Start..todayEpochDay },
            cooksLast30Days = cooks.count { it.epochDay in last30Start..todayEpochDay },
            totalCooks = cooks.size,
            wasteEventsLast30Days = recentWastes.size,
            wasteQuantityLast30Days = recentWastes.sumOf { it.quantity },
            wasteByReason = byReason,
            topWastedNames = topWasted
        )
    }

    /**
     * Items expiring within [horizonDays] (default 3) plus anything already
     * overdue, most urgent first. Items with no expiry date never appear —
     * we only nag about dates we actually know.
     */
    fun expiryNotices(
        items: List<FoodItem>,
        todayEpochDay: Long,
        horizonDays: Int = 3
    ): List<ExpiryNotice> {
        val horizon = todayEpochDay + horizonDays
        return items
            .mapNotNull { item ->
                val expiry = item.expiryEpochDay ?: return@mapNotNull null
                if (expiry > horizon) null
                else ExpiryNotice(item.id, item.name, item.emoji, expiry - todayEpochDay)
            }
            .sortedWith(compareBy<ExpiryNotice> { it.daysUntilExpiry }.thenBy { it.itemName.lowercase() })
    }

    /** Waste events for inventory rows already past expiry (reason EXPIRED). */
    fun expiredWasteEvents(items: List<FoodItem>, todayEpochDay: Long): List<WasteEvent> =
        items
            .filter { it.expiryEpochDay != null && it.expiryEpochDay < todayEpochDay }
            .map { item ->
                WasteEvent(
                    itemName = item.name,
                    emoji = item.emoji,
                    quantity = item.quantity,
                    unit = item.unit,
                    category = item.category.name,
                    epochDay = todayEpochDay,
                    reason = WasteReason.EXPIRED
                )
            }
}
