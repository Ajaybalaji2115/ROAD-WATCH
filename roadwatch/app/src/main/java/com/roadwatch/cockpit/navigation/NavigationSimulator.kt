package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Indoor journey simulator that steps along the actual selected OSRM route geometry.
 *
 * Simulated coordinates are kept completely separate from real smartphone GPS readings
 * and are never transmitted over BLE in Phase 7.
 */
class NavigationSimulator(
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private var simulationJob: Job? = null
    private var polyline: List<RoutePoint> = emptyList()
    private var cumulativeDistances: DoubleArray = DoubleArray(0)
    private var totalDistanceMeters: Double = 0.0
    private var baseSpeedMetersPerSecond: Double = DEFAULT_BASE_SPEED_MPS
    private var distanceAlongRouteMeters: Double = 0.0

    var speed: SimulationSpeed = SimulationSpeed.X1
        private set
    var isRunning: Boolean = false
        private set
    var isPaused: Boolean = false
        private set

    fun start(
        route: DrivingRoute,
        initialSpeed: SimulationSpeed = SimulationSpeed.X1,
        onPositionUpdate: (SimulatedPosition) -> Unit,
        onSimulationCompleted: () -> Unit,
    ) {
        stop()
        if (route.geometry.size < 2) return

        polyline = route.geometry
        cumulativeDistances = RouteProgressTracker.computeCumulativeDistances(polyline)
        totalDistanceMeters = cumulativeDistances.lastOrNull() ?: 0.0
        baseSpeedMetersPerSecond = if (route.durationSeconds > 1.0 && totalDistanceMeters > 10.0) {
            (totalDistanceMeters / route.durationSeconds).coerceIn(MIN_BASE_SPEED_MPS, MAX_BASE_SPEED_MPS)
        } else {
            DEFAULT_BASE_SPEED_MPS
        }

        distanceAlongRouteMeters = 0.0
        speed = initialSpeed
        isRunning = true
        isPaused = false

        emitCurrentPoint(onPositionUpdate)

        simulationJob = scope.launch {
            while (isRunning) {
                delay(TICK_INTERVAL_MS)
                if (!isRunning) break
                if (isPaused) continue

                val stepMeters = baseSpeedMetersPerSecond * speed.multiplier * (TICK_INTERVAL_MS / 1000.0)
                distanceAlongRouteMeters = (distanceAlongRouteMeters + stepMeters)
                    .coerceAtMost(totalDistanceMeters)

                emitCurrentPoint(onPositionUpdate)

                if (distanceAlongRouteMeters >= totalDistanceMeters) {
                    isRunning = false
                    isPaused = false
                    onSimulationCompleted()
                    break
                }
            }
        }
    }

    fun pause() {
        if (isRunning) {
            isPaused = true
        }
    }

    fun resume() {
        if (isRunning) {
            isPaused = false
        }
    }

    fun setSpeed(newSpeed: SimulationSpeed) {
        speed = newSpeed
    }

    fun stop() {
        simulationJob?.cancel()
        simulationJob = null
        isRunning = false
        isPaused = false
        distanceAlongRouteMeters = 0.0
    }

    private fun emitCurrentPoint(onPositionUpdate: (SimulatedPosition) -> Unit) {
        if (polyline.size < 2) return
        val point = RouteProgressTracker.interpolatePointAtDistance(
            polyline = polyline,
            cumulativeDistances = cumulativeDistances,
            targetDistanceMeters = distanceAlongRouteMeters,
        )
        val segIdx = RouteProgressTracker.findSegmentIndexForDistance(
            cumulativeDistances = cumulativeDistances,
            targetDistanceMeters = distanceAlongRouteMeters,
        )
        val bearing = RouteProgressTracker.computeSegmentBearing(polyline, segIdx)
        onPositionUpdate(
            SimulatedPosition(
                latitude = point.latitude,
                longitude = point.longitude,
                bearingDegrees = bearing,
                distanceAlongRouteMeters = distanceAlongRouteMeters,
                timestampMillis = clock(),
            ),
        )
    }

    companion object {
        private const val TICK_INTERVAL_MS = 500L
        private const val DEFAULT_BASE_SPEED_MPS = 12.0
        private const val MIN_BASE_SPEED_MPS = 8.0
        private const val MAX_BASE_SPEED_MPS = 22.0
    }
}
