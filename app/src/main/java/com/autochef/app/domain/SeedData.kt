package com.autochef.app.domain

import java.time.LocalDate

/**
 * Offline seed library: starter inventory + 12 recipes spanning the major diet
 * profiles. Phase 5 swaps this for a remote recipe API behind the repository;
 * the seed stays as the offline fallback.
 */
object SeedData {

    fun starterInventory(today: LocalDate = LocalDate.now()): List<FoodItem> = listOf(
        FoodItem(name = "Eggs", emoji = "🥚", quantity = 9.0, unit = "pc",
            category = ItemCategory.DAIRY, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(9).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Milk", emoji = "🥛", quantity = 1.0, unit = "L",
            category = ItemCategory.DAIRY, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(4).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Cheddar cheese", emoji = "🧀", quantity = 1.0, unit = "pack",
            category = ItemCategory.DAIRY, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(12).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Chicken breast", emoji = "🍗", quantity = 2.0, unit = "pc",
            category = ItemCategory.PROTEIN, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(2).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Tomatoes", emoji = "🍅", quantity = 4.0, unit = "pc",
            category = ItemCategory.PRODUCE, zone = StorageZone.COUNTER,
            expiryEpochDay = today.plusDays(3).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Onion", emoji = "🧅", quantity = 3.0, unit = "pc",
            category = ItemCategory.PRODUCE, zone = StorageZone.CABINET, source = ItemSource.MANUAL),
        ItemGarlic(today),
        FoodItem(name = "Butter", emoji = "🧈", quantity = 1.0, unit = "pack",
            category = ItemCategory.DAIRY, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(20).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Olive oil", emoji = "🫒", quantity = 1.0, unit = "bottle",
            category = ItemCategory.PANTRY, zone = StorageZone.PANTRY, source = ItemSource.MANUAL),
        FoodItem(name = "Salt", emoji = "🧂", quantity = 1.0, unit = "pack",
            category = ItemCategory.SPICES, zone = StorageZone.CABINET, source = ItemSource.MANUAL),
        FoodItem(name = "Black pepper", emoji = "🌶️", quantity = 1.0, unit = "pack",
            category = ItemCategory.SPICES, zone = StorageZone.CABINET, source = ItemSource.MANUAL),
        FoodItem(name = "Rice", emoji = "🍚", quantity = 2.0, unit = "kg",
            category = ItemCategory.GRAINS, zone = StorageZone.PANTRY, source = ItemSource.MANUAL),
        FoodItem(name = "Pasta", emoji = "🍝", quantity = 1.0, unit = "pack",
            category = ItemCategory.GRAINS, zone = StorageZone.PANTRY, source = ItemSource.MANUAL),
        FoodItem(name = "Soy sauce", emoji = "🍶", quantity = 1.0, unit = "bottle",
            category = ItemCategory.PANTRY, zone = StorageZone.PANTRY, source = ItemSource.MANUAL),
        FoodItem(name = "Spinach", emoji = "🥬", quantity = 1.0, unit = "bag",
            category = ItemCategory.PRODUCE, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(2).toEpochDay(), source = ItemSource.MANUAL),
        FoodItem(name = "Lemon", emoji = "🍋", quantity = 2.0, unit = "pc",
            category = ItemCategory.PRODUCE, zone = StorageZone.FRIDGE,
            expiryEpochDay = today.plusDays(7).toEpochDay(), source = ItemSource.MANUAL)
    )

    private fun ItemGarlic(today: LocalDate) = FoodItem(
        name = "Garlic", emoji = "🧄", quantity = 1.0, unit = "bulb",
        category = ItemCategory.PRODUCE, zone = StorageZone.CABINET, source = ItemSource.MANUAL
    )

    val pantryStaples: List<FoodItem> = listOf(
        "Eggs", "Milk", "Butter", "Bread", "Cheese", "Rice", "Pasta", "Olive oil",
        "Salt", "Black pepper", "Flour", "Sugar", "Coffee", "Tea", "Onion", "Garlic"
    ).map { FoodItem(name = it, emoji = emojiFor(it)) }

