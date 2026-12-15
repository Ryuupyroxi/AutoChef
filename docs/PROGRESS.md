# Auto Chef — Progress Log

> **Heartbeat source of truth.** Every heartbeat run reads `active_task:auto_chef_app` (memory)
> AND this file, continues the first unfinished step, then updates BOTH with what was done,
> how it was verified, and the single next task. Never re-do a DONE step. Never claim
> completion without verification output.

**Repo:** /root/projects/auto-chef (Kotlin + Jetpack Compose, Android)
**Flagged current project:** 2026-12-15 (Senpai) — heartbeat priority #1
**Memory key:** `active_task:auto_chef_app`

## Senpai directive (2026-12-15) — LOCAL BUILD ONLY
- **GitHub access is DEFERRED** ("I'll worry about github access later"). Do NOT spend heartbeat runs on PAT fixes, pushes, or CI watching until Senpai says otherwise. Local commits in the mirror repo (/root/.local/state/auto-chef) are fine and encouraged.
- **Local build is the priority:** source sanity pass, local compile-check (kotlinc for the pure domain layer if obtainable; Java 17 exists in sandbox), unit-test logic verified locally where possible, fix compile-level issues before any GitHub step.
- **Status-after-start rule (Senpai, explicit):** after anything is started in this project — in chat or on heartbeat — immediately update BOTH this PROGRESS.md (dated line: started/done, verification, blocker, single next task) AND memory key `active_task:auto_chef_app`. No silent slices, no stale status.

## Done & verified (on disk 2026-12-15)
- [x] Domain: Models.kt (DietType, FitnessGoal, UserProfile.showFitnessTab, Nutrition, Recipe, FoodItem), RecipeMatcher.kt (tokens/singularize/synonyms, weighted scoring, filters, 7 sorts), SeedData.kt (12 recipes, starter inventory, pantry staples)
- [x] Data: Room Entities/Daos/AppDatabase, AutoChefRepository (inventory CRUD, shopping lists, profile in SharedPreferences incl. showFitnessTab + dailyProteinTargetG), Vision: IngredientDetector (ML Kit label+OCR), BarcodeScanner stub, demoScan
- [x] UI: Theme, Common components, MainActivity (5 tabs + conditional FITNESS tab via visibleTabs(), bounce-to-Home when hidden), AutoChefViewModel (todayMeals session logging, setShowFitnessTab), screens: AddItem, Recipes (fitness sorts gated), RecipeDetail, Shopping, Profile (Show Fitness switch), Home (fitness stat gated), Inventory, FitnessScreen (today totals, goal picks, hide button)
- [x] Build scaffold: settings/build.gradle.kts, app/build.gradle.kts (Compose BOM 2024.10.01, Room+KSP, CameraX 1.4.1, ML Kit), AndroidManifest (CAMERA perm, ML Kit meta-data), res/values+drawable+mipmap icon, gradle-wrapper.jar (verified zip, GradleWrapperMain present), gradlew stub, .github/workflows/android.yml (JDK17 + SDK35, testDebugUnitTest + assembleDebug + APK artifact)
- [x] Unit tests: RecipeMatcherTest.kt (19 tests: matching, scoring, expiry, filters, sorts, profile→filter, shopping merge)

