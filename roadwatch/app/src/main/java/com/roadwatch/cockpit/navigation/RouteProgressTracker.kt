package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.TurnDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class StepRoutePosition(
    val step: RouteManeuverStep,
    val routeDistanceMeters: Double,
    val segmentIndex: Int,
)

data class RouteProgressEvaluation(
    val matchedPoint: RoutePoint,
    val matchedSegmentIndex: Int,
    val routeBearingDegrees: Float,
    val progressAlongRouteMeters: Double,
    val crossTrackErrorMeters: Double,
    val isOnRoute: Boolean,
    val isSignificantOffRouteReading: Boolean,
    val isInaccurateForAdvancement: Boolean,
    val currentStepIndex: Int,
    val upcomingStepIndex: Int,
    val upcomingStep: RouteManeuverStep?,
    val currentRoadName: String?,
    val distanceToNextManeuverMeters: Double,
    val remainingRouteDistanceMeters: Double,
    val remainingDurationSeconds: Double,
    val progressFraction: Float,
    val travelledGeometry: List<RoutePoint>,
    val remainingGeometry: List<RoutePoint>,
    val hasArrived: Boolean,
    val maneuverAdvanced: Boolean,
)

/**
 * Pure Kotlin route geometry matcher and progress tracker.
 *
 * Matches GPS positions to the selected OSRM polyline using local segment projection
 * anchored around previous progress so overlapping roads, intersections, and route loops
 * do not cause backward jumps or false maneuver skipping.
 */
