package com.roadwatch.cockpit.routing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

/**
 * Central configuration for the OSRM (Open Source Routing Machine) HTTP client.
 * Update [BASE_DRIVING_URL] here to point to a self-hosted or commercial OSRM backend in production.
 */
object RoutingConfig {
    const val PROVIDER_NAME = "OSRM (project-osrm.org)"
    const val ATTRIBUTION_TEXT = "Routing © OSRM (project-osrm.org) • Map data © OpenStreetMap"
    const val BASE_DRIVING_URL = "https://router.project-osrm.org/route/v1/driving/"
    const val USER_AGENT = "ROADWATCH-2.0-Android/1.0 (Visteon-Scholar-Student-Project)"

    // OSRM demo server usage policy: at most 1 request per second
    const val MIN_REQUEST_INTERVAL_MS = 1_100L
    const val CONNECT_TIMEOUT_MS = 12_000
    const val READ_TIMEOUT_MS = 18_000
}

interface DirectionsProvider {
    suspend fun calculateDrivingRoutes(
        origin: RoutePoint,
        destination: RoutePoint,
    ): RouteCalculationResult
}

sealed class RoutingException(message: String) : Exception(message) {
    class NoRouteFound(message: String) : RoutingException(message)
    class ApiError(
        val httpCode: Int,
        val osrmCode: String?,
        message: String,
    ) : RoutingException(message)
    class NetworkError(message: String) : RoutingException(message)
    class ParseError(message: String) : RoutingException(message)
}

