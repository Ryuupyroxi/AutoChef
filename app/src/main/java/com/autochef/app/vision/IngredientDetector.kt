package com.autochef.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.autochef.app.domain.DetectedIngredient
import com.autochef.app.domain.ExpiryOcr
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.ItemSource
import com.autochef.app.domain.SeedData
import com.autochef.app.domain.StorageZone
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device photo → ingredient proposals.
 *
 * Strategy (MVP, human-in-the-loop by design):
 *  1. ML Kit image labeling proposes visible foods with confidences.
 *  2. ML Kit text recognition reads packaging/labels; known food words and
 *     capitalized phrases become proposals too.
 *  3. Everything is returned as *proposals* — the UI lets Senpai confirm,
 *     rename or discard before anything touches inventory. Manual entry
 *     remains the always-available baseline.
 *
 * A [demoScan] fallback simulates a successful fridge scan so the whole
 * flow can be tested on emulators / camera-less devices.
 */
object IngredientDetector {

    private val KNOWN_FOODS: Map<String, Pair<String, ItemCategory>> = mapOf(
        "milk" to ("🥛" to ItemCategory.DAIRY),
        "cheese" to ("🧀" to ItemCategory.DAIRY),
        "butter" to ("🧈" to ItemCategory.DAIRY),
        "yogurt" to ("🍦" to ItemCategory.DAIRY),
        "yoghurt" to ("🍦" to ItemCategory.DAIRY),
        "egg" to ("🥚" to ItemCategory.DAIRY),
        "chicken" to ("🍗" to ItemCategory.PROTEIN),
        "beef" to ("🥩" to ItemCategory.PROTEIN),
        "pork" to ("🥩" to ItemCategory.PROTEIN),
        "fish" to ("🐟" to ItemCategory.PROTEIN),
        "salmon" to ("🐟" to ItemCategory.PROTEIN),
        "shrimp" to ("🦐" to ItemCategory.PROTEIN),
        "tofu" to ("🍢" to ItemCategory.PROTEIN),
        "apple" to ("🍎" to ItemCategory.PRODUCE),
        "banana" to ("🍌" to ItemCategory.PRODUCE),
        "tomato" to ("🍅" to ItemCategory.PRODUCE),
        "potato" to ("🥔" to ItemCategory.PRODUCE),
        "carrot" to ("🥕" to ItemCategory.PRODUCE),
        "onion" to ("🧅" to ItemCategory.PRODUCE),
        "garlic" to ("🧄" to ItemCategory.PRODUCE),
        "spinach" to ("🥬" to ItemCategory.PRODUCE),
        "lettuce" to ("🥬" to ItemCategory.PRODUCE),
        "broccoli" to ("🥦" to ItemCategory.PRODUCE),
        "mushroom" to ("🍄" to ItemCategory.PRODUCE),
        "avocado" to ("🥑" to ItemCategory.PRODUCE),
        "lemon" to ("🍋" to ItemCategory.PRODUCE),
        "orange" to ("🍊" to ItemCategory.PRODUCE),
        "bread" to ("🍞" to ItemCategory.GRAINS),
        "rice" to ("🍚" to ItemCategory.GRAINS),
        "pasta" to ("🍝" to ItemCategory.GRAINS),
        "cereal" to ("🥣" to ItemCategory.GRAINS),
        "coffee" to ("☕" to ItemCategory.BEVERAGES),
        "honey" to ("🍯" to ItemCategory.PANTRY),
        "jam" to ("🍓" to ItemCategory.PANTRY)
    )

    suspend fun detectFromUri(context: Context, uri: Uri): List<DetectedIngredient> {
        val image = InputImage.fromFilePath(context, uri)
        return detectFromImage(image)
    }

    suspend fun detectFromBitmap(bitmap: Bitmap): List<DetectedIngredient> =
        detectFromImage(InputImage.fromBitmap(bitmap, 0))

