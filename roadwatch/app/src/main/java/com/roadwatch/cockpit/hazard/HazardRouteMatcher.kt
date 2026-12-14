package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import kotlin.math.cos

/**
 * Reusable geometry matcher that filters road hazards against a selected driving route.
 *
 * - Deduplicates identical hazard IDs.
 * - Excludes repaired hazards.
 * - Optionally excludes fictional DEMO hazards (e.g., during real-world live GPS navigation).
 * - Projects each hazard onto route segments using cumulative route distance.
 */
object HazardRouteMatcher {

    const val DEFAULT_ROUTE_CORRIDOR_METERS = 60.0
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun matchHazardsToRoute(
        route: DrivingRoute?,
        hazards: List<RoadHazard>,
        maxDistanceFromRouteMeters: Double = DEFAULT_ROUTE_CORRIDOR_METERS,
        includeDemoHazards: Boolean = true,
    ): List<MatchedRouteHazard> {
        if (route == null || route.geometry.size < 2 || hazards.isEmpty()) {
            return emptyList()
        }

        val polyline = route.geometry
        val cumulativeDistances = RouteProgressTracker.computeCumulativeDistances(polyline)

        return hazards
            .asSequence()
            .distinctBy { it.id }
            .filter { it.status != HazardStatus.REPAIRED }
            .filter { includeDemoHazards || it.source != HazardSource.DEMO }
            .mapNotNull { hazard ->
                val match = projectPointOntoPolyline(
                    point = RoutePoint(hazard.latitude, hazard.longitude),
                    polyline = polyline,
                    cumulativeDistances = cumulativeDistances,
                ) ?: return@mapNotNull null

                if (match.crossTrackErrorMeters <= maxDistanceFromRouteMeters) {
                    MatchedRouteHazard(
                        hazard = hazard,
                        distanceAlongRouteMeters = match.distanceAlongRouteMeters,
                        crossTrackErrorMeters = match.crossTrackErrorMeters,
                    )
                } else {
                    null
                }
            }
            .sortedBy { it.distanceAlongRouteMeters }
            .toList()
    }

    private data class PolylineProjection(
        val distanceAlongRouteMeters: Double,
        val crossTrackErrorMeters: Double,
    )

    private fun projectPointOntoPolyline(
        point: RoutePoint,
        polyline: List<RoutePoint>,
        cumulativeDistances: DoubleArray,
    ): PolylineProjection? {
        if (polyline.size < 2) return null

        var bestError = Double.MAX_VALUE
        var bestDistanceAlong = 0.0

        for (i in 0 until polyline.lastIndex) {
            val a = polyline[i]
            val b = polyline[i + 1]
            val refLatRad = Math.toRadians((a.latitude + b.latitude) * 0.5)
            val cosLat = cos(refLatRad).coerceAtLeast(0.01)

            val bx = Math.toRadians(b.longitude - a.longitude) * EARTH_RADIUS_METERS * cosLat
            val by = Math.toRadians(b.latitude - a.latitude) * EARTH_RADIUS_METERS
            val qx = Math.toRadians(point.longitude - a.longitude) * EARTH_RADIUS_METERS * cosLat
            val qy = Math.toRadians(point.latitude - a.latitude) * EARTH_RADIUS_METERS

            val lenSq = bx * bx + by * by
            val t = if (lenSq <= 1e-9) {
                0.0
            } else {
                ((qx * bx + qy * by) / lenSq).coerceIn(0.0, 1.0)
            }

            val projected = RoutePoint(
                latitude = a.latitude + (b.latitude - a.latitude) * t,
                longitude = a.longitude + (b.longitude - a.longitude) * t,
            )
            val errorMeters = RouteProgressTracker.haversineMeters(point, projected)
            if (errorMeters < bestError) {
                bestError = errorMeters
                val segLen = (cumulativeDistances[i + 1] - cumulativeDistances[i]).coerceAtLeast(0.0)
                bestDistanceAlong = cumulativeDistances[i] + t * segLen
            }
        }

        return PolylineProjection(
            distanceAlongRouteMeters = bestDistanceAlong,
            crossTrackErrorMeters = bestError,
        )
    }
}
