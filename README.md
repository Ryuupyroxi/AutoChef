# Auto Chef

**A home-kitchen companion Android app** — Kotlin + Jetpack Compose, offline-first, on-device ML.

Auto Chef answers the three questions every home cook asks daily:

1. **"What do I already have?"** — a running inventory of fridge, freezer, pantry and cabinets.
2. **"What can I cook right now?"** — seeded recipes scored 0–100% against your current stock.
3. **"What should I buy next?"** — a smart shopping list generated from the recipes you want to make.

Secondary mission: **encourage home cooking** — surface expiring food before it wastes, celebrate cooking streaks (Phase 4), and make "cook what's here" easier than takeout.

Full product spec, data model and phase plan: [`docs/BUILD_PLAN.md`](docs/BUILD_PLAN.md). Live progress: [`docs/PROGRESS.md`](docs/PROGRESS.md).

---

## Features

### Inventory ("My Kitchen")
- List/add/edit/delete ingredients: name, emoji, quantity, unit, category, storage zone (Fridge / Freezer / Pantry / Cabinet / Counter), optional expiry date, notes.
- **Photo auto-detect:** snap a fridge/cabinet photo → ML Kit on-device text recognition + image labeling proposes ingredients with confidence scores → **you confirm/edit before anything saves** (human-in-the-loop, never silent-trust). Manual entry is always available.
- **Barcode scan** prefill (product-name lookup lands in Phase 5).
- Items expiring within 3 days flagged "use soon"; quantity steppers; search + filter by zone/category.

### Recipes
- Offline seed library (12 recipes) — ranked by how completely your stock covers them (required ingredients weigh 1.0, optional 0.25).
- Filters: diet (Any / Vegetarian / Vegan / Gluten-Free / Keto / Paleo / High-Protein / Low-Carb / Mediterranean), max cook time, max missing ingredients, min protein / max calories per serving, cuisine, search text, exclude ingredients (incl. allergies from your profile).
- Sorts: Best match, Fewest missing, Quickest, **Highest protein / Lowest calories** (fitness sorts — see below), Easiest, Uses expiring soon.
- Recipe detail: nutrition per serving, have/missing checklist, steps. **"Cook it"** decrements inventory for used ingredients.

### Shopping lists
- Multiple named lists, one-tap "Add missing ingredients" from any recipe, duplicate merging by normalized name+unit, pantry-staples quick-add, check-off, and "move checked to inventory."

