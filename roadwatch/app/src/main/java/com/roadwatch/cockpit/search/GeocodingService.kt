package com.roadwatch.cockpit.search

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Central configuration for the free OpenStreetMap Nominatim geocoding provider.
 * Can be updated here to point to a self-hosted or alternate Nominatim instance.
 */
object GeocodingConfig {
    const val BASE_SEARCH_URL = "https://nominatim.openstreetmap.org/search"
    const val PROVIDER_NAME = "OpenStreetMap Nominatim"
    const val ATTRIBUTION_TEXT = "Search data © OpenStreetMap contributors (Nominatim)"
    const val USER_AGENT =
        "ROADWATCH-2.0-Android/1.0 (Visteon Scholar Student Project; com.roadwatch.cockpit)"
    const val MIN_REQUEST_INTERVAL_MS = 1_100L
    const val CONNECT_TIMEOUT_MS = 10_000
    const val READ_TIMEOUT_MS = 10_000
    const val MAX_RESULTS = 10
}

class GeocodingException(message: String) : Exception(message)

/**
 * Performs asynchronous HTTP geocoding requests against Nominatim while strictly enforcing
 * the <= 1 request/second rate limit and identifying User-Agent policy.
 */
class GeocodingService(
    private val baseUrl: String = GeocodingConfig.BASE_SEARCH_URL,
) {
    private val rateLimitMutex = Mutex()
    private var lastRequestElapsedMs: Long = 0L

    suspend fun search(query: String): List<Destination> {
        // Enforce public Nominatim policy: maximum 1 request per second across sequential calls
        rateLimitMutex.withLock {
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - lastRequestElapsedMs
            if (lastRequestElapsedMs > 0L && elapsed < GeocodingConfig.MIN_REQUEST_INTERVAL_MS) {
                delay((GeocodingConfig.MIN_REQUEST_INTERVAL_MS - elapsed).milliseconds)
            }
            lastRequestElapsedMs = SystemClock.elapsedRealtime()

            return withContext(Dispatchers.IO) {
                executeSearchRequest(query)
            }
        }
    }

    private fun executeSearchRequest(query: String): List<Destination> {
        val encodedQuery = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
        val requestUrl = buildString {
            append(baseUrl)
            append("?q=").append(encodedQuery)
            append("&format=jsonv2")
            append("&addressdetails=1")
            append("&limit=").append(GeocodingConfig.MAX_RESULTS)
            append("&accept-language=en")
        }

        val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = GeocodingConfig.CONNECT_TIMEOUT_MS
            readTimeout = GeocodingConfig.READ_TIMEOUT_MS
            setRequestProperty("User-Agent", GeocodingConfig.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }

        try {
            val responseCode = connection.responseCode
            if (responseCode == 429) {
                throw GeocodingException(
                    "Search rate limit reached. Please wait a moment and try again.",
                )
            }
            if (responseCode !in 200..299) {
                throw GeocodingException(
                    "Geocoding service returned HTTP $responseCode. Please try again shortly.",
                )
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseNominatimJson(body)
        } catch (_: SocketTimeoutException) {
            throw GeocodingException(
                "Search request timed out. Check your internet connection and try again.",
            )
        } catch (_: IOException) {
            throw GeocodingException(
                "Network error while searching. Please verify your internet connection.",
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun parseNominatimJson(jsonText: String): List<Destination> {
        val jsonArray = JSONArray(jsonText)
        val destinations = ArrayList<Destination>(jsonArray.length())

        for (index in 0 until jsonArray.length()) {
            val item = jsonArray.optJSONObject(index) ?: continue
            val lat = item.optString("lat").toDoubleOrNull() ?: continue
            val lon = item.optString("lon").toDoubleOrNull() ?: continue
            val displayName = item.optString("display_name").trim()
            if (displayName.isEmpty()) continue

            val rawName = item.optString("name").trim()
            val title = rawName.ifEmpty {
                displayName.substringBefore(',').trim().ifEmpty { displayName }
            }

            val rawType = item.optString("type").trim()
            val rawCategory = item.optString("category").trim()
            val categoryLabel = formatCategoryLabel(rawType, rawCategory)

            val placeId = item.optLong("place_id", index.toLong()).toString()
            destinations.add(
                Destination(
                    id = "${placeId}_$index",
                    title = title,
                    fullAddress = displayName,
                    latitude = lat,
                    longitude = lon,
                    categoryLabel = categoryLabel,
                ),
            )
        }

        return destinations
    }

    private fun formatCategoryLabel(type: String, category: String): String? {
        val candidate = when {
            type.isNotEmpty() && !type.equals("yes", ignoreCase = true) -> type
            category.isNotEmpty() -> category
            else -> return null
        }
        return candidate
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                }
            }
            .takeIf { it.isNotBlank() }
    }
}
