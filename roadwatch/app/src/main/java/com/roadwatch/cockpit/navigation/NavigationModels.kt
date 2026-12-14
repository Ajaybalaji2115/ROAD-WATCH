package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.TurnDirection
import java.util.Locale
import kotlin.math.roundToInt

enum class NavigationMode {
    LIVE,
    SIMULATED,
}

enum class NavigationStatus {
    IDLE,
    ACTIVE,
    PAUSED_SIMULATION,
    GPS_SIGNAL_WEAK,
    GPS_UNAVAILABLE,
    OFF_ROUTE_RECALCULATING,
    REROUTE_FAILED,
    ARRIVED,
}

enum class GpsNavigationHealth {
    VALID,
    SIGNAL_WEAK,
    STALE,
    UNAVAILABLE,
    PERMISSION_DENIED,
    LOCATION_DISABLED,
    SIMULATED,
}

enum class ManeuverIconType {
    STRAIGHT,
    LEFT,
    RIGHT,
    SLIGHT_LEFT,
    SLIGHT_RIGHT,
    SHARP_LEFT,
    SHARP_RIGHT,
    U_TURN,
    ROUNDABOUT,
    MERGE_LEFT,
    MERGE_RIGHT,
    MERGE,
    FORK_LEFT,
    FORK_RIGHT,
    RAMP_LEFT,
    RAMP_RIGHT,
    DEPART,
    ARRIVE,
    UNKNOWN,
}

data class MappedManeuver(
    val iconType: ManeuverIconType,
    val maneuverType: ManeuverType,
    val turnDirection: TurnDirection,
    val directionTitle: String,
    val instructionText: String,
    val roadName: String?,
    val exitNumber: Int? = null,
    val isFallbackUnknown: Boolean = false,
)

enum class SimulationSpeed(
    val multiplier: Float,
    val label: String,
) {
    X1(1f, "1x"),
    X2(2f, "2x"),
    X4(4f, "4x"),
    X8(8f, "8x"),
}

data class SimulatedPosition(
    val latitude: Double,
    val longitude: Double,
    val bearingDegrees: Float,
    val distanceAlongRouteMeters: Double,
    val timestampMillis: Long,
)

data class NavigationMapMarker(
    val latitude: Double,
    val longitude: Double,
    val bearingDegrees: Float,
    val hasReliableBearing: Boolean,
    val accuracyMeters: Float?,
    val isSimulated: Boolean,
)

/**
 * Reusable turn-by-turn instruction snapshot prepared for Phase 8 BLE GATT transmission
 * to the ESP32-S3 + 3.5-inch TFT cockpit display. Not transmitted in Phase 7.
 */
data class NavigationInstructionSnapshot(
    val isNavigationActive: Boolean = false,
    val maneuverType: ManeuverType = ManeuverType.UNKNOWN,
    val direction: TurnDirection = TurnDirection.UNKNOWN,
    val distanceToNextManeuverMeters: Int = 0,
    val instructionText: String = "",
    val roadName: String? = null,
    val roundaboutExitNumber: Int? = null,
    val remainingRouteDistanceMeters: Int = 0,
    val remainingDurationSeconds: Int = 0,
    val isLocationValid: Boolean = false,
    val mode: NavigationMode = NavigationMode.LIVE,
    val timestampMillis: Long = 0L,
)

object NavigationFormatting {
    fun formatManeuverDistance(distanceMeters: Double): String {
        val safe = distanceMeters.coerceAtLeast(0.0)
        return when {
            safe < 50.0 -> "${((safe / 5.0).roundToInt() * 5).coerceAtLeast(0)} m"
            safe < 1_000.0 -> "${((safe / 10.0).roundToInt() * 10)} m"
            safe < 10_000.0 -> String.format(Locale.US, "%.1f km", safe / 1000.0)
            else -> String.format(Locale.US, "%.0f km", safe / 1000.0)
        }
    }
}
