package com.roadwatch.cockpit.hazard

import java.util.Locale
import kotlin.math.roundToInt

enum class HazardWarningState {
    NO_HAZARD,
    UPCOMING,
    WARNING,
    CRITICAL,
    PASSED,
}

/**
 * Configurable thresholds and tolerances for road hazard proximity warnings.
 * The 200 m warning and 50 m critical thresholds are tuned for prototype testing.
 */
data class HazardProximityConfig(
    val warningThresholdMeters: Double = 200.0,
    val criticalThresholdMeters: Double = 50.0,
    val routeCorridorMeters: Double = HazardRouteMatcher.DEFAULT_ROUTE_CORRIDOR_METERS,
    val passToleranceBaseMeters: Double = 15.0,
    val passToleranceSimulatedMeters: Double = 8.0,
    val maxAccuracyToleranceMeters: Float = 35f,
    val passedBannerDurationMillis: Long = 3_500L,
)

object HazardDistanceFormatter {

    fun formatCountdownDistance(distanceMeters: Double): String {
        val safe = distanceMeters.coerceAtLeast(0.0)
        return when {
            safe < 50.0 -> "${((safe / 5.0).roundToInt() * 5).coerceAtLeast(0)} m"
            safe < 1_000.0 -> "${((safe / 10.0).roundToInt() * 10)} m"
            safe < 10_000.0 -> String.format(Locale.US, "%.1f km", safe / 1_000.0)
            else -> String.format(Locale.US, "%.0f km", safe / 1_000.0)
        }
    }
}