## Known gaps / next steps (in order)
1. [x] Kotlin compile-check of domain layer — DONE 2026-12-15T11:54Z: kotlinc 2.0.20 (`/root/tools/kotlinc`) compiled Models.kt + RecipeMatcher.kt + SeedData.kt clean (exit 0, 4.7M jar); RecipeMatcherTest ran green locally against /tmp/junit.jar: **OK (19 tests)** in 0.133s. CI still gates the full Android build.
2. [x] Full-source sanity pass (grep-level) — DONE 2026-12-15T11:54Z: RecipeSort entries in UI match Models.kt enum (BEST_MATCH/FEWEST_MISSING/QUICKEST/HIGHEST_PROTEIN/LOWEST_CALORIES/EASIEST/EXPIRING_SOON; fitness sorts gated correctly in RecipesScreen); StatCard(title,value,subtitle,modifier) + MatchBadge(match: RecipeMatch) defined in ui/components/Common.kt and call sites match; formatQty defined in InventoryScreen.kt (same ui.screens package, so RecipeDetail/Shopping call it without import — correct); ShoppingItem domain type in AutoChefRepository.kt distinct from ShoppingItemEntity — imports verified. Full Compose compile still needs Android SDK/CI.
3. [x] README.md with PAT fix runbook — DONE 2026-12-15T12:01Z: 147 lines / 7.7K at repo root (product overview, feature list incl. hideable Fitness tab lock, stack table, architecture diagram, local/CI build + kotlinc domain gate + device test loop, repo layout, full PAT runbook: mint → memory_store github_pat → ~/.git-credentials token-as-username → verify via GET /user login (never ls-remote on public repo) → push → watch CI; no-SSH-keys rule stated). Verified on disk in working tree + mirror.
4. [x] Git cleanliness check + compile-blocker fixes — DONE 2026-12-15T12:27:59Z: working tree had 3 un-synced fixes vs mirror (see log). Fixed AutoChefViewModel combine-ordering bug (transientFlow Triple-collapse kept; moved `_todayMeals` declaration above `state` — was referenced before declaration, would not compile), wrapped AddItemScreen in Box(contentModifier) in MainActivity so scaffold padding applies (screen has no modifier param; removed the broken `.let { contentModifier }` no-op) + Box import, verified FitnessScreen `.recipe.` totals fix matches `todayMeals: List<RecipeMatch>`, removed stray `app/FitnessScreen.kt.bak`. `diff -rq` project vs mirror now clean (exit 0); kotlinc domain re-verify exit 0. Local git in working tree still 0 commits (sandbox blocks object writes there) — mirror /root/.local/state/auto-chef is source of truth; push BLOCKED until fresh GitHub PAT (stored PAT = 401, ~/.git-credentials = 0 bytes — see memory github_pat)
5. [ ] After push: watch GitHub Actions (testDebugUnitTest must pass, APK artifact downloads)
6. [ ] Phase 3: canonical ingredient taxonomy + unit conversion; expiry OCR; portion decrement already in cookRecipe
7. [ ] Phase 4: cook streaks, waste stats, expiry notifications (WorkManager)
8. [ ] Phase 5: remote recipe API behind repository, barcode product lookup, backup/export JSON

## Blockers
- GitHub: DEFERRED by Senpai (2026-12-15). PAT dead (401) but out of scope until Senpai revisits; local mirror commits only.
- No Android SDK in sandbox → APK only via GitHub Actions CI; domain compile via kotlinc if toolchain lands

## Heartbeat log
- 2026-12-15T07:0xZ — PROGRESS.md created; heartbeat tasks registered: cron 66874978 "Auto Chef build loop" (0 */3 * * *) + heartbeat 3e2e7b94 "Auto Chef heartbeat check" (on_heartbeat). NEXT: source sanity pass (step 1-2 above).
- 2026-12-15T07:1xZ — First commit 54e862b (40 files) landed in MIRROR repo /root/.local/state/auto-chef (Android shared-storage perms on /root/projects block git object subdirs there: "unable to write .git/objects/xx/... No such file or directory" despite writable parent — known sandbox quirk). Working tree stays at /root/projects/auto-chef; heartbeat syncs commit mirror after each slice. NEXT: source sanity pass.
- 2026-12-15T07:00Z — Senpai directive applied: LOCAL-ONLY build focus, GitHub deferred, status-after-any-start rule in force. Local check this run: kotlin files + showFitnessTab/FITNESS wiring grepped (see chat report). NEXT: local source sanity pass — kotlinc domain compile-check or manual ref audit of UI screens vs Models.kt.
- 2026-12-15T11:54Z — Heartbeat slice DONE: domain compile-check PASS (kotlinc 2.0.20, exit 0) + RecipeMatcherTest 19/19 OK locally; grep sanity pass over RecipeSort/StatCard/MatchBadge/formatQty/ShoppingItem clean, no fixes needed. NEXT: README.md + PAT runbook (step 3).
- 2026-12-15T12:01Z — Heartbeat slice DONE: README.md created (step 3 ticked above), PAT runbook included verbatim, Fitness-tab lock documented. GitHub still DEFERRED per Senpai — no push attempted, PAT untouched. NEXT: step 4 local git cleanliness check (working tree git init exists but 0 commits; mirror is commit source of truth) → then Phase 3 taxonomy slice.
- 2026-12-15T12:27:59Z — Heartbeat slice DONE (step 4): git cleanliness check found 3 un-synced working-tree fixes; fixed VM combine ordering (`_todayMeals` moved above `state`, transientFlow made private), Box-wrapped AddItemScreen for scaffold padding + Box import, verified FitnessScreen totals, deleted stray .bak. Mirror synced (diff clean), kotlinc domain exit 0. GitHub DEFERRED per Senpai — no push. NEXT: Phase 3 taxonomy slice (canonical ingredient taxonomy + unit conversion).