    fun emojiFor(name: String): String {
        val n = name.lowercase()
        return when {
            "egg" in n -> "🥚"; "milk" in n -> "🥛"; "cheese" in n -> "🧀"; "butter" in n -> "🧈"
            "bread" in n -> "🍞"; "rice" in n -> "🍚"; "pasta" in n -> "🍝"; "oil" in n -> "🫒"
            "salt" in n -> "🧂"; "pepper" in n -> "🌶️"; "flour" in n -> "🌾"; "sugar" in n -> "🍬"
            "coffee" in n -> "☕"; "tea" in n -> "🍵"; "onion" in n -> "🧅"; "garlic" in n -> "🧄"
            "chicken" in n -> "🍗"; "beef" in n -> "🥩"; "fish" in n || "salmon" in n -> "🐟"
            "tomato" in n -> "🍅"; "potato" in n -> "🥔"; "carrot" in n -> "🥕"; "apple" in n -> "🍎"
            "banana" in n -> "🍌"; "lemon" in n -> "🍋"; "spinach" in n || "lettuce" in n -> "🥬"
            "cream" in n -> "🥛"; "yogurt" in n || "yoghurt" in n -> "🍦"; "honey" in n -> "🍯"
            "bean" in n -> "🫘"; "tofu" in n -> "🍢"; "avocado" in n -> "🥑"; "broccoli" in n -> "🥦"
            "mushroom" in n -> "🍄"; "corn" in n -> "🌽"; "shrimp" in n -> "🦐"
            else -> "🥫"
        }
    }