    private suspend fun detectFromImage(image: InputImage): List<DetectedIngredient> {
        val proposals = linkedMapOf<String, DetectedIngredient>()

        // 1) Image labels
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        try {
            val labels = labeler.process(image).await()
            labels.filter { it.confidence >= 0.35 }.forEach { label ->
                val text = label.text.lowercase()
                val known = KNOWN_FOODS.entries.firstOrNull { (k, _) -> text.contains(k) }
                val name = known?.key ?: text.replaceFirstChar { it.titlecase() }
                val emoji = known?.value?.first ?: SeedData.emojiFor(name)
                val category = known?.value?.second ?: ItemCategory.OTHER
                proposals[name.lowercase()] = DetectedIngredient(
                    name = name.titlecaseWords(), emoji = emoji, confidence = label.confidence.toDouble(),
                    category = category, zone = zoneFor(category), source = ItemSource.PHOTO, rawLabel = label.text
                )
            }
        } catch (e: Exception) {
            // Labeling unavailable (e.g. model not downloaded) — text path below still runs.
        } finally {
            labeler.close()
        }

        // 2) OCR text on packaging + expiry date proposal.
        // RAW text is parsed FIRST (the food-word pass below strips digits,
        // which would destroy dates). The expiry attaches to the proposal
        // whose name is mentioned nearest the date in the OCR text; if only
        // one proposal exists it gets it. Single proposal total -> attach
        // regardless. Expiry is a *proposal*: confirm UI shows it editable.
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val visionText = recognizer.process(image).await()
            val rawText = visionText.text
            val lowerRaw = rawText.lowercase()
            val words = lowerRaw
                .replace(Regex("[^a-z ]"), " ").split(Regex("\\s+")).filter { it.length >= 3 }
            words.forEach { word ->
                val known = KNOWN_FOODS[word]
                if (known != null && word !in proposals) {
                    proposals[word] = DetectedIngredient(
                        name = word.titlecaseWords(), emoji = known.first, confidence = 0.55,
                        category = known.second, zone = zoneFor(known.second),
                        source = ItemSource.PHOTO, rawLabel = "OCR: $word"
                    )
                }
            }
            val hit = ExpiryOcr.findExpiry(rawText)
            if (hit != null && proposals.isNotEmpty()) {
                val targetKey = proposals.keys.minByOrNull { key ->
                    val idx = lowerRaw.indexOf(key)
                    if (idx < 0) Int.MAX_VALUE else kotlin.math.abs(idx - rawText.indexOf(hit.raw, ignoreCase = true).coerceAtLeast(0))
                } ?: proposals.keys.first()
                proposals[targetKey] = proposals.getValue(targetKey).copy(
                    expiryEpochDay = hit.epochDay,
                    expiryRaw = hit.raw
                )
            }
        } catch (e: Exception) {
            // OCR unavailable — label proposals (if any) still returned.
        } finally {
            recognizer.close()
        }

        return proposals.values.sortedByDescending { it.confidence }
    }

    private fun zoneFor(category: ItemCategory): StorageZone = when (category) {
        ItemCategory.DAIRY, ItemCategory.PROTEIN, ItemCategory.PRODUCE -> StorageZone.FRIDGE
        ItemCategory.FROZEN -> StorageZone.FREEZER
        ItemCategory.GRAINS -> ItemCategory.GRAINS.let { StorageZone.PANTRY }
        else -> StorageZone.PANTRY
    }

    private fun String.titlecaseWords(): String =
        split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } }

    /** Simulated fridge scan for emulator / no-camera testing of the confirm flow. */
    fun demoScan(): List<DetectedIngredient> = listOf(
        DetectedIngredient("Eggs", "🥚", 0.94, ItemCategory.DAIRY, StorageZone.FRIDGE, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Milk", "🥛", 0.91, ItemCategory.DAIRY, StorageZone.FRIDGE, ItemSource.PHOTO, "demo", expiryEpochDay = 20807L, expiryRaw = "12/20/2026"),
        DetectedIngredient("Cheddar cheese", "🧀", 0.88, ItemCategory.DAIRY, StorageZone.FRIDGE, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Tomatoes", "🍅", 0.82, ItemCategory.PRODUCE, StorageZone.FRIDGE, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Spinach", "🥬", 0.79, ItemCategory.PRODUCE, StorageZone.FRIDGE, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Chicken breast", "🍗", 0.74, ItemCategory.PROTEIN, StorageZone.FRIDGE, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Olive oil", "🫒", 0.69, ItemCategory.PANTRY, StorageZone.PANTRY, ItemSource.PHOTO, "demo"),
        DetectedIngredient("Pasta", "🍝", 0.66, ItemCategory.GRAINS, StorageZone.PANTRY, ItemSource.PHOTO, "demo")
    )
}

/** Barcode → product name stub (Phase 5 wires a product database lookup). */
object BarcodeScanner {
    /** Human-friendly placeholder name derived from the code until a lookup exists. */
    fun placeholderName(code: String): String = "Product ${code.takeLast(6)}"

    fun emojiFor(code: String): String = "🔢"
}

/** Small await helper for ML Kit Tasks (avoids a Play-services coroutines dep). */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T =
    suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
