# Auto Chef — Comprehensive Build Plan

**Product:** Auto Chef Android app
**Platform:** Android (Kotlin + Jetpack Compose)
**Status:** Phase 0–2 scaffold built (this repo). CI produces the APK.
**Owner:** Senpai (product) · Hana Uzaki (build agent)

---

## 1. Vision

A home-kitchen companion that answers three questions every day:

1. **"What do I already have?"** — a running inventory of fridge, freezer, pantry and cabinets.
2. **"What can I cook right now?"** — recipes ranked by how completely your current stock covers them.
3. **"What should I buy next?"** — a smart shopping list generated from the recipes you want to make.

Secondary mission: **encourage home cooking** — celebrate streaks, surface expiring food before it wastes, and make "cook what's here" easier than takeout.

## 2. Target users

- Busy home cooks who forget what they bought (waste reduction).
- Budget-conscious households (cook what's owned before buying more).
- Fitness/diet-tracked users (high-protein, keto, vegan, low-carb, calorie targets).
- Beginners who need "tell me what to make with this" guidance.

## 3. Feature spec (FR)

### 3.1 Inventory ("My Kitchen")
- FR-1 List/add/edit/delete ingredients: name, emoji, quantity, unit, category, storage zone (Fridge/Freezer/Pantry/Cabinet/Counter), optional expiry date, notes.
- FR-2 **Photo auto-detect:** snap a fridge/cabinet photo → ML Kit on-device text recognition + image labeling proposes ingredients with confidence scores → user confirms/edits before saving (accuracy first, never silent-trust).
- FR-3 **Barcode scan:** scan a product barcode to prefill the item (product-name lookup is Phase 5).
- FR-4 Manual entry always available (baseline accuracy path).
- FR-5 Expiry awareness: items expiring within 3 days flagged "use soon"; expired items flagged for review/disposal.
- FR-6 Quantity steppers (+/−) on the list; cooking a recipe auto-decrements stock.
- FR-7 Search + filter by zone/category; sort by name, expiry, newest.

### 3.2 Recipe discovery
- FR-8 Recipe library (seeded offline MVP; remote API + user recipes later).
- FR-9 **Match engine:** every recipe scored 0–100% against current inventory (required ingredients weigh 1.0, optional 0.25). Shows have-list vs missing-list.
- FR-10 Filters: diet (Any/Vegetarian/Vegan/Gluten-Free/Keto/Paleo/High-Protein/Low-Carb/Mediterranean/Custom), max cook time, max missing ingredients, min protein/serving, max calories/serving, cuisine, search text, exclude ingredients (incl. allergies from profile).
- FR-11 Sorts: Best match, Fewest missing, Quickest, Highest protein, Lowest calories, Easiest, Uses expiring soon.
- FR-12 Recipe detail: nutrition per serving, ingredient checklist (have/missing), step-by-step instructions, servings, difficulty, tags.
- FR-13 "Cook it" action: decrements inventory for used ingredients, records a cook event (streak/encouragement).

### 3.3 Shopping lists
- FR-14 Multiple named lists (e.g. "Weekly Groceries").
- FR-15 One-tap "Add missing ingredients" from any recipe; merges duplicates by normalized name+unit.
- FR-16 Pantry-staples quick-add (salt, oil, eggs, milk…).
- FR-17 Check off items; "Move checked to inventory" converts purchases into stock (choose zone).

### 3.4 Profile & fitness
- FR-18 Diet preference, fitness goal (Balanced / Muscle Gain / Fat Loss / Maintenance / Endurance), daily calorie target, allergies, dislikes.
- FR-19 Profile biases recipe ranking/filtering (e.g. Muscle Gain → ≥25g protein/serving default; Fat Loss → ≤600 kcal/serving).
- FR-20 Encouragement: home-screen stats (items in stock, expiring soon, recipes ready ≥90%), cook streak counter (Phase 4).

### 3.5 Non-functional
- NFR-1 **Offline-first:** all core flows work with no network; Room DB on device.
- NFR-2 **On-device ML:** photo detection runs locally (ML Kit) — no photo uploads, privacy-safe.
- NFR-3 Fast cold start; list screens virtualized (LazyColumn).
- NFR-4 Accessible labels on interactive controls; minSdk 26 (Android 8+) covers ~95% devices.
- NFR-5 No account required for MVP.

## 4. Tech stack (decided)

| Layer | Choice | Why |
|---|---|---|
| Language/UI | Kotlin 2.0.20 + Jetpack Compose (Material 3, BOM 2024.10.01) | Modern standard, less boilerplate |
| Local DB | Room 2.6.1 (SQLite) + Flow | Offline-first, reactive UI |
| Camera | CameraX 1.3.4 | Lifecycle-aware capture, simple API |
| On-device ML | ML Kit text-recognition + image-labeling + barcode-scanning | Free, on-device, no server cost |
| Architecture | MVVM: single `AndroidViewModel` + unidirectional data flow, `StateFlow` | Simple, testable; no DI framework needed at MVP |
| Domain engine | Pure-Kotlin `RecipeMatcher` / `ShoppingListEngine` | Unit-testable on JVM without Android — verified in CI |
| Build/CI | Gradle 8.7 + GitHub Actions (`android.yml`) → debug APK artifact | Sandbox has no Android SDK; CI is the phone-installable build path |
| Future backend | Recipe API (e.g. Spoonacular/Edamam) behind repository interface | swappable, keeps offline seed as fallback |

Architecture:

```
ui/screens ──> AutoChefViewModel ──> AutoChefRepository ──> Room DAOs
                    │                      │
                    ├──> RecipeMatcher (pure domain)      └──> SeedData (offline recipes/staples)
                    └──> IngredientDetector (ML Kit) / BarcodeScanner
```

## 5. Data model

- `FoodItem` — inventory entry (name, emoji, qty, unit, category, zone, expiry, source: Manual/Photo/Barcode/Import, confidence).
- `Recipe` — title, emoji, minutes, servings, `RecipeIngredient[]`, steps, diets, tags, `Nutrition` (kcal/protein/carbs/fat/fiber per whole recipe), difficulty, cuisine.
- `RecipeMatch` — recipe + have[] + missing[] + score 0..1 + usesExpiringSoon.
- `ShoppingList` / `ShoppingItem` — named lists; items link back to source recipe.
- `UserProfile` — diet, goal, calorie target, allergies, dislikes.

Name matching is heuristic MVP: tokenize, lowercase, singularize ("tomatoes"→"tomato", "berries"→"berry"), synonym-expand (cream→heavy cream, scallion→green onion…), intersect token sets. Documented limitation: "bell pepper" can match stored "pepper". Phase 3 replaces this with a canonical ingredient taxonomy.

## 6. Screen map

1. **Home** — greeting, stat cards (in stock / expiring soon / ready-to-cook count), "Cook tonight" top match, expiring-soon list, quick actions.
2. **My Kitchen (Inventory)** — search, zone chips, grouped list with steppers, FAB add.
3. **Add/Edit Item** — full form + 📷 Photo scan / Demo scan / barcode buttons; detector proposals appear as tappable chips to confirm.
4. **Recipes** — search, diet chips, sort menu, ready-to-cook toggle; cards show match %, missing count, time, protein/kcal.
5. **Recipe Detail** — nutrition, have/missing checklist, steps; actions: Add missing to list, Cook it.
6. **Shopping** — list switcher, checkboxes, add item, staples quick-add, move-checked-to-inventory.
7. **Profile** — diet, goal, calorie target, allergies/dislikes; drives filters.

## 7. Build phases

- **Phase 0 — Scaffold (DONE):** project layout, Gradle config, CI workflow (APK artifact), pure-Kotlin domain engine + unit tests.
- **Phase 1 — Core app (DONE in scaffold):** Room schema/DAOs/repository, seed recipes+inventory, all 7 screens wired to ViewModel, shopping-list engine, profile-driven filtering.
- **Phase 2 — Vision MVP (DONE in scaffold):** CameraX capture + ML Kit text/label detection + barcode scan + gallery import + demo-scan fallback for emulator/no-camera testing. Needs on-device validation by Senpai/Xander.
- **Phase 3 — Ingredient intelligence:** canonical ingredient taxonomy w/ synonyms & units conversion (lb↔g, cup↔ml), expiry-date OCR (read "use by" labels), smarter portion decrementing.
- **Phase 4 — Engagement:** cook streaks, weekly "use it up" challenge, waste saved stats, notifications for expiring items.
- **Phase 5 — Scale-out:** remote recipe API with offline cache, product barcode→name lookup, per-store aisle sorting, list sharing, backup/export (JSON), dark mode, localization.
- **Phase 6 — Play Store:** release signing, privacy policy (no data leaves device → simple), store listing, closed-track rollout.

## 8. Testing strategy

- JVM unit tests for matcher/shopping engine (CI: `testDebugUnitTest`) — score math, filters, sorts, merge logic.
- Manual device test loop (Xander): install CI APK → scan fridge → confirm detections → cook a recipe → verify decrement + shopping list.
- `bash -n`-equivalent gates: Kotlin compile in CI is the gate; no emulator in CI for MVP.

## 9. Risks & mitigations

| Risk | Mitigation |
|---|---|
| Photo detection inaccurate on real fridges | Human-in-the-loop confirm UI; manual entry primary; demo scan for flow testing |
| Name-matching false positives | Synonym/token rules documented; taxonomy in Phase 3 |
| No Android SDK in build sandbox | All code written here; GitHub Actions builds APK; domain engine compile-tested locally with kotlinc |
| GitHub PAT dead (401) → cannot push | Senpai issues fresh PAT → store in memory + `~/.git-credentials` (see runbook in README) |

## 10. Immediate next steps

1. Senpai: fresh GitHub PAT → Hana pushes repo → CI builds `app-debug.apk`.
2. Install APK on phone/emulator; run the Phase-2 device test loop; report detection quality.
3. Iterate matching/detection from real fridge photos.