    // ~280 kcal protein snack kept inside the Keto/Mediterranean sets as a light option.
    val recipes: List<Recipe> = listOf(
        Recipe(
            id = "creamy-garlic-chicken-pasta",
            title = "Creamy Garlic Chicken Pasta",
            emoji = "🍝",
            description = "Weeknight comfort: seared chicken in a garlicky cream sauce over pasta.",
            minutes = 25, servings = 2, difficulty = "Easy", cuisine = "Italian",
            ingredients = listOf(
                RecipeIngredient("Pasta", 1.0, "pack", emoji = "🍝"),
                RecipeIngredient("Chicken breast", 2.0, "pc", emoji = "🍗"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Butter", 1.0, "pack", emoji = "🧈"),
                RecipeIngredient("Heavy cream", 1.0, "cup", emoji = "🥛"),
                RecipeIngredient("Parmesan", 0.5, "cup", emoji = "🧀"),
                RecipeIngredient("Salt", 1.0, "tsp", emoji = "🧂"),
                RecipeIngredient("Black pepper", 1.0, "tsp", optional = true, emoji = "🌶️")
            ),
            steps = listOf(
                "Boil salted water and cook the pasta until just tender; reserve a cup of pasta water.",
                "Season chicken with salt and pepper; sear in butter until golden, then rest and slice.",
                "In the same pan, melt butter, add garlic for 30 seconds, pour in cream and simmer gently.",
                "Stir in parmesan until the sauce turns silky; loosen with pasta water if needed.",
                "Toss pasta and chicken through the sauce; serve immediately."
            ),
            nutrition = Nutrition(1240.0, 62.0, 96.0, 66.0, 6.0),
            diets = setOf(DietType.HIGH_PROTEIN),
            tags = setOf("comfort-food", "weeknight", "kid-friendly")
        ),
        Recipe(
            id = "veggie-stir-fry-rice",
            title = "Veggie Stir-Fry Rice",
            emoji = "🍳",
            description = "A colorful one-pan stir fry that rescues whatever vegetables are in your fridge.",
            minutes = 15, servings = 2, difficulty = "Easy", cuisine = "Asian Fusion",
            ingredients = listOf(
                RecipeIngredient("Rice", 1.0, "cup", emoji = "🍚"),
                RecipeIngredient("Eggs", 2.0, "pc", emoji = "🥚"),
                RecipeIngredient("Soy sauce", 2.0, "tbsp", emoji = "🍶"),
                RecipeIngredient("Olive oil", 1.0, "tbsp", emoji = "🫒"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Onion", 1.0, "pc", emoji = "🧅"),
                RecipeIngredient("Carrots", 2.0, "pc", optional = true, emoji = "🥕"),
                RecipeIngredient("Frozen peas", 1.0, "cup", optional = true, emoji = "🫛")
            ),
            steps = listOf(
                "Cook the rice and let it cool slightly so it fries instead of steaming.",
                "Scramble the eggs in hot oil, set aside.",
                "Stir-fry onion, garlic and carrots until softened; add peas.",
                "Add rice and soy sauce; toss until glossy, fold the eggs back in."
            ),
            nutrition = Nutrition(880.0, 28.0, 118.0, 32.0, 10.0),
            diets = setOf(DietType.VEGETARIAN, DietType.LOW_CARB),
            tags = setOf("one-pan", "budget", "20-minute")
        ),
        Recipe(
            id = "mediterranean-chicken-bowl",
            title = "Mediterranean Chicken Bowl",
            emoji = "🥗",
            description = "Grilled chicken, lemony rice and crunchy veg with a tahini drizzle.",
            minutes = 30, servings = 2, difficulty = "Medium", cuisine = "Mediterranean",
            ingredients = listOf(
                RecipeIngredient("Chicken breast", 2.0, "pc", emoji = "🍗"),
                RecipeIngredient("Rice", 1.0, "cup", emoji = "🍚"),
                RecipeIngredient("Tomatoes", 2.0, "pc", emoji = "🍅"),
                RecipeIngredient("Lemon", 1.0, "pc", emoji = "🍋"),
                RecipeIngredient("Olive oil", 1.0, "tbsp", emoji = "🫒"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Spinach", 1.0, "bag", optional = true, emoji = "🥬"),
                RecipeIngredient("Hummus", 0.5, "cup", optional = true, emoji = "🫕")
            ),
            steps = listOf(
                "Marinate chicken in lemon juice, garlic, olive oil and salt for at least 10 minutes.",
                "Cook rice; grill or pan-sear the chicken until charred at the edges.",
                "Slice chicken; build bowls over rice with tomato, spinach and hummus.",
                "Finish with lemon wedges and a drizzle of olive oil."
            ),
            nutrition = Nutrition(1020.0, 68.0, 84.0, 42.0, 8.0),
            diets = setOf(DietType.MEDITERRANEAN, DietType.HIGH_PROTEIN, DietType.GLUTEN_FREE),
            tags = setOf("meal-prep", "fresh", "bowl")
        ),
        Recipe(
            id = "spinach-feta-omelette",
            title = "Spinach & Feta Omelette",
            emoji = "🍳",
            description = "Fluffy eggs, wilted spinach and salty feta — breakfast or a light dinner.",
            minutes = 10, servings = 1, difficulty = "Easy", cuisine = "Mediterranean",
            ingredients = listOf(
                RecipeIngredient("Eggs", 3.0, "pc", emoji = "🥚"),
                RecipeIngredient("Spinach", 1.0, "bag", emoji = "🥬"),
                RecipeIngredient("Feta cheese", 40.0, "g", emoji = "🧀"),
                RecipeIngredient("Butter", 1.0, "tbsp", emoji = "🧈"),
                RecipeIngredient("Tomatoes", 1.0, "pc", optional = true, emoji = "🍅")
            ),
            steps = listOf(
                "Whisk eggs with a pinch of salt until uniform.",
                "Melt butter on medium-low; wilt the spinach for 1 minute.",
                "Pour in eggs, gently stir, then let set.",
                "Scatter feta over half, fold, and slide onto a plate."
            ),
            nutrition = Nutrition(380.0, 24.0, 8.0, 28.0, 3.0),
            diets = setOf(DietType.VEGETARIAN, DietType.KETO, DietType.LOW_CARB, DietType.MEDITERRANEAN, DietType.GLUTEN_FREE),
            tags = setOf("10-minute", "breakfast", "quick")
        ),
        Recipe(
            id = "chicken-tomato-skillet",
            title = "Chicken & Tomato Skillet",
            emoji = "🍅",
            description = "One-pan chicken simmered in garlicky tomato sauce — great over rice or pasta.",
            minutes = 25, servings = 2, difficulty = "Easy", cuisine = "Home",
            ingredients = listOf(
                RecipeIngredient("Chicken breast", 2.0, "pc", emoji = "🍗"),
                RecipeIngredient("Tomatoes", 4.0, "pc", emoji = "🍅"),
                RecipeIngredient("Onion", 1.0, "pc", emoji = "🧅"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Olive oil", 1.0, "tbsp", emoji = "🫒"),
                RecipeIngredient("Salt", 1.0, "tsp", emoji = "🧂"),
                RecipeIngredient("Black pepper", 1.0, "tsp", optional = true, emoji = "🌶️"),
                RecipeIngredient("Basil", 4.0, "leaves", optional = true, emoji = "🌿")
            ),
            steps = listOf(
                "Sear seasoned chicken in olive oil until golden; remove.",
                "Soften onion and garlic in the same pan, add chopped tomatoes and simmer 10 minutes.",
                "Return chicken to the sauce and cook through.",
                "Rest 2 minutes, tear basil over the top, serve."
            ),
            nutrition = Nutrition(900.0, 66.0, 22.0, 58.0, 6.0),
            diets = setOf(DietType.KETO, DietType.LOW_CARB, DietType.PALEO, DietType.GLUTEN_FREE, DietType.HIGH_PROTEIN),
            tags = setOf("one-pan", "no-pasta-option")
        ),
        Recipe(
            id = "lemon-garlic-salmon",
            title = "Lemon Garlic Salmon",
            emoji = "🐟",
            description = "Crispy-skinned salmon with a bright lemon-garlic pan sauce and greens.",
            minutes = 20, servings = 2, difficulty = "Medium", cuisine = "Nordic",
            ingredients = listOf(
                RecipeIngredient("Salmon fillets", 2.0, "pc", emoji = "🐟"),
                RecipeIngredient("Lemon", 1.0, "pc", emoji = "🍋"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Butter", 1.0, "tbsp", emoji = "🧈"),
                RecipeIngredient("Olive oil", 1.0, "tbsp", emoji = "🫒"),
                RecipeIngredient("Spinach", 1.0, "bag", optional = true, emoji = "🥬"),
                RecipeIngredient("Rice", 1.0, "cup", optional = true, emoji = "🍚")
            ),
            steps = listOf(
                "Pat salmon very dry; season generously with salt.",
                "Sear skin-side down in hot oil, pressing gently for the first minute, 6 minutes total.",
                "Flip, add butter, garlic and lemon; baste for 1-2 minutes.",
                "Serve over wilted spinach or rice."
            ),
            nutrition = Nutrition(980.0, 58.0, 6.0, 74.0, 2.0),
            diets = setOf(DietType.KETO, DietType.PALEO, DietType.LOW_CARB, DietType.GLUTEN_FREE, DietType.MEDITERRANEAN, DietType.HIGH_PROTEIN),
            tags = setOf("omega-3", "date-night", "quick")
        ),
        Recipe(
            id = "beef-tacos",
            title = "Beef Tacos with Slaw",
            emoji = "🌮",
            description = "Spiced beef, crunchy cabbage slaw and lime in warm tortillas.",
            minutes = 25, servings = 4, difficulty = "Easy", cuisine = "Mexican",
            ingredients = listOf(
                RecipeIngredient("Ground beef", 500.0, "g", emoji = "🥩"),
                RecipeIngredient("Tortillas", 8.0, "pc", emoji = "🫓"),
                RecipeIngredient("Onion", 1.0, "pc", emoji = "🧅"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Cabbage", 0.5, "head", emoji = "🥬"),
                RecipeIngredient("Lime", 1.0, "pc", emoji = "🍋"),
                RecipeIngredient("Cheddar cheese", 100.0, "g", optional = true, emoji = "🧀"),
                RecipeIngredient("Chili powder", 1.0, "tbsp", optional = true, emoji = "🌶️")
            ),
            steps = listOf(
                "Brown the beef with onion and garlic; drain, add spices and a splash of water.",
                "Shred cabbage, toss with lime juice and salt.",
                "Warm tortillas; fill with beef, slaw and cheese."
            ),
            nutrition = Nutrition(2320.0, 120.0, 180.0, 116.0, 16.0),
            diets = setOf(DietType.HIGH_PROTEIN),
            tags = setOf("crowd-pleaser", "taco-tuesday")
        ),
        Recipe(
            id = "tofu-veggie-curry",
            title = "Tofu Veggie Curry",
            emoji = "🍛",
            description = "A gentle coconut curry loaded with vegetables and crispy tofu.",
            minutes = 30, servings = 3, difficulty = "Medium", cuisine = "Thai",
            ingredients = listOf(
                RecipeIngredient("Tofu", 400.0, "g", emoji = "🍢"),
                RecipeIngredient("Coconut milk", 1.0, "can", emoji = "🥥"),
                RecipeIngredient("Curry paste", 2.0, "tbsp", emoji = "🍛"),
                RecipeIngredient("Potatoes", 2.0, "pc", emoji = "🥔"),
                RecipeIngredient("Carrots", 2.0, "pc", emoji = "🥕"),
                RecipeIngredient("Onion", 1.0, "pc", emoji = "🧅"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Rice", 1.0, "cup", optional = true, emoji = "🍚"),
                RecipeIngredient("Lime", 1.0, "pc", optional = true, emoji = "🍋")
            ),
            steps = listOf(
                "Press and cube tofu; sear until golden; set aside.",
                "Fry curry paste in coconut cream until fragrant; add remaining coconut milk.",
                "Simmer potatoes and carrots in the curry until tender.",
                "Return tofu, season with salt and lime; serve over rice."
            ),
            nutrition = Nutrition(1530.0, 39.0, 126.0, 96.0, 15.0),
            diets = setOf(DietType.VEGAN, DietType.VEGETARIAN, DietType.GLUTEN_FREE),
            tags = setOf("plant-based", "cozy", "batch-cook")
        ),
        Recipe(
            id = "avocado-toast-egg",
            title = "Avocado Toast with Poached Egg",
            emoji = "🥑",
            description = "Sourdough, smashed avocado, chili flakes and a jammy poached egg.",
            minutes = 10, servings = 1, difficulty = "Easy", cuisine = "Cafe",
            ingredients = listOf(
                RecipeIngredient("Bread", 2.0, "slices", emoji = "🍞"),
                RecipeIngredient("Avocado", 1.0, "pc", emoji = "🥑"),
                RecipeIngredient("Eggs", 1.0, "pc", emoji = "🥚"),
                RecipeIngredient("Lemon", 0.5, "pc", emoji = "🍋"),
                RecipeIngredient("Salt", 1.0, "pinch", emoji = "🧂"),
                RecipeIngredient("Chili flakes", 1.0, "pinch", optional = true, emoji = "🌶️")
            ),
            steps = listOf(
                "Toast the bread until deeply golden.",
                "Smash avocado with lemon juice and salt.",
                "Poach the egg for 3 minutes until the white is set and yolk runny.",
                "Build the toast: avocado, egg, chili flakes."
            ),
            nutrition = Nutrition(410.0, 16.0, 34.0, 24.0, 10.0),
            diets = setOf(DietType.VEGETARIAN),
            tags = setOf("breakfast", "brunch")
        ),
        Recipe(
            id = "keto-beef-lettuce-wraps",
            title = "Keto Beef Lettuce Wraps",
            emoji = "🥬",
            description = "Savory sesame beef spooned into crisp lettuce cups — 3g net carbs per serving.",
            minutes = 15, servings = 2, difficulty = "Easy", cuisine = "Asian Fusion",
            ingredients = listOf(
                RecipeIngredient("Ground beef", 400.0, "g", emoji = "🥩"),
                RecipeIngredient("Lettuce", 1.0, "head", emoji = "🥬"),
                RecipeIngredient("Soy sauce", 2.0, "tbsp", emoji = "🍶"),
                RecipeIngredient("Garlic", 1.0, "bulb", emoji = "🧄"),
                RecipeIngredient("Sesame oil", 1.0, "tsp", emoji = "🫒"),
                RecipeIngredient("Green onions", 2.0, "pc", optional = true, emoji = "🧅"),
                RecipeIngredient("Sesame seeds", 1.0, "tsp", optional = true, emoji = "🌱")
            ),
            steps = listOf(
                "Brown beef until crisp at the edges; drain excess fat.",
                "Add garlic, soy sauce and sesame oil; toss for 1 minute.",
                "Spoon into lettuce leaves; top with green onions and sesame."
            ),
            nutrition = Nutrition(760.0, 52.0, 10.0, 56.0, 4.0),
            diets = setOf(DietType.KETO, DietType.LOW_CARB, DietType.GLUTEN_FREE, DietType.HIGH_PROTEIN),
            tags = setOf("low-carb", "quick", "no-cook-greens")
        ),
        Recipe(
            id = "protein-power-bowl",
            title = "Protein Power Bowl (Muscle Gain)",
            emoji = "💪",
            description = "Chicken, eggs, quinoa and greens engineered for ~48g protein.",
            minutes = 25, servings = 1, difficulty = "Easy", cuisine = "Fitness",
            ingredients = listOf(
                RecipeIngredient("Chicken breast", 1.0, "pc", emoji = "🍗"),
                RecipeIngredient("Eggs", 2.0, "pc", emoji = "🥚"),
                RecipeIngredient("Quinoa", 0.75, "cup", emoji = "🌾"),
                RecipeIngredient("Spinach", 1.0, "bag", emoji = "🥬"),
                RecipeIngredient("Olive oil", 1.0, "tbsp", emoji = "🫒"),
                RecipeIngredient("Greek yogurt", 0.5, "cup", optional = true, emoji = "🍦")
            ),
            steps = listOf(
                "Cook quinoa; grill seasoned chicken and slice.",
                "Soft-boil the eggs for 8 minutes, peel and halve.",
                "Bowl it up: quinoa, spinach, chicken, eggs; dress with yogurt and lemon."
            ),
            nutrition = Nutrition(760.0, 52.0, 48.0, 36.0, 7.0),
            diets = setOf(DietType.HIGH_PROTEIN, DietType.GLUTEN_FREE),
            tags = setOf("fitness", "meal-prep", "post-workout")
        ),
        Recipe(
            id = "banana-oat-pancakes",
            title = "Banana Oat Pancakes (Vegan)",
            emoji = "🥞",
            description = "Three-ingredient pancakes: banana, oats and plant milk. Sweetened by the banana itself.",
            minutes = 15, servings = 2, difficulty = "Easy", cuisine = "Home",
            ingredients = listOf(
                RecipeIngredient("Bananas", 2.0, "pc", emoji = "🍌"),
                RecipeIngredient("Rolled oats", 1.0, "cup", emoji = "🌾"),
                RecipeIngredient("Plant milk", 0.75, "cup", emoji = "🥛"),
                RecipeIngredient("Baking powder", 1.0, "tsp", optional = true, emoji = "🧂"),
                RecipeIngredient("Maple syrup", 2.0, "tbsp", optional = true, emoji = "🍯")
            ),
            steps = listOf(
                "Blend banana, oats and plant milk into a thick batter; rest 5 minutes.",
                "Ladle small pancakes into a lightly oiled pan, 2 minutes per side.",
                "Stack and drizzle with maple syrup."
            ),
            nutrition = Nutrition(700.0, 14.0, 124.0, 16.0, 12.0),
            diets = setOf(DietType.VEGAN, DietType.VEGETARIAN),
            tags = setOf("breakfast", "3-ingredient", "kid-friendly")
        )
    )
}
