package com.autochef.app.data

import com.autochef.app.data.remote.OpenFoodFactsParser
import com.autochef.app.data.remote.RemoteRecipeParser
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAndBackupTest {

    @Test fun parsesTopLevelRecipeArrayAndNestedNutrition() {
        val json = """
            [{"id":"remote-1","title":"Remote Soup","emoji":"🍲","minutes":20,"servings":4,
              "ingredients":[{"name":"Tomatoes","quantity":2,"unit":"pc"},{"name":"Garlic"}],
              "steps":["Chop","Simmer"],
              "nutrition":{"caloriesKcal":800,"proteinG":40,"carbsG":90,"fatG":20},
              "diets":["VEGETARIAN"],"tags":["quick"]},
             {"title":"No Ingredients Skipped"}]
        """.trimIndent()
        val recipes = RemoteRecipeParser.parseRecipes(json)
        assertEquals(1, recipes.size)
        assertEquals("Remote Soup", recipes[0].title)
        assertEquals(2, recipes[0].ingredients.size)
        assertEquals(200.0, recipes[0].caloriesPerServing, 0.001)
        assertEquals(setOf(DietType.VEGETARIAN), recipes[0].diets)
    }

    @Test fun parsesWrappedAndMealDbShapes() {
        val wrapped = """{"results":[{"recipe":{"id":"r2","name":"Wrapped Dish","ingredients":["Rice","Beans"]}}]}"""
        assertEquals("Wrapped Dish", RemoteRecipeParser.parseRecipes(wrapped).single().title)
        val mealDb = """{"meals":[{"idMeal":"52772","strMeal":"Teriyaki Chicken","strIngredients":["Chicken"]}]}"""
        val parsed = RemoteRecipeParser.parseRecipes(mealDb).single()
        assertEquals("52772", parsed.id)
        assertEquals("Teriyaki Chicken", parsed.title)
    }

    @Test fun malformedJsonYieldsEmptyRemoteList() {
        assertTrue(RemoteRecipeParser.parseRecipes("{not json").isEmpty())
        assertTrue(RemoteRecipeParser.parseRecipes("""{"x":1} trailing""").isEmpty())
    }

    @Test fun parsesOpenFoodFactsProduct() {
        val json = """
            {"status":1,"product":{"product_name":"Oat Milk","brands":"Oatly, Other",
             "categories_tags":["en:dairies","en:plant-based-foods-and-beverages"],
             "quantity":"1 L"}}
        """.trimIndent()
        val product = OpenFoodFactsParser.parseProduct(json, "0737628065192")
        assertNotNull(product)
        assertEquals("Oat Milk", product!!.name)
        assertEquals("Oatly", product.brand)
        assertEquals(ItemCategory.DAIRY, product.category)
        assertEquals(StorageZone.FRIDGE, product.zone)
        assertEquals("L", product.unit)
    }

    @Test fun unknownBarcodeReturnsNullForStubFallback() {
        assertNull(OpenFoodFactsParser.parseProduct("""{"status":0}""", "0000000000000"))
        assertNull(OpenFoodFactsParser.parseProduct("""{"status":1,"product":{}}""", "0000000000000"))
    }

    private fun sample() = BackupSnapshot(
        exportedAtEpochDay = 20780L,
        profile = UserProfile(
            diet = DietType.VEGETARIAN, goal = FitnessGoal.MUSCLE_GAIN,
            dailyCalorieTarget = 2500, dailyProteinTargetG = 120,
            allergies = setOf("peanuts"), dislikes = setOf("olives"),
            showFitnessTab = false
        ),
        inventory = listOf(
            FoodItem(9L, "Milk \"2%\"", "🥛", 1.5, "L", ItemCategory.DAIRY, StorageZone.FRIDGE, 20790L, ItemSource.BARCODE, 0.85, "line\nbreak")
        ),
        shoppingLists = listOf(ShoppingList(3L, "Weekly")),
        shoppingItems = listOf(ShoppingItem(8L, 3L, "Eggs", "🥚", 12.0, "pc", true, "Omelette")),
        cookEvents = listOf(CookEvent(4L, "r1", "Soup", "🍲", 20779L, 500.0, 30.0, 2, true)),
        wasteEvents = listOf(WasteEvent(5L, "Milk", "🥛", 1.0, "L", "DAIRY", 20778L, WasteReason.EXPIRED))
    )

    @Test fun backupRoundTripsEveryCollection() {
        val original = sample()
        val decoded = BackupCodec.decode(BackupCodec.encode(original))
        assertEquals(original.profile, decoded.profile)
        assertEquals(original.inventory, decoded.inventory)
        assertEquals(original.shoppingLists, decoded.shoppingLists)
        assertEquals(original.shoppingItems, decoded.shoppingItems)
        assertEquals(original.cookEvents, decoded.cookEvents)
        assertEquals(original.wasteEvents, decoded.wasteEvents)
        assertEquals(20780L, decoded.exportedAtEpochDay)
    }

    @Test fun backupRejectsForeignOrFuturePayloads() {
        assertTrue(runCatching { BackupCodec.decode("""{"app":"Other","version":1}""") }.isFailure)
        assertTrue(runCatching { BackupCodec.decode("""{"app":"AutoChef","version":99}""") }.isFailure)
        assertTrue(runCatching { BackupCodec.decode("{broken") }.isFailure)
    }

    @Test fun backupToleratesUnknownEnumValues() {
        val json = BackupCodec.encode(sample()).replace("\"DAIRY\"", "\"MYSTERY\"")
        val decoded = BackupCodec.decode(json)
        assertEquals(ItemCategory.OTHER, decoded.inventory.single().category)
    }
}