class RoutingService(
    private val baseDrivingUrl: String = RoutingConfig.BASE_DRIVING_URL,
) : DirectionsProvider {

    private val rateLimitMutex = Mutex()
    private var lastRequestNanoTime: Long = 0L

    override suspend fun calculateDrivingRoutes(
        origin: RoutePoint,
        destination: RoutePoint,
    ): RouteCalculationResult = withContext(Dispatchers.IO) {
        enforceRateLimit()
        val requestUrl = buildRouteRequestUrl(origin, destination)
        val responseJson = executeGetRequest(requestUrl)
        val primaryResult = parseOsrmResponse(responseJson, System.currentTimeMillis())

        val candidates = primaryResult.routes.toMutableList()
        if (candidates.size < TARGET_ROUTE_POSSIBILITIES) {
            val waypoints = buildPerpendicularViaWaypoints(origin, destination)
            for (via in waypoints) {
                if (candidates.size >= TARGET_ROUTE_POSSIBILITIES) break
                try {
                    enforceRateLimit()
                    val viaUrl = buildViaRouteRequestUrl(origin, via, destination)
                    val viaJson = executeGetRequest(viaUrl)
                    val viaParsed = parseOsrmResponse(viaJson, System.currentTimeMillis())
                    for (alt in viaParsed.routes) {
                        if (candidates.none { isNearDuplicateRoute(it, alt) }) {
                            candidates.add(alt)
                            if (candidates.size >= TARGET_ROUTE_POSSIBILITIES) break
                        }
                    }
                } catch (_: Exception) {
                    // Best-effort secondary corridor query; never fail primary route if detour query fails
                }
            }
        }

        val normalized = candidates
            .sortedBy { it.distanceMeters }
            .take(TARGET_ROUTE_POSSIBILITIES)
            .mapIndexed { idx, route ->
                route.copy(
                    id = "osrm_route_$idx",
                    index = idx,
                    label = "Route ${idx + 1}",
                    summaryTag = if (idx == 0) "Shortest" else "Alternative",
                )
            }

        primaryResult.copy(routes = normalized)
    }

    private suspend fun enforceRateLimit() {
        rateLimitMutex.withLock {
            val nowNs = System.nanoTime()
            if (lastRequestNanoTime > 0L) {
                val elapsedMs = (nowNs - lastRequestNanoTime) / 1_000_000L
                if (elapsedMs in 0 until RoutingConfig.MIN_REQUEST_INTERVAL_MS) {
                    delay(RoutingConfig.MIN_REQUEST_INTERVAL_MS - elapsedMs)
                }
            }
            lastRequestNanoTime = System.nanoTime()
        }
    }

    internal fun buildRouteRequestUrl(
        origin: RoutePoint,
        destination: RoutePoint,
    ): String {
        val normalizedBase = if (baseDrivingUrl.endsWith("/")) {
            baseDrivingUrl
        } else {
            "$baseDrivingUrl/"
        }
        val coordinatesPath = String.format(
            Locale.US,
            "%.6f,%.6f;%.6f,%.6f",
            origin.longitude,
            origin.latitude,
            destination.longitude,
            destination.latitude,
        )
        return "$normalizedBase$coordinatesPath" +
            "?alternatives=3" +
            "&steps=true" +
            "&geometries=geojson" +
            "&overview=full" +
            "&generate_hints=false"
    }

    internal fun buildViaRouteRequestUrl(
        origin: RoutePoint,
        via: RoutePoint,
        destination: RoutePoint,
    ): String {
        val normalizedBase = if (baseDrivingUrl.endsWith("/")) {
            baseDrivingUrl
        } else {
            "$baseDrivingUrl/"
        }
        val coordinatesPath = String.format(
            Locale.US,
            "%.6f,%.6f;%.6f,%.6f;%.6f,%.6f",
            origin.longitude,
            origin.latitude,
            via.longitude,
            via.latitude,
            destination.longitude,
            destination.latitude,
        )
        return "$normalizedBase$coordinatesPath" +
            "?steps=true" +
            "&geometries=geojson" +
            "&overview=full" +
            "&generate_hints=false"
    }

    internal fun buildPerpendicularViaWaypoints(
        origin: RoutePoint,
        destination: RoutePoint,
    ): List<RoutePoint> {
        val dLat = destination.latitude - origin.latitude
        val dLon = destination.longitude - origin.longitude
        val chord = kotlin.math.hypot(dLat, dLon)
        if (chord < 0.004) return emptyList() // Very short routes (<~450m) don't need detours

        val midLat = (origin.latitude + destination.latitude) * 0.5
        val midLon = (origin.longitude + destination.longitude) * 0.5
        val offsetMag = (chord * 0.24).coerceIn(0.008, 0.032)
        val px = (-dLon / chord) * offsetMag
        val py = (dLat / chord) * offsetMag

        return listOf(
            RoutePoint(latitude = midLat + px, longitude = midLon + py),
            RoutePoint(latitude = midLat - px, longitude = midLon - py),
        )
    }

    private fun isNearDuplicateRoute(a: DrivingRoute, b: DrivingRoute): Boolean {
        val distDiffRatio = kotlin.math.abs(a.distanceMeters - b.distanceMeters) /
            kotlin.math.max(1.0, kotlin.math.min(a.distanceMeters, b.distanceMeters))
        if (distDiffRatio > 0.04) return false
        val aMid = a.geometry.getOrNull(a.geometry.size / 2) ?: return true
        val bMid = b.geometry.getOrNull(b.geometry.size / 2) ?: return true
        val midDelta = kotlin.math.hypot(aMid.latitude - bMid.latitude, aMid.longitude - bMid.longitude)
        return midDelta < 0.0015 // ~165m midpoint separation
    }

    companion object {
        const val TARGET_ROUTE_POSSIBILITIES = 3
    }

    private fun executeGetRequest(requestUrl: String): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = RoutingConfig.CONNECT_TIMEOUT_MS
                readTimeout = RoutingConfig.READ_TIMEOUT_MS
                setRequestProperty("User-Agent", RoutingConfig.USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val bodyText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                throw parseHttpError(code, bodyText)
            }
            if (bodyText.isBlank()) {
                throw RoutingException.ParseError("OSRM routing server returned an empty response.")
            }
            return bodyText
        } catch (e: RoutingException) {
            throw e
        } catch (_: SocketTimeoutException) {
            throw RoutingException.NetworkError(
                "Route request timed out. The public OSRM server or network may be slow—please try again.",
            )
        } catch (_: UnknownHostException) {
            throw RoutingException.NetworkError(
                "Unable to reach OSRM routing server. Check your internet connection.",
            )
        } catch (e: IOException) {
            throw RoutingException.NetworkError(
                e.message?.takeIf { it.isNotBlank() }
                    ?: "Network error while contacting OSRM.",
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseHttpError(httpCode: Int, errorBody: String): RoutingException {
        var osrmCode: String? = null
        var osrmMessage: String? = null

        if (errorBody.isNotBlank()) {
            try {
                val json = JSONObject(errorBody)
                osrmCode = json.optString("code").takeIf { it.isNotBlank() }
                osrmMessage = json.optString("message").takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                // Ignore non-JSON error body
            }
        }

        if (osrmCode == "NoRoute" || osrmCode == "NoSegment") {
            return RoutingException.NoRouteFound(
                "No driving route could be found between your location and this destination.",
            )
        }

        return when (httpCode) {
            429 -> RoutingException.ApiError(
                httpCode = httpCode,
                osrmCode = osrmCode,
                message = "Public OSRM demo server rate limit reached. Please wait a few seconds and retry.",
            )
            502, 503, 504 -> RoutingException.ApiError(
                httpCode = httpCode,
                osrmCode = osrmCode,
                message = "Public OSRM demo server is temporarily busy (HTTP $httpCode). Please try again shortly.",
            )
            400 -> RoutingException.ApiError(
                httpCode = httpCode,
                osrmCode = osrmCode,
                message = osrmMessage
                    ?: "Route request could not be completed (HTTP 400). Try another nearby destination.",
            )
            else -> RoutingException.ApiError(
                httpCode = httpCode,
                osrmCode = osrmCode,
                message = osrmMessage ?: "OSRM server returned HTTP $httpCode. Please try again.",
            )
        }
    }

    internal fun parseOsrmResponse(
        jsonText: String,
        calculatedAtMillis: Long,
    ): RouteCalculationResult {
        val root = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            throw RoutingException.ParseError("Invalid JSON response received from OSRM.")
        }

        val statusCode = root.optString("code")
        if (!statusCode.equals("Ok", ignoreCase = true)) {
            val serverMessage = root.optString("message").takeIf { it.isNotBlank() }
            when (statusCode) {
                "NoRoute", "NoSegment" -> throw RoutingException.NoRouteFound(
                    "No drivable road route was found between your location and this destination.",
                )
                else -> throw RoutingException.ApiError(
                    httpCode = 200,
                    osrmCode = statusCode.takeIf { it.isNotBlank() },
                    message = serverMessage ?: "OSRM could not compute a route ($statusCode).",
                )
            }
        }

        val routesArray = root.optJSONArray("routes")
            ?: throw RoutingException.NoRouteFound("No driving routes were returned by OSRM.")

        if (routesArray.length() == 0) {
            throw RoutingException.NoRouteFound("No driving route exists for the selected destination.")
        }

        val parsedRawRoutes = ArrayList<DrivingRoute>(routesArray.length())

        for (routeIdx in 0 until routesArray.length()) {
            val routeObj = routesArray.optJSONObject(routeIdx) ?: continue
            val routeGeometry = parseGeoJsonLineString(routeObj.optJSONObject("geometry"))
            if (routeGeometry.size < 2) continue

            val totalDistance = routeObj.optDouble("distance", 0.0).coerceAtLeast(0.0)
            val totalDuration = routeObj.optDouble("duration", 0.0).coerceAtLeast(0.0)

            val parsedSteps = mutableListOf<RouteManeuverStep>()
            val legsArray = routeObj.optJSONArray("legs")
            if (legsArray != null) {
                for (legIdx in 0 until legsArray.length()) {
                    val legObj = legsArray.optJSONObject(legIdx) ?: continue
                    val stepsArray = legObj.optJSONArray("steps") ?: continue

                    for (stepIdx in 0 until stepsArray.length()) {
                        val stepObj = stepsArray.optJSONObject(stepIdx) ?: continue
                        parsedSteps.add(
                            parseRouteStep(
                                stepObj = stepObj,
                                stepIndex = parsedSteps.size,
                                fallbackPoint = routeGeometry.first(),
                            ),
                        )
                    }
                }
            }

            parsedRawRoutes.add(
                DrivingRoute(
                    id = "osrm_route_$routeIdx",
                    index = routeIdx,
                    label = "Route ${routeIdx + 1}",
                    summaryTag = "",
                    geometry = routeGeometry,
                    distanceMeters = totalDistance,
                    durationSeconds = totalDuration,
                    steps = parsedSteps,
                ),
            )
        }

        if (parsedRawRoutes.isEmpty()) {
            throw RoutingException.NoRouteFound(
                "No valid drivable route geometry was found for this destination.",
            )
        }

        // Order fastest route first and preserve only routes actually returned by OSRM
        val sortedRoutes = parsedRawRoutes
            .sortedBy { it.durationSeconds }
            .mapIndexed { idx, route ->
                route.copy(
                    id = "osrm_route_$idx",
                    index = idx,
                    label = "Route ${idx + 1}",
                    summaryTag = if (idx == 0) "Fastest" else "Alternative",
                )
            }

        return RouteCalculationResult(
            routes = sortedRoutes,
            calculatedAtMillis = calculatedAtMillis,
            hasLiveTraffic = false,
        )
    }

    private fun parseRouteStep(
        stepObj: JSONObject,
        stepIndex: Int,
        fallbackPoint: RoutePoint,
    ): RouteManeuverStep {
        val distanceMeters = stepObj.optDouble("distance", 0.0).coerceAtLeast(0.0)
        val durationSeconds = stepObj.optDouble("duration", 0.0).coerceAtLeast(0.0)
        val streetName = stepObj.optString("name").trim()
        val roadRef = stepObj.optString("ref").trim().takeIf { it.isNotBlank() }
        val rotaryName = stepObj.optString("rotary_name").trim().takeIf { it.isNotBlank() }
        val exits = stepObj.optString("exits").trim().takeIf { it.isNotBlank() }
        val destinations = stepObj.optString("destinations").trim().takeIf { it.isNotBlank() }

        val stepGeometry = parseGeoJsonLineString(stepObj.optJSONObject("geometry"))

        val maneuverObj = stepObj.optJSONObject("maneuver")
        val rawType = maneuverObj?.optString("type")?.trim().orEmpty()
        val rawModifier = maneuverObj?.optString("modifier")?.trim()?.takeIf { it.isNotBlank() }
        val maneuverType = ManeuverType.fromOsrmType(rawType)
        val turnDirection = resolveTurnDirection(maneuverType, rawModifier)

        val coordinate = parseCoordinatePair(
            pair = maneuverObj?.optJSONArray("location"),
            fallback = stepGeometry.firstOrNull() ?: fallbackPoint,
        )
        val bearingBefore = if (maneuverObj != null && maneuverObj.has("bearing_before")) {
            maneuverObj.optInt("bearing_before")
        } else {
            null
        }
        val bearingAfter = if (maneuverObj != null && maneuverObj.has("bearing_after")) {
            maneuverObj.optInt("bearing_after")
        } else {
            null
        }
        val exitNumber = if (maneuverObj != null && maneuverObj.has("exit")) {
            maneuverObj.optInt("exit")
        } else {
            null
        }

        val instructionText = buildReadableInstruction(
            maneuverType = maneuverType,
            rawModifier = rawModifier,
            streetName = streetName,
            roadRef = roadRef,
            rotaryName = rotaryName,
            exitNumber = exitNumber,
            exits = exits,
            destinations = destinations,
            bearingAfter = bearingAfter,
        )

        return RouteManeuverStep(
            stepIndex = stepIndex,
            maneuverType = maneuverType,
            rawManeuverType = rawType,
            rawModifier = rawModifier,
            turnDirection = turnDirection,
            instructionText = instructionText,
            streetName = streetName,
            roadRef = roadRef,
            coordinate = coordinate,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            stepGeometry = stepGeometry,
            exitNumber = exitNumber,
            bearingBefore = bearingBefore,
            bearingAfter = bearingAfter,
        )
    }

    private fun resolveTurnDirection(
        maneuverType: ManeuverType,
        rawModifier: String?,
    ): TurnDirection = when (maneuverType) {
        ManeuverType.DEPART -> TurnDirection.DEPART
        ManeuverType.ARRIVE -> TurnDirection.ARRIVE
        ManeuverType.ROUNDABOUT,
        ManeuverType.ROTARY,
        ManeuverType.EXIT_ROUNDABOUT,
        ManeuverType.EXIT_ROTARY,
        -> TurnDirection.ROUNDABOUT
        else -> TurnDirection.fromOsrmModifier(rawModifier).let { parsed ->
            if (parsed == TurnDirection.UNKNOWN &&
                (maneuverType == ManeuverType.CONTINUE || maneuverType == ManeuverType.NEW_NAME)
            ) {
                TurnDirection.STRAIGHT
            } else {
                parsed
            }
        }
    }

    internal fun buildReadableInstruction(
        maneuverType: ManeuverType,
        rawModifier: String?,
        streetName: String,
        roadRef: String? = null,
        rotaryName: String? = null,
        exitNumber: Int? = null,
        exits: String? = null,
        destinations: String? = null,
        bearingAfter: Int? = null,
    ): String {
        val roadLabel = when {
            streetName.isNotBlank() && roadRef != null && !streetName.contains(roadRef) ->
                "$streetName ($roadRef)"
            streetName.isNotBlank() -> streetName
            roadRef != null -> roadRef
            destinations != null -> destinations
            else -> ""
        }
        val ontoClause = if (roadLabel.isNotBlank()) " onto $roadLabel" else ""
        val onClause = if (roadLabel.isNotBlank()) " on $roadLabel" else ""
        val modifierPhrase = formatModifierPhrase(rawModifier)

        return when (maneuverType) {
            ManeuverType.DEPART -> {
                val compass = bearingAfter?.let { bearingToCompass(it) }
                when {
                    compass != null && roadLabel.isNotBlank() -> "Head $compass on $roadLabel"
                    compass != null -> "Head $compass"
                    roadLabel.isNotBlank() -> "Start on $roadLabel"
                    else -> "Depart"
                }
            }

            ManeuverType.ARRIVE -> {
                when (rawModifier?.lowercase(Locale.US)) {
                    "left" -> "Arrive at destination on your left"
                    "right" -> "Arrive at destination on your right"
                    else -> if (roadLabel.isNotBlank()) {
                        "Arrive at destination$onClause"
                    } else {
                        "Arrive at destination"
                    }
                }
            }

            ManeuverType.TURN,
            ManeuverType.END_OF_ROAD,
            ManeuverType.ROUNDABOUT_TURN,
            -> {
                if (rawModifier.equals("uturn", ignoreCase = true)) {
                    "Make a U-turn$ontoClause"
                } else if (modifierPhrase != null) {
                    "Turn $modifierPhrase$ontoClause"
                } else {
                    "Turn$ontoClause"
                }
            }

            ManeuverType.NEW_NAME,
            ManeuverType.CONTINUE,
            -> {
                when (rawModifier?.lowercase(Locale.US)) {
                    "uturn" -> "Make a U-turn$ontoClause"
                    "left", "sharp left", "slight left" -> "Bear $modifierPhrase$ontoClause"
                    "right", "sharp right", "slight right" -> "Bear $modifierPhrase$ontoClause"
                    else -> if (roadLabel.isNotBlank()) {
                        "Continue straight onto $roadLabel"
                    } else {
                        "Continue straight"
                    }
                }
            }

            ManeuverType.MERGE -> {
                if (modifierPhrase != null && !rawModifier.equals("straight", ignoreCase = true)) {
                    "Merge $modifierPhrase$ontoClause"
                } else {
                    "Merge$ontoClause"
                }
            }

            ManeuverType.ON_RAMP -> {
                if (modifierPhrase != null && !rawModifier.equals("straight", ignoreCase = true)) {
                    "Take the ramp on the $modifierPhrase$ontoClause"
                } else {
                    "Take the ramp$ontoClause"
                }
            }

            ManeuverType.OFF_RAMP -> {
                val exitTag = exits?.let { " exit $it" }.orEmpty()
                if (modifierPhrase != null && !rawModifier.equals("straight", ignoreCase = true)) {
                    "Take$exitTag ramp on the $modifierPhrase$ontoClause"
                } else {
                    "Take$exitTag exit$ontoClause"
                }
            }

            ManeuverType.FORK -> {
                when (rawModifier?.lowercase(Locale.US)) {
                    "left", "slight left", "sharp left" -> "Keep left at the fork$ontoClause"
                    "right", "slight right", "sharp right" -> "Keep right at the fork$ontoClause"
                    else -> "Continue at the fork$ontoClause"
                }
            }

            ManeuverType.ROUNDABOUT,
            ManeuverType.ROTARY,
            -> {
                val circleName = rotaryName?.let { " ($it)" }.orEmpty()
                val baseCircle = if (maneuverType == ManeuverType.ROTARY) "rotary" else "roundabout"
                if (exitNumber != null && exitNumber > 0) {
                    "Enter $baseCircle$circleName and take the ${formatOrdinal(exitNumber)} exit$ontoClause"
                } else {
                    "Enter $baseCircle$circleName$ontoClause"
                }
            }

            ManeuverType.EXIT_ROUNDABOUT,
            ManeuverType.EXIT_ROTARY,
            -> {
                val baseCircle = if (maneuverType == ManeuverType.EXIT_ROTARY) "rotary" else "roundabout"
                "Exit $baseCircle$ontoClause"
            }

            ManeuverType.NOTIFICATION,
            ManeuverType.UNKNOWN,
            -> {
                if (modifierPhrase != null && !rawModifier.equals("straight", ignoreCase = true)) {
                    "Turn $modifierPhrase$ontoClause"
                } else if (roadLabel.isNotBlank()) {
                    "Continue on $roadLabel"
                } else {
                    "Continue"
                }
            }
        }
    }

    private fun formatModifierPhrase(rawModifier: String?): String? =
        when (rawModifier?.lowercase(Locale.US)?.trim()) {
            "left" -> "left"
            "right" -> "right"
            "sharp left" -> "sharp left"
            "sharp right" -> "sharp right"
            "slight left" -> "slight left"
            "slight right" -> "slight right"
            "straight" -> "straight"
            "uturn" -> "U-turn"
            else -> null
        }

    private fun formatOrdinal(number: Int): String {
        val mod100 = number % 100
        val suffix = if (mod100 in 11..13) {
            "th"
        } else {
            when (number % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        return "$number$suffix"
    }

    private fun bearingToCompass(bearing: Int): String {
        val normalized = ((bearing % 360) + 360) % 360
        val directions = arrayOf(
            "north",
            "northeast",
            "east",
            "southeast",
            "south",
            "southwest",
            "west",
            "northwest",
        )
        val index = ((normalized + 22) / 45) % 8
        return directions[index]
    }

    private fun parseGeoJsonLineString(geometryObj: JSONObject?): List<RoutePoint> {
        val coordinatesArray = geometryObj?.optJSONArray("coordinates") ?: return emptyList()
        val points = ArrayList<RoutePoint>(coordinatesArray.length())
        for (i in 0 until coordinatesArray.length()) {
            val pair = coordinatesArray.optJSONArray(i) ?: continue
            if (pair.length() < 2) continue
            val lon = pair.optDouble(0, Double.NaN)
            val lat = pair.optDouble(1, Double.NaN)
            if (!lat.isNaN() && !lon.isNaN()) {
                points.add(RoutePoint(latitude = lat, longitude = lon))
            }
        }
        return points
    }

    private fun parseCoordinatePair(
        pair: JSONArray?,
        fallback: RoutePoint,
    ): RoutePoint {
        if (pair == null || pair.length() < 2) return fallback
        val lon = pair.optDouble(0, Double.NaN)
        val lat = pair.optDouble(1, Double.NaN)
        return if (!lat.isNaN() && !lon.isNaN()) {
            RoutePoint(latitude = lat, longitude = lon)
        } else {
            fallback
        }
    }
}
