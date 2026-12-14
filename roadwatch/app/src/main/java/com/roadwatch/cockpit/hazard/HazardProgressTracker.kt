package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import kotlin.math.max

data class HazardProgressEvaluation(
    val matchedRouteHazards: List<MatchedRouteHazard>,
    val newlyPassedHazards: List<RoadHazard>,
    val allPassedIdsForRoute: Set<String>,
    val upcomingHazards: List<MatchedRouteHazard>,
    val nearestUpcoming: MatchedRouteHazard?,
    val distanceToNearestMeters: Double?,
    val warningState: HazardWarningState,
)

/**
 * Projects route-relevant hazards onto the selected driving route and evaluates
 * monotonic route-distance countdowns and pass detection using the navigation
 * tracker's route progress.
 */
class HazardProgressTracker(
    val route: DrivingRoute,
    private val config: HazardProximityConfig = HazardProximityConfig(),
) {
    private val cumulativeDistancesMeters: DoubleArray =
        RouteProgressTracker.computeCumulativeDistances(route.geometry)
    val totalGeometryDistanceMeters: Double = cumulativeDistancesMeters.lastOrNull() ?: 0.0

    val distanceScaleFactor: Double =
        if (totalGeometryDistanceMeters > 1.0 && route.distanceMeters > 0.0) {
            route.distanceMeters / totalGeometryDistanceMeters
        } else {
            1.0
        }

    fun matchHazardsForRoute(
        hazards: List<RoadHazard>,
        includeDemoHazards: Boolean,
    ): List<MatchedRouteHazard> = HazardRouteMatcher.matchHazardsToRoute(
        route = route,
        hazards = hazards,
        maxDistanceFromRouteMeters = config.routeCorridorMeters,
        includeDemoHazards = includeDemoHazards,
    )

    fun evaluate(
        vehicleProgressGeomMeters: Double,
        matchedHazards: List<MatchedRouteHazard>,
        alreadyPassedIds: Set<String>,
        gpsAccuracyMeters: Float?,
        isSimulated: Boolean,
    ): HazardProgressEvaluation {
        if (matchedHazards.isEmpty() || route.geometry.size < 2) {
            return HazardProgressEvaluation(
                matchedRouteHazards = matchedHazards,
                newlyPassedHazards = emptyList(),
                allPassedIdsForRoute = emptySet(),
                upcomingHazards = emptyList(),
                nearestUpcoming = null,
                distanceToNearestMeters = null,
                warningState = HazardWarningState.NO_HAZARD,
            )
        }

        val clampedVehicleProgress = vehicleProgressGeomMeters.coerceIn(0.0, totalGeometryDistanceMeters)

        val passToleranceRouteMeters = if (isSimulated) {
            config.passToleranceSimulatedMeters
        } else {
            val accuracyMargin = (gpsAccuracyMeters ?: 10f)
                .coerceAtMost(config.maxAccuracyToleranceMeters)
                .toDouble() * 0.6
            max(config.passToleranceBaseMeters, accuracyMargin)
        }
        val passToleranceGeomMeters = passToleranceRouteMeters / distanceScaleFactor.coerceAtLeast(0.1)

        val passedSet = LinkedHashSet<String>()
        val newlyPassed = mutableListOf<RoadHazard>()
        val upcoming = mutableListOf<MatchedRouteHazard>()

        // Matched hazards are already deduplicated by ID and sorted along route distance.
        for (matched in matchedHazards) {
            val hazard = matched.hazard
            val isAlreadyPassed = hazard.id in alreadyPassedIds
            val hasPassedByRouteProgress =
                clampedVehicleProgress > (matched.distanceAlongRouteMeters + passToleranceGeomMeters)

            if (isAlreadyPassed) {
                passedSet.add(hazard.id)
            } else if (hasPassedByRouteProgress) {
                passedSet.add(hazard.id)
                newlyPassed.add(hazard)
            } else {
                upcoming.add(matched)
            }
        }

        val nearest = upcoming.firstOrNull()
        val distanceMeters = nearest?.let { matched ->
            val rawGeomDelta = (matched.distanceAlongRouteMeters - clampedVehicleProgress).coerceAtLeast(0.0)
            (rawGeomDelta * distanceScaleFactor).coerceAtLeast(0.0)
        }

        val state = classifyDistance(distanceMeters)

        return HazardProgressEvaluation(
            matchedRouteHazards = matchedHazards,
            newlyPassedHazards = newlyPassed,
            allPassedIdsForRoute = passedSet,
            upcomingHazards = upcoming,
            nearestUpcoming = nearest,
            distanceToNearestMeters = distanceMeters,
            warningState = state,
        )
    }

    fun classifyDistance(distanceMeters: Double?): HazardWarningState {
        if (distanceMeters == null) return HazardWarningState.NO_HAZARD
        return when {
            distanceMeters <= config.criticalThresholdMeters -> HazardWarningState.CRITICAL
            distanceMeters <= config.warningThresholdMeters -> HazardWarningState.WARNING
            else -> HazardWarningState.UPCOMING
        }
    }
}