class RouteProgressTracker(
    val route: DrivingRoute,
) {
    val polyline: List<RoutePoint> = route.geometry
    val cumulativeDistancesMeters: DoubleArray = computeCumulativeDistances(polyline)
    val totalGeometryDistanceMeters: Double = cumulativeDistancesMeters.lastOrNull() ?: 0.0
    val stepPositions: List<StepRoutePosition> = alignStepsToGeometry(route, polyline, cumulativeDistancesMeters)

    private val distanceScaleFactor: Double =
        if (totalGeometryDistanceMeters > 1.0 && route.distanceMeters > 0.0) {
            route.distanceMeters / totalGeometryDistanceMeters
        } else {
            1.0
        }

    var previousProgressMeters: Double = 0.0
        private set
    var hasLockedOnRoute: Boolean = false
        private set
    var currentStepIndex: Int = 0
        private set
    var upcomingStepIndex: Int = determineInitialUpcomingStepIndex(stepPositions)
        private set

    private var consecutivePastUpcomingStepCount: Int = 0

    fun initialEvaluation(): RouteProgressEvaluation {
        val startPoint = polyline.firstOrNull() ?: RoutePoint(0.0, 0.0)
        val initialBearing = if (polyline.size >= 2) {
            computeBearingDegrees(polyline[0], polyline[1])
        } else {
            0f
        }
        val upcoming = stepPositions.getOrNull(upcomingStepIndex)
        val nextDist = ((upcoming?.routeDistanceMeters ?: totalGeometryDistanceMeters) * distanceScaleFactor)
            .coerceAtLeast(0.0)
        val totalRemaining = (totalGeometryDistanceMeters * distanceScaleFactor).coerceAtLeast(0.0)

        return RouteProgressEvaluation(
            matchedPoint = startPoint,
            matchedSegmentIndex = 0,
            routeBearingDegrees = initialBearing,
            progressAlongRouteMeters = 0.0,
            crossTrackErrorMeters = 0.0,
            isOnRoute = true,
            isSignificantOffRouteReading = false,
            isInaccurateForAdvancement = false,
            currentStepIndex = currentStepIndex,
            upcomingStepIndex = upcomingStepIndex,
            upcomingStep = upcoming?.step,
            currentRoadName = stepPositions.getOrNull(currentStepIndex)?.step?.streetName?.takeIf { it.isNotBlank() },
            distanceToNextManeuverMeters = nextDist,
            remainingRouteDistanceMeters = totalRemaining,
            remainingDurationSeconds = route.durationSeconds.coerceAtLeast(0.0),
            progressFraction = 0f,
            travelledGeometry = if (polyline.isNotEmpty()) listOf(polyline.first()) else emptyList(),
            remainingGeometry = polyline,
            hasArrived = false,
            maneuverAdvanced = false,
        )
    }

    fun evaluate(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float? = null,
        elapsedSecondsSinceLastUpdate: Double = 1.0,
        isSimulated: Boolean = false,
    ): RouteProgressEvaluation {
        if (polyline.size < 2) {
            return initialEvaluation().copy(
                matchedPoint = RoutePoint(latitude, longitude),
                hasArrived = true,
                remainingRouteDistanceMeters = 0.0,
                remainingDurationSeconds = 0.0,
                distanceToNextManeuverMeters = 0.0,
                progressFraction = 1f,
            )
        }

        val queryPoint = RoutePoint(latitude, longitude)
        val poorAccuracyForAdvancement = !isSimulated &&
            accuracyMeters != null &&
            accuracyMeters > MAX_ACCURACY_FOR_ADVANCEMENT_METERS
        val poorAccuracyForOffRoute = !isSimulated &&
            accuracyMeters != null &&
            accuracyMeters > MAX_ACCURACY_FOR_OFF_ROUTE_METERS

        // Effective off-route tolerance scales gracefully with GPS accuracy
        val onRouteThresholdMeters = if (isSimulated) {
            SIMULATED_ON_ROUTE_THRESHOLD_METERS
        } else {
            val accuracyMargin = (accuracyMeters?.toDouble() ?: 15.0) * 1.5
            max(BASE_ON_ROUTE_THRESHOLD_METERS, accuracyMargin)
                .coerceAtMost(MAX_ON_ROUTE_THRESHOLD_METERS)
        }

        // First search in a monotonic window anchored around previousProgressMeters once locked,
        // preventing route loops, overpasses, or intersections from snapping to the wrong pass.
        val projection = if (hasLockedOnRoute) {
            val minSearchDist = (previousProgressMeters - BACKWARD_WINDOW_METERS).coerceAtLeast(0.0)
            val forwardAllowance = max(
                MIN_FORWARD_WINDOW_METERS,
                elapsedSecondsSinceLastUpdate.coerceIn(0.5, 120.0) * MAX_PLAUSIBLE_VEHICLE_SPEED_MPS,
            )
            val maxSearchDist = (previousProgressMeters + forwardAllowance)
                .coerceAtMost(totalGeometryDistanceMeters)

            val localMatch = findClosestProjectionInDistanceRange(
                query = queryPoint,
                minDistanceMeters = minSearchDist,
                maxDistanceMeters = maxSearchDist,
            )

            if (localMatch.crossTrackErrorMeters <= onRouteThresholdMeters) {
                localMatch
            } else {
                // Keep local projection if we are truly drifting off route; only check global if
                // we haven't locked yet or if we want to verify the user isn't just far away.
                localMatch
            }
        } else {
            findClosestProjectionInDistanceRange(
                query = queryPoint,
                minDistanceMeters = 0.0,
                maxDistanceMeters = totalGeometryDistanceMeters,
            )
        }

        val isOnRoute = projection.crossTrackErrorMeters <= onRouteThresholdMeters
        val isSignificantOffRoute = !isSimulated &&
            !poorAccuracyForOffRoute &&
            projection.crossTrackErrorMeters > onRouteThresholdMeters

        var maneuverAdvanced = false
        var effectiveProgress = previousProgressMeters
        var effectiveSegIndex = findSegmentIndexForDistance(cumulativeDistancesMeters, previousProgressMeters)
        var effectivePoint = interpolatePointAtDistance(polyline, cumulativeDistancesMeters, previousProgressMeters)
        var effectiveBearing = computeSegmentBearing(polyline, effectiveSegIndex)

        if (!poorAccuracyForAdvancement && isOnRoute) {
            hasLockedOnRoute = true
            val candidateProgress = projection.distanceAlongRouteMeters
            if (candidateProgress >= previousProgressMeters) {
                effectiveProgress = candidateProgress
                previousProgressMeters = candidateProgress
                effectiveSegIndex = projection.segmentIndex
                effectivePoint = projection.projectedPoint
                effectiveBearing = projection.segmentBearingDegrees
            } else {
                // Ignore minor backward GPS jitter
                effectiveProgress = previousProgressMeters
                effectiveSegIndex = findSegmentIndexForDistance(cumulativeDistancesMeters, effectiveProgress)
                effectivePoint = interpolatePointAtDistance(polyline, cumulativeDistancesMeters, effectiveProgress)
                effectiveBearing = computeSegmentBearing(polyline, effectiveSegIndex)
            }

            // Advance maneuver step only when the vehicle has genuinely passed the maneuver point
            val requiredConfirmations = if (!isSimulated && (accuracyMeters ?: 0f) > 25f) 2 else 1
            val currentUpcoming = stepPositions.getOrNull(upcomingStepIndex)
            if (currentUpcoming != null && upcomingStepIndex < stepPositions.lastIndex) {
                val nextStepDist = stepPositions.getOrNull(upcomingStepIndex + 1)?.routeDistanceMeters
                    ?: totalGeometryDistanceMeters
                val spanToNext = (nextStepDist - currentUpcoming.routeDistanceMeters).coerceAtLeast(0.0)
                val passHysteresis = min(MANEUVER_PASS_HYSTERESIS_METERS, spanToNext * 0.45)

                if (effectiveProgress >= currentUpcoming.routeDistanceMeters + passHysteresis) {
                    consecutivePastUpcomingStepCount++
                    if (consecutivePastUpcomingStepCount >= requiredConfirmations) {
                        while (upcomingStepIndex < stepPositions.lastIndex) {
                            val stepToCheck = stepPositions[upcomingStepIndex]
                            val followingDist = stepPositions.getOrNull(upcomingStepIndex + 1)?.routeDistanceMeters
                                ?: totalGeometryDistanceMeters
                            val localSpan = (followingDist - stepToCheck.routeDistanceMeters).coerceAtLeast(0.0)
                            val threshold = min(MANEUVER_PASS_HYSTERESIS_METERS, localSpan * 0.45)
                            if (effectiveProgress >= stepToCheck.routeDistanceMeters + threshold) {
                                currentStepIndex = upcomingStepIndex
                                upcomingStepIndex++
                                maneuverAdvanced = true
                            } else {
                                break
                            }
                        }
                        consecutivePastUpcomingStepCount = 0
                    }
                } else {
                    consecutivePastUpcomingStepCount = 0
                }
            }
        } else if (!hasLockedOnRoute && !poorAccuracyForAdvancement) {
            // Before any lock, still show closest visual geometry split from start
            effectiveBearing = projection.segmentBearingDegrees
        }

        val upcoming = stepPositions.getOrNull(upcomingStepIndex)
        val distanceToNextManeuverMeters = if (upcoming != null) {
            ((upcoming.routeDistanceMeters - effectiveProgress).coerceAtLeast(0.0)) * distanceScaleFactor
        } else {
            0.0
        }

        val remainingRouteDistanceMeters =
            ((totalGeometryDistanceMeters - effectiveProgress).coerceAtLeast(0.0)) * distanceScaleFactor
        val progressFraction = if (totalGeometryDistanceMeters > 0.0) {
            (effectiveProgress / totalGeometryDistanceMeters).toFloat().coerceIn(0f, 1f)
        } else {
            1f
        }
        val remainingDurationSeconds =
            (route.durationSeconds * (1.0 - progressFraction.toDouble())).coerceAtLeast(0.0)

        val destPoint = polyline.last()
        val straightToDestination = haversineMeters(queryPoint, destPoint)
        val nearEndOfRoute = progressFraction >= ARRIVAL_MIN_PROGRESS_FRACTION ||
            totalGeometryDistanceMeters < SHORT_ROUTE_ARRIVAL_OVERRIDE_METERS
        val hasArrived = !poorAccuracyForAdvancement &&
            nearEndOfRoute &&
            (remainingRouteDistanceMeters <= ARRIVAL_REMAINING_THRESHOLD_METERS ||
                (isOnRoute && straightToDestination <= ARRIVAL_STRAIGHT_THRESHOLD_METERS))

        val (travelled, remaining) = splitGeometryAtProgress(
            polyline = polyline,
            segmentIndex = effectiveSegIndex,
            splitPoint = effectivePoint,
        )

        val activeLegStep = stepPositions.getOrNull(currentStepIndex)?.step
        val activeRoadName = activeLegStep?.streetName?.takeIf { it.isNotBlank() }

        return RouteProgressEvaluation(
            matchedPoint = effectivePoint,
            matchedSegmentIndex = effectiveSegIndex,
            routeBearingDegrees = effectiveBearing,
            progressAlongRouteMeters = effectiveProgress,
            crossTrackErrorMeters = projection.crossTrackErrorMeters,
            isOnRoute = isOnRoute,
            isSignificantOffRouteReading = isSignificantOffRoute,
            isInaccurateForAdvancement = poorAccuracyForAdvancement,
            currentStepIndex = currentStepIndex,
            upcomingStepIndex = upcomingStepIndex,
            upcomingStep = upcoming?.step,
            currentRoadName = activeRoadName,
            distanceToNextManeuverMeters = if (hasArrived) 0.0 else distanceToNextManeuverMeters,
            remainingRouteDistanceMeters = if (hasArrived) 0.0 else remainingRouteDistanceMeters,
            remainingDurationSeconds = if (hasArrived) 0.0 else remainingDurationSeconds,
            progressFraction = if (hasArrived) 1f else progressFraction,
            travelledGeometry = if (hasArrived) polyline else travelled,
            remainingGeometry = if (hasArrived) emptyList() else remaining,
            hasArrived = hasArrived,
            maneuverAdvanced = maneuverAdvanced,
        )
    }

    private data class SegmentProjection(
        val segmentIndex: Int,
        val projectedPoint: RoutePoint,
        val distanceAlongRouteMeters: Double,
        val crossTrackErrorMeters: Double,
        val segmentBearingDegrees: Float,
    )

    private fun findClosestProjectionInDistanceRange(
        query: RoutePoint,
        minDistanceMeters: Double,
        maxDistanceMeters: Double,
    ): SegmentProjection {
        val startSeg = findSegmentIndexForDistance(cumulativeDistancesMeters, minDistanceMeters)
        val endSeg = findSegmentIndexForDistance(cumulativeDistancesMeters, maxDistanceMeters)
            .coerceIn(startSeg, (polyline.size - 2).coerceAtLeast(0))

        var bestProjection: SegmentProjection? = null
        for (segIdx in startSeg..endSeg) {
            val a = polyline[segIdx]
            val b = polyline[segIdx + 1]
            val candidate = projectOntoSegment(
                query = query,
                a = a,
                b = b,
                segmentIndex = segIdx,
                segmentStartDistMeters = cumulativeDistancesMeters[segIdx],
                segmentEndDistMeters = cumulativeDistancesMeters[segIdx + 1],
            )
            if (bestProjection == null || candidate.crossTrackErrorMeters < bestProjection.crossTrackErrorMeters) {
                bestProjection = candidate
            }
        }

        return bestProjection ?: projectOntoSegment(
            query = query,
            a = polyline[0],
            b = polyline[1],
            segmentIndex = 0,
            segmentStartDistMeters = 0.0,
            segmentEndDistMeters = cumulativeDistancesMeters.getOrElse(1) { 0.0 },
        )
    }

    companion object {
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        const val MAX_ACCURACY_FOR_ADVANCEMENT_METERS = 50f
        const val MAX_ACCURACY_FOR_OFF_ROUTE_METERS = 65f
        const val BASE_ON_ROUTE_THRESHOLD_METERS = 45.0
        const val MAX_ON_ROUTE_THRESHOLD_METERS = 90.0
        const val SIMULATED_ON_ROUTE_THRESHOLD_METERS = 30.0
        const val BACKWARD_WINDOW_METERS = 35.0
        const val MIN_FORWARD_WINDOW_METERS = 400.0
        const val MAX_PLAUSIBLE_VEHICLE_SPEED_MPS = 55.0
        const val MANEUVER_PASS_HYSTERESIS_METERS = 12.0
        const val ARRIVAL_REMAINING_THRESHOLD_METERS = 25.0
        const val ARRIVAL_STRAIGHT_THRESHOLD_METERS = 25.0
        const val ARRIVAL_MIN_PROGRESS_FRACTION = 0.85f
        const val SHORT_ROUTE_ARRIVAL_OVERRIDE_METERS = 60.0

        fun computeCumulativeDistances(polyline: List<RoutePoint>): DoubleArray {
            if (polyline.isEmpty()) return DoubleArray(0)
            val distances = DoubleArray(polyline.size)
            distances[0] = 0.0
            for (i in 1 until polyline.size) {
                distances[i] = distances[i - 1] + haversineMeters(polyline[i - 1], polyline[i])
            }
            return distances
        }

        fun alignStepsToGeometry(
            route: DrivingRoute,
            polyline: List<RoutePoint>,
            cumulativeDistances: DoubleArray,
        ): List<StepRoutePosition> {
            if (polyline.isEmpty()) return emptyList()
            val totalGeomDist = cumulativeDistances.lastOrNull() ?: 0.0
            val steps = route.steps

            if (steps.isEmpty()) {
                val dest = polyline.last()
                return listOf(
                    StepRoutePosition(
                        step = RouteManeuverStep(
                            stepIndex = 0,
                            maneuverType = ManeuverType.ARRIVE,
                            rawManeuverType = "arrive",
                            rawModifier = null,
                            turnDirection = TurnDirection.ARRIVE,
                            instructionText = "Arrive at destination",
                            streetName = "",
                            coordinate = dest,
                            distanceMeters = 0.0,
                            durationSeconds = 0.0,
                            stepGeometry = listOf(dest),
                        ),
                        routeDistanceMeters = totalGeomDist,
                        segmentIndex = (polyline.size - 2).coerceAtLeast(0),
                    ),
                )
            }

            val scale = if (route.distanceMeters > 1.0 && totalGeomDist > 0.0) {
                totalGeomDist / route.distanceMeters
            } else {
                1.0
            }

            val result = ArrayList<StepRoutePosition>(steps.size)
            var lastSeg = 0
            var lastDist = 0.0
            var osrmCumulativeDist = 0.0

            for (i in steps.indices) {
                val step = steps[i]
                if (i == 0) {
                    result.add(StepRoutePosition(step = step, routeDistanceMeters = 0.0, segmentIndex = 0))
                    osrmCumulativeDist += step.distanceMeters
                    continue
                }
                if (i == steps.lastIndex && step.maneuverType == ManeuverType.ARRIVE) {
                    result.add(
                        StepRoutePosition(
                            step = step,
                            routeDistanceMeters = totalGeomDist.coerceAtLeast(lastDist),
                            segmentIndex = (polyline.size - 2).coerceAtLeast(lastSeg),
                        ),
                    )
                    break
                }

                val expectedGeomDist = (osrmCumulativeDist * scale).coerceIn(lastDist, totalGeomDist)
                osrmCumulativeDist += step.distanceMeters

                if (polyline.size < 2) {
                    result.add(StepRoutePosition(step = step, routeDistanceMeters = lastDist, segmentIndex = 0))
                    continue
                }

                var bestScore = Double.MAX_VALUE
                var bestDist = expectedGeomDist
                var bestSeg = lastSeg

                for (segIdx in lastSeg until polyline.lastIndex) {
                    val proj = projectOntoSegment(
                        query = step.coordinate,
                        a = polyline[segIdx],
                        b = polyline[segIdx + 1],
                        segmentIndex = segIdx,
                        segmentStartDistMeters = cumulativeDistances[segIdx],
                        segmentEndDistMeters = cumulativeDistances[segIdx + 1],
                    )
                    if (proj.distanceAlongRouteMeters + 1.0 < lastDist) continue

                    // Combine geometric closeness to step coordinate with OSRM expected distance
                    // so figure-8 loops pick the matching pass cleanly.
                    val score = proj.crossTrackErrorMeters + 0.15 * abs(proj.distanceAlongRouteMeters - expectedGeomDist)
                    if (score < bestScore) {
                        bestScore = score
                        bestDist = proj.distanceAlongRouteMeters.coerceAtLeast(lastDist)
                        bestSeg = segIdx
                    }
                }

                lastDist = bestDist
                lastSeg = bestSeg
                result.add(
                    StepRoutePosition(
                        step = step,
                        routeDistanceMeters = bestDist,
                        segmentIndex = bestSeg,
                    ),
                )
            }

            return result
        }

        private fun determineInitialUpcomingStepIndex(stepPositions: List<StepRoutePosition>): Int {
            if (stepPositions.size >= 2 && stepPositions[0].step.maneuverType == ManeuverType.DEPART) {
                return 1
            }
            return 0
        }

        private fun projectOntoSegment(
            query: RoutePoint,
            a: RoutePoint,
            b: RoutePoint,
            segmentIndex: Int,
            segmentStartDistMeters: Double,
            segmentEndDistMeters: Double,
        ): SegmentProjection {
            val refLatRad = Math.toRadians((a.latitude + b.latitude) * 0.5)
            val cosLat = cos(refLatRad).coerceAtLeast(0.01)

            val ax = 0.0
            val ay = 0.0
            val bx = Math.toRadians(b.longitude - a.longitude) * EARTH_RADIUS_METERS * cosLat
            val by = Math.toRadians(b.latitude - a.latitude) * EARTH_RADIUS_METERS
            val qx = Math.toRadians(query.longitude - a.longitude) * EARTH_RADIUS_METERS * cosLat
            val qy = Math.toRadians(query.latitude - a.latitude) * EARTH_RADIUS_METERS

            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq <= 1e-9) {
                0.0
            } else {
                ((qx * dx + qy * dy) / lenSq).coerceIn(0.0, 1.0)
            }

            val projected = RoutePoint(
                latitude = a.latitude + (b.latitude - a.latitude) * t,
                longitude = a.longitude + (b.longitude - a.longitude) * t,
            )
            val segLen = (segmentEndDistMeters - segmentStartDistMeters).coerceAtLeast(0.0)
            val distAlong = segmentStartDistMeters + t * segLen
            val errorMeters = haversineMeters(query, projected)
            val bearing = computeBearingDegrees(a, b)

            return SegmentProjection(
                segmentIndex = segmentIndex,
                projectedPoint = projected,
                distanceAlongRouteMeters = distAlong,
                crossTrackErrorMeters = errorMeters,
                segmentBearingDegrees = bearing,
            )
        }

        fun findSegmentIndexForDistance(
            cumulativeDistances: DoubleArray,
            targetDistanceMeters: Double,
        ): Int {
            if (cumulativeDistances.size < 2) return 0
            val clamped = targetDistanceMeters.coerceIn(0.0, cumulativeDistances.last())
            for (i in 0 until cumulativeDistances.lastIndex) {
                if (clamped <= cumulativeDistances[i + 1] + 1e-6) {
                    return i
                }
            }
            return (cumulativeDistances.size - 2).coerceAtLeast(0)
        }

        fun interpolatePointAtDistance(
            polyline: List<RoutePoint>,
            cumulativeDistances: DoubleArray,
            targetDistanceMeters: Double,
        ): RoutePoint {
            if (polyline.isEmpty()) return RoutePoint(0.0, 0.0)
            if (polyline.size == 1 || cumulativeDistances.size < 2) return polyline.first()

            val total = cumulativeDistances.last()
            val clamped = targetDistanceMeters.coerceIn(0.0, total)
            val segIdx = findSegmentIndexForDistance(cumulativeDistances, clamped)
            val startDist = cumulativeDistances[segIdx]
            val endDist = cumulativeDistances[segIdx + 1]
            val segLen = endDist - startDist
            val t = if (segLen <= 1e-6) 0.0 else ((clamped - startDist) / segLen).coerceIn(0.0, 1.0)
            val a = polyline[segIdx]
            val b = polyline[segIdx + 1]
            return RoutePoint(
                latitude = a.latitude + (b.latitude - a.latitude) * t,
                longitude = a.longitude + (b.longitude - a.longitude) * t,
            )
        }

        fun computeSegmentBearing(polyline: List<RoutePoint>, segmentIndex: Int): Float {
            if (polyline.size < 2) return 0f
            val safeIdx = segmentIndex.coerceIn(0, polyline.size - 2)
            return computeBearingDegrees(polyline[safeIdx], polyline[safeIdx + 1])
        }

        private fun splitGeometryAtProgress(
            polyline: List<RoutePoint>,
            segmentIndex: Int,
            splitPoint: RoutePoint,
        ): Pair<List<RoutePoint>, List<RoutePoint>> {
            if (polyline.size < 2) return Pair(polyline, polyline)
            val safeSeg = segmentIndex.coerceIn(0, polyline.size - 2)

            val travelled = ArrayList<RoutePoint>(safeSeg + 2)
            for (i in 0..safeSeg) {
                travelled.add(polyline[i])
            }
            travelled.add(splitPoint)

            val remaining = ArrayList<RoutePoint>(polyline.size - safeSeg)
            remaining.add(splitPoint)
            for (i in (safeSeg + 1) until polyline.size) {
                remaining.add(polyline[i])
            }
            return Pair(travelled, remaining)
        }

        fun haversineMeters(a: RoutePoint, b: RoutePoint): Double {
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val lat1 = Math.toRadians(a.latitude)
            val lat2 = Math.toRadians(b.latitude)
            val sinDLat = sin(dLat * 0.5)
            val sinDLon = sin(dLon * 0.5)
            val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon
            val c = 2.0 * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
            return EARTH_RADIUS_METERS * c
        }

        fun computeBearingDegrees(from: RoutePoint, to: RoutePoint): Float {
            if (from.latitude == to.latitude && from.longitude == to.longitude) return 0f
            val lat1 = Math.toRadians(from.latitude)
            val lat2 = Math.toRadians(to.latitude)
            val dLon = Math.toRadians(to.longitude - from.longitude)
            val y = sin(dLon) * cos(lat2)
            val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
            val deg = (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
            return deg.toFloat()
        }
    }
}
