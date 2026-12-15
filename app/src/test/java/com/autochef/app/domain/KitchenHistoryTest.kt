package com.autochef.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * KitchenHistoryEngine: cook streaks, waste stats, expiry notices.
 * Fixed "today" (2026-12-15) so every assertion is deterministic.
 */
class KitchenHistoryTest {

    private val today: Long = LocalDate.of(2026, 12, 15).toEpochDay()

    private fun cook(dayOffset: Long, id: String = "r$dayOffset") = CookEvent(
        id = dayOffset, recipeId = id, recipeTitle = "Dish $id",
        epochDay = today + dayOffset, kcalPerServing = 500.0, proteinPerServingG = 30.0
    )

    private fun waste(name: String, dayOffset: Long, reason: WasteReason = WasteReason.EXPIRED, qty: Double = 1.0) =
        WasteEvent(itemName = name, epochDay = today + dayOffset, reason = reason, quantity = qty)

    // --- streaks ---

    @Test fun emptyHistoryHasZeroStreaks() {
        assertEquals(0 to 0, KitchenHistoryEngine.cookStreaks(emptyList(), today))
    }

    @Test fun streakEndingTodayCountsBack() {
        val cooks = listOf(cook(0), cook(-1), cook(-2))
        assertEquals(3 to 3, KitchenHistoryEngine.cookStreaks(cooks, today))
    }

    @Test fun streakAliveFromYesterdayWhenNothingCookedTodayYet() {
        val cooks = listOf(cook(-1), cook(-2))
        assertEquals(2 to 2, KitchenHistoryEngine.cookStreaks(cooks, today))
    }

    @Test fun gapBreaksCurrentButLongestSurvives() {
        val cooks = listOf(cook(-5), cook(-4), cook(-3), cook(-1))
        val (current, longest) = KitchenHistoryEngine.cookStreaks(cooks, today)
        assertEquals(1, current)   // yesterday only (today missing -> anchor yesterday)
        assertEquals(3, longest)
    }

    @Test fun oldStreakIsDeadAfterTwoMissedDays() {
        val cooks = listOf(cook(-3), cook(-4))
        assertEquals(0 to 2, KitchenHistoryEngine.cookStreaks(cooks, today))
    }

    @Test fun multipleCooksSameDayCountOnceForStreak() {
        val cooks = listOf(cook(-1, "a"), cook(-1, "b"), cook(-2, "c"))
        assertEquals(2 to 2, KitchenHistoryEngine.cookStreaks(cooks, today))
    }

    // --- today totals ---

    @Test fun todayTotalsSumPerServingValuesOnlyForToday() {
        val cooks = listOf(cook(0), cook(0, "x"), cook(-1))
        val (kcal, protein) = KitchenHistoryEngine.todayTotals(cooks, today)
        assertEquals(1000.0, kcal, 0.001)
        assertEquals(60.0, protein, 0.001)
    }

    // --- stats ---

    @Test fun statsWindowsAndWasteBreakdown() {
        val cooks = listOf(cook(0), cook(-3), cook(-10), cook(-40))
        val wastes = listOf(
            waste("Milk", -1, WasteReason.EXPIRED, 1.0),
            waste("Milk", -2, WasteReason.SPOILED, 2.0),
            waste("Eggs", -1, WasteReason.OVERBOUGHT, 12.0),
            waste("Ancient Rice", -45, WasteReason.STALE, 1.0) // outside 30d window
        )
        val s = KitchenHistoryEngine.stats(cooks, wastes, today)
        assertEquals(2, s.cooksLast7Days)
        assertEquals(3, s.cooksLast30Days)
        assertEquals(4, s.totalCooks)
        assertEquals(3, s.wasteEventsLast30Days)
        assertEquals(15.0, s.wasteQuantityLast30Days, 0.001)
        assertEquals(1, s.wasteByReason[WasteReason.EXPIRED])
        assertEquals(1, s.wasteByReason[WasteReason.SPOILED])
        assertEquals(listOf("Milk" to 2, "Eggs" to 1), s.topWastedNames)
    }

    // --- expiry notices ---

    private fun item(name: String, expiryOffset: Long?) = FoodItem(
        id = name.hashCode().toLong(), name = name,
        expiryEpochDay = expiryOffset?.let { today + it }
    )

    @Test fun noticesIncludeOverdueAndSoonestFirstExcludeFarAndUndated() {
        val items = listOf(
            item("Far future", 30),
            item("Undated", null),
            item("Late milk", -2),
            item("Eggs today", 0),
            item("Cheese in 3", 3),
            item("Yogurt in 4", 4) // outside default horizon, excluded
        )
        val notices = KitchenHistoryEngine.expiryNotices(items, today)
        assertEquals(listOf("Late milk", "Eggs today", "Cheese in 3"), notices.map { it.itemName })
        assertEquals(-2L, notices[0].daysUntilExpiry)
        assertEquals(0L, notices[1].daysUntilExpiry)
    }

    @Test fun widerHorizonAdmitsMoreItems() {
        val items = listOf(item("Yogurt in 4", 4))
        assertEquals(1, KitchenHistoryEngine.expiryNotices(items, today, horizonDays = 7).size)
        assertTrue(KitchenHistoryEngine.expiryNotices(items, today).isEmpty())
    }

    @Test fun expiredItemsBecomeExpiredWasteEvents() {
        val items = listOf(item("Old milk", -1), item("Fresh eggs", 5), item("Undated rice", null))
        val events = KitchenHistoryEngine.expiredWasteEvents(items, today)
        assertEquals(1, events.size)
        assertEquals("Old milk", events[0].itemName)
        assertEquals(WasteReason.EXPIRED, events[0].reason)
        assertEquals(today, events[0].epochDay)
    }
}
