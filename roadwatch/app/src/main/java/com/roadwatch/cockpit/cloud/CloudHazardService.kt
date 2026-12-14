package com.roadwatch.cockpit.cloud

import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.RoadHazard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class CloudHazardFetchResult(
    val hazards: List<RoadHazard>,
    val rawJson: String,
    val updatedAtMillis: Long,
)

class CloudHazardException(message: String) : Exception(message)

/**
 * Lightweight HTTPS client for reading pothole datasets from AWS S3 (`hazard.json` / `hazards.json`)
 * and optionally posting newly detected sensor potholes to an AWS Lambda Function URL.
 */
class CloudHazardService {

    suspend fun fetchHazardsFromS3(s3JsonUrl: String): CloudHazardFetchResult =
        withContext(Dispatchers.IO) {
            val trimmed = s3JsonUrl.trim()
            if (trimmed.isEmpty() || (!trimmed.startsWith("https://") && !trimmed.startsWith("http://"))) {
                throw CloudHazardException("Enter a valid AWS S3 HTTPS URL (e.g. .../hazard.json)")
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }

                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                if (code == 403) {
                    throw CloudHazardException(
                        "AWS S3 returned HTTP 403 (Access Denied). Check Bucket Policy resource ARN matches your file name.",
                    )
                }
                if (code !in 200..299) {
                    throw CloudHazardException("AWS S3 returned HTTP $code. Verify Object URL and bucket policy.")
                }
                if (body.isBlank()) {
                    throw CloudHazardException("AWS S3 returned an empty hazards file.")
                }

                parseHazardsJson(body)
            } catch (e: CloudHazardException) {
                throw e
            } catch (e: IOException) {
                throw CloudHazardException(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Network error while syncing potholes from AWS S3.",
                )
            } finally {
                connection?.disconnect()
            }
        }

    suspend fun uploadHazardToLambda(
        lambdaUrl: String,
        hazard: RoadHazard,
        sensorId: String = "android-roadwatch-demo",
    ): Boolean = withContext(Dispatchers.IO) {
        val trimmed = lambdaUrl.trim()
        if (trimmed.isEmpty() || (!trimmed.startsWith("https://") && !trimmed.startsWith("http://"))) {
            return@withContext false
        }

        val payload = JSONObject().apply {
            put("id", hazard.id)
            put("latitude", hazard.latitude)
            put("longitude", hazard.longitude)
            put("type", hazard.type.name)
            put("severity", hazard.severity.name)
            put("status", hazard.status.name)
            put("source", hazard.source.name)
            put("sensorId", sensorId)
            put("detectedAtMillis", hazard.detectedAtMillis)
            put("reportCount", hazard.reportCount)
        }.toString()

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseHazardsJson(jsonText: String): CloudHazardFetchResult {
        val trimmed = jsonText.trim()
        var updatedAtMillis = System.currentTimeMillis()
        val array: JSONArray = try {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                if (root.has("updatedAtMillis")) {
                    updatedAtMillis = root.optLong("updatedAtMillis", updatedAtMillis)
                }
                root.optJSONArray("hazards")
                    ?: root.optJSONArray("potholes")
                    ?: root.optJSONArray("items")
                    ?: throw CloudHazardException("JSON must contain a 'hazards' array.")
            }
        } catch (e: CloudHazardException) {
            throw e
        } catch (_: Exception) {
            throw CloudHazardException("Invalid AWS S3 JSON format.")
        }

        val parsed = ArrayList<RoadHazard>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val lat = obj.optDouble("latitude", obj.optDouble("lat", Double.NaN))
            val lon = obj.optDouble("longitude", obj.optDouble("lon", obj.optDouble("lng", Double.NaN)))
            if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                continue
            }

            val id = obj.optString("id").trim().ifBlank {
                String.format(Locale.US, "aws_pothole_%.5f_%.5f_%d", lat, lon, i)
            }
            val type = parseHazardType(obj.optString("type"))
            val severity = parseSeverity(obj.optString("severity"))
            val status = parseStatus(obj.optString("status"))
            val source = parseSource(obj.optString("source"))
            val detectedAt = obj.optLong("detectedAtMillis", updatedAtMillis)
            val reportCount = obj.optInt("reportCount", 1).coerceAtLeast(1)

            parsed.add(
                RoadHazard(
                    id = id,
                    latitude = lat,
                    longitude = lon,
                    type = type,
                    severity = severity,
                    status = status,
                    detectedAtMillis = detectedAt,
                    source = source,
                    reportCount = reportCount,
                ),
            )
        }

        return CloudHazardFetchResult(
            hazards = parsed.distinctBy { it.id },
            rawJson = trimmed,
            updatedAtMillis = updatedAtMillis,
        )
    }

    private fun parseHazardType(raw: String): HazardType =
        when (raw.trim().uppercase(Locale.US)) {
            "ROAD_DEPRESSION", "DEPRESSION" -> HazardType.ROAD_DEPRESSION
            "UNEVEN_SURFACE", "UNEVEN" -> HazardType.UNEVEN_SURFACE
            "OTHER" -> HazardType.OTHER
            else -> HazardType.POTHOLE
        }

    private fun parseSeverity(raw: String): HazardSeverity =
        when (raw.trim().uppercase(Locale.US)) {
            "MINOR", "LOW" -> HazardSeverity.MINOR
            "MODERATE", "MEDIUM" -> HazardSeverity.MODERATE
            "SEVERE", "HIGH", "CRITICAL" -> HazardSeverity.SEVERE
            else -> HazardSeverity.UNKNOWN
        }

    private fun parseStatus(raw: String): HazardStatus =
        when (raw.trim().uppercase(Locale.US)) {
            "SUSPECTED" -> HazardStatus.SUSPECTED
            "REPAIRED", "FIXED" -> HazardStatus.REPAIRED
            else -> HazardStatus.CONFIRMED
        }

    private fun parseSource(raw: String): HazardSource =
        when (raw.trim().uppercase(Locale.US)) {
            "MANUAL" -> HazardSource.MANUAL
            else -> HazardSource.SENSOR
        }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 12_000
    }
}
