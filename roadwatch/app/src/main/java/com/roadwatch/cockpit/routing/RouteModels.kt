package com.roadwatch.cockpit.routing

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class RoutePoint(
    val latitude: Double,
    val longitude: Double,
)

enum class TurnDirection(val label: String) {
    LEFT("left"),
    RIGHT("right"),
    SHARP_LEFT("sharp left"),
    SHARP_RIGHT("sharp right"),
    SLIGHT_LEFT("slight left"),
    SLIGHT_RIGHT("slight right"),
    STRAIGHT("straight"),
    ROUNDABOUT("roundabout"),
    U_TURN("U-turn"),
    DEPART("depart"),
    ARRIVE("arrive"),
    UNKNOWN("unknown"),
    ;

    companion object {
        fun fromOsrmModifier(modifier: String?): TurnDirection = when (modifier?.lowercase(Locale.US)?.trim()) {
            "left" -> LEFT
            "right" -> RIGHT
            "sharp left" -> SHARP_LEFT
            "sharp right" -> SHARP_RIGHT
            "slight left" -> SLIGHT_LEFT
            "slight right" -> SLIGHT_RIGHT
            "straight" -> STRAIGHT
            "uturn" -> U_TURN
            else -> UNKNOWN
        }
    }
}

/**
 * Structured maneuver classification derived from OSRM `maneuver.type` and `maneuver.modifier`.
 */
enum class ManeuverType {
    TURN,
    NEW_NAME,
    DEPART,
    ARRIVE,
    MERGE,
    ON_RAMP,
    OFF_RAMP,
    FORK,
    END_OF_ROAD,
    CONTINUE,
    ROUNDABOUT,
    ROTARY,
    ROUNDABOUT_TURN,
    EXIT_ROUNDABOUT,
    EXIT_ROTARY,
    NOTIFICATION,
    UNKNOWN,
    ;

    companion object {
        fun fromOsrmType(type: String?): ManeuverType = when (type?.lowercase(Locale.US)?.trim()) {
            "turn" -> TURN
            "new name" -> NEW_NAME
            "depart" -> DEPART
            "arrive" -> ARRIVE
            "merge" -> MERGE
            "on ramp" -> ON_RAMP
            "off ramp" -> OFF_RAMP
            "fork" -> FORK
            "end of road" -> END_OF_ROAD
            "continue" -> CONTINUE
            "roundabout" -> ROUNDABOUT
            "rotary" -> ROTARY
            "roundabout turn" -> ROUNDABOUT_TURN
            "exit roundabout" -> EXIT_ROUNDABOUT
            "exit rotary" -> EXIT_ROTARY
            "notification" -> NOTIFICATION
            else -> UNKNOWN
        }
    }
}

/**
 * Turn-by-turn OSRM step preserved for Phase 7 live navigation and Phase 8 BLE GATT transmission.
 */
data class RouteManeuverStep(
    val stepIndex: Int,
    val maneuverType: ManeuverType,
    val rawManeuverType: String,
    val rawModifier: String?,
    val turnDirection: TurnDirection,
    val instructionText: String,
    val streetName: String,
    val roadRef: String? = null,
    val coordinate: RoutePoint,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val stepGeometry: List<RoutePoint>,
    val exitNumber: Int? = null,
    val bearingBefore: Int? = null,
    val bearingAfter: Int? = null,
)

data class DrivingRoute(
    val id: String,
    val index: Int,
    val label: String,
    val summaryTag: String,
    val geometry: List<RoutePoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteManeuverStep>,
) {
    fun estimatedArrivalMillis(baselineMillis: Long): Long =
        baselineMillis + (durationSeconds * 1000.0).roundToLong().coerceAtLeast(0L)
}

data class RouteOriginInfo(
    val latitude: Double,
    val longitude: Double,
    val isStaleReading: Boolean,
    val accuracyMeters: Float?,
    val provider: String,
)

data class RouteCalculationResult(
    val routes: List<DrivingRoute>,
    val calculatedAtMillis: Long,
    val hasLiveTraffic: Boolean = false,
)

object RouteFormatting {
    /**
     * Formats total route distance in kilometres (e.g., "0.85 km", "5.8 km", "142 km").
     */
    fun formatDistanceKm(distanceMeters: Double): String {
        val km = (distanceMeters.coerceAtLeast(0.0)) / 1000.0
        return when {
            km < 1.0 -> String.format(Locale.US, "%.2f km", km)
            km < 100.0 -> String.format(Locale.US, "%.1f km", km)
            else -> String.format(Locale.US, "%.0f km", km)
        }
    }

    fun formatDuration(durationSeconds: Double): String {
        val safeSeconds = durationSeconds.coerceAtLeast(0.0)
        if (safeSeconds < 60.0) return "< 1 min"
        val totalMinutes = (safeSeconds / 60.0).roundToInt().coerceAtLeast(1)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0 -> "$minutes min"
            minutes == 0 -> "$hours hr"
            else -> "$hours hr $minutes min"
        }
    }

    fun formatEta(baselineMillis: Long, durationSeconds: Double): String {
        val arrivalMillis = baselineMillis + (durationSeconds * 1000.0).roundToLong().coerceAtLeast(0L)
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        return formatter.format(Date(arrivalMillis))
    }
}
