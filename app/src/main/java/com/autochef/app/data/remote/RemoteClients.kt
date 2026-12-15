package com.autochef.app.data.remote

import com.autochef.app.domain.Recipe
import com.autochef.app.domain.SeedData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Phase 5 production clients.
 *
 * These are intentionally small and dependency-free: Auto Chef's default
 * recipe runtime remains the offline seed library, and remote endpoints are
 * merge/fallback sources rather than a hard dependency. Every failure returns
 * the offline result — the app must keep working on a plane with no signal.
 */
class OpenFoodFactsProductApi(
    private val baseUrl: String = "https://world.openfoodfacts.org/api/v2/product"
) : ProductApi {

    override suspend fun lookupBarcode(barcode: String): RemoteProduct? {
        val clean = barcode.filter { it.isDigit() }
        if (clean.length < 8) return null
        val json = withContext(Dispatchers.IO) {
            runCatching {
                httpGet("$baseUrl/$clean.json?fields=product_name,product_name_en,generic_name,short_name,brands,categories,categories_tags,quantity")
            }.getOrNull()
        } ?: return null
        return OpenFoodFactsParser.parseProduct(json, clean)
    }

    companion object {
        internal fun httpGet(urlText: String, timeoutMs: Int = 8_000): String {
            val conn = (URL(urlText).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "AutoChef-Android/1.0 (Phase5; offline-first)")
                instanceFollowRedirects = true
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("HTTP $code")
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}

/**
 * Recipe feed client.
 *
 * [endpoint] may be a future Auto Chef recipe service. A blank endpoint means
 * remote recipes are disabled and the existing offline seed library is used.
 * When configured, remote recipes merge ahead of seed recipes by stable id;
 * duplicates keep the remote copy. Network failures never break matching.
 */
class HttpRecipeApi(
    private val endpoint: String = ""
) : RecipeApi {

    override suspend fun fetchRecipes(query: String): List<Recipe> {
        if (endpoint.isBlank()) return SeedData.recipes
        val separator = if (endpoint.contains('?')) "&" else "?"
        val url = if (query.isBlank()) endpoint else endpoint + separator +
            "q=" + URLEncoder.encode(query, "UTF-8")
        val json = withContext(Dispatchers.IO) {
            runCatching { OpenFoodFactsProductApi.httpGet(url) }.getOrNull()
        } ?: return SeedData.recipes
        val remote = RemoteRecipeParser.parseRecipes(json)
        if (remote.isEmpty()) return SeedData.recipes
        val byId = linkedMapOf<String, Recipe>()
        remote.forEach { byId[it.id] = it }
        SeedData.recipes.forEach { byId.putIfAbsent(it.id, it) }
        return byId.values.toList()
    }
}