### Profile & fitness
- Diet preference, fitness goal (Balanced / Muscle Gain / Fat Loss / Maintenance / Endurance), daily calorie target, allergies/dislikes. Profile biases ranking/filtering (e.g. Muscle Gain → ≥25 g protein/serving default; Fat Loss → ≤600 kcal/serving).
- **Fitness is its own hideable tab** (`UserProfile.showFitnessTab`, default on). Turn it off in Profile (or via the Fitness screen's "🙈 Hide fitness tab") and the FITNESS tab disappears from the bottom nav, the protein/calorie sorts hide, and Home hides its fitness stat. Diet/allergy filters **always** stay — health is not fitness. Hiding while you're on the Fitness screen bounces you back to Home.

### Privacy / offline
- **Offline-first:** all core flows work with no network; Room (SQLite) on device.
- **On-device ML:** photo detection runs locally (ML Kit) — no photo uploads.
- No account required for MVP.

---

## Tech stack

| Layer | Choice |
|---|---|
| Language/UI | Kotlin 2.0.20 + Jetpack Compose (Material 3, BOM 2024.10.01) |
| Local DB | Room 2.6.1 (SQLite) + Flow |
| Camera | CameraX 1.4.1 |
| On-device ML | ML Kit text-recognition + image-labeling + barcode-scanning |
| Architecture | MVVM: single `AndroidViewModel` + unidirectional data flow, `StateFlow` |
| Domain engine | Pure-Kotlin `RecipeMatcher` / shopping engine — unit-testable on the JVM |
| Build/CI | Gradle 8.7 + GitHub Actions → debug APK artifact |

```
ui/screens ──> AutoChefViewModel ──> AutoChefRepository ──> Room DAOs
                    │                      │
                    ├──> RecipeMatcher (pure domain)      └──> SeedData (offline recipes/staples)
                    └──> IngredientDetector (ML Kit) / BarcodeScanner
```

SDK levels: `compileSdk`/`targetSdk` 35, `minSdk` 26 (Android 8+), JDK 17.

---

## Build & test

### With Android SDK (local or CI)
```bash
./gradlew :app:testDebugUnitTest   # JVM unit tests (matcher, filters, sorts, shopping merge)
./gradlew :app:assembleDebug       # debug APK → app/build/outputs/apk/debug/app-debug.apk
```
CI (`.github/workflows/android.yml`, JDK 17 + SDK 35) runs both steps on every push/PR to `main`/`master` and uploads `auto-chef-debug-apk` as an artifact — that's the phone-installable build when you don't have a local SDK.

### Domain layer only (no SDK needed)
The pure-Kotlin domain (`Models.kt`, `RecipeMatcher.kt`, `SeedData.kt`) compiles standalone with `kotlinc` — a fast syntax gate for matcher work:
```bash
kotlinc app/src/main/java/com/autochef/app/domain/*.kt -include-runtime -d /tmp/domain.jar
```

### Manual device test loop
Install the CI APK → scan a fridge → confirm/edit detections → cook a recipe → verify the stock decrement and shopping list. Photo detection quality on real fridges is the thing most worth reporting back.

---

## Repo layout

```
app/src/main/java/com/autochef/app/
├── domain/        Models.kt, RecipeMatcher.kt, SeedData.kt   (pure Kotlin, JVM-tested)
├── data/          Room entities/DAOs/database, AutoChefRepository, SharedPreferences profile
├── vision/        IngredientDetector (ML Kit label+OCR), BarcodeScanner, demoScan fallback
├── ui/
│   ├── screens/   Home, Inventory, AddItem, Recipes, RecipeDetail, Shopping, Profile, Fitness
│   ├── components/Common.kt
│   └── theme/
└── MainActivity.kt  (5 tabs; FITNESS tab conditional on showFitnessTab)
docs/              BUILD_PLAN.md (spec + phases), PROGRESS.md (heartbeat source of truth)
```

---

## GitHub access runbook (PAT fix)

Pushes use **HTTPS with a token-as-username credential** — no SSH keys. If a push fails with `401` / "could not read Username", the stored personal access token is dead. Fix:

**1. Senpai: mint a fresh PAT** (fine-grained or classic, `repo` scope) at
<https://github.com/settings/tokens> → copy it once.

**2. Store it in agent memory:**
```
memory_store(key="github_pat", content="<new token>")
```

**3. Persist it for git:**
```bash
printf 'https://<PAT>:<PAT>@github.com' > /root/.git-credentials
chmod 600 /root/.git-credentials
git config --global credential.helper store
```

**4. Verify the CORRECT way** (a public repo makes `git ls-remote` useless — it succeeds with zero credentials):
```bash
curl -s -H "Authorization: token <PAT>" https://api.github.com/user
```
Must return JSON containing `"login"`. `{"message":"Bad credentials"}` (401) = still dead, stop and re-mint.

**5. Push, then watch CI:**
```bash
git push origin main
```
GitHub Actions must pass `:app:testDebugUnitTest` and upload the `auto-chef-debug-apk` artifact. If CI fails, read the run log via the API, fix, commit, re-push.

> ⚠️ Never use `git ls-remote` on a public repo as an auth check, and never add public SSH keys. Token-as-username HTTPS only.

---

## Project status

- **Phase 0–2 (scaffold): done** — domain engine + 19 unit tests, Room data layer, all screens wired, CameraX + ML Kit vision MVP (label/OCR proposals, confirm-before-save), CI workflow.
- **Phase 3:** canonical ingredient taxonomy + unit conversion (lb↔g, cup↔ml), expiry-date OCR.
- **Phase 4:** cook streaks, waste-saved stats, expiry notifications (WorkManager).
- **Phase 5:** remote recipe API behind the repository seam, barcode product lookup, JSON backup/export.

See [`docs/PROGRESS.md`](docs/PROGRESS.md) for the current slice and blockers.
