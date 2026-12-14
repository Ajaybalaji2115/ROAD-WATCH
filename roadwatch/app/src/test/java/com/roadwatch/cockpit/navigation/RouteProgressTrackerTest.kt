package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteProgressTrackerTest {

    private fun buildLShapedRoute(): DrivingRoute {
        // Start at (13.0000, 80.0000), go ~1000m north to (13.0090, 80.0000),
        // then turn right and go ~1000m east to (13.0090, 80.0092).
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0090, 80.0000)
        val p2 = RoutePoint(13.0090, 80.0092)
        val leg1 = RouteProgressTracker.haversineMeters(p0, p1)
        val leg2 = RouteProgressTracker.haversineMeters(p1, p2)
        val total = leg1 + leg2

        val steps = listOf(
            RouteManeuverStep(
                stepIndex = 0,
                maneuverType = ManeuverType.DEPART,
                rawManeuverType = "depart",
                rawModifier = "straight",
                turnDirection = TurnDirection.DEPART,
                instructionText = "Head north on First Ave",
                streetName = "First Ave",
                coordinate = p0,
                distanceMeters = leg1,
                durationSeconds = 100.0,
                stepGeometry = listOf(p0, p1),
            ),
            RouteManeuverStep(
                stepIndex = 1,
                maneuverType = ManeuverType.TURN,
                rawManeuverType = "turn",
                rawModifier = "right",
                turnDirection = TurnDirection.RIGHT,
                instructionText = "Turn right onto Second St",
                streetName = "Second St",
                coordinate = p1,
                distanceMeters = leg2,
                durationSeconds = 100.0,
                stepGeometry = listOf(p1, p2),
            ),
            RouteManeuverStep(
                stepIndex = 2,
                maneuverType = ManeuverType.ARRIVE,
                rawManeuverType = "arrive",
                rawModifier = null,
                turnDirection = TurnDirection.ARRIVE,
                instructionText = "Arrive at destination",
                streetName = "Second St",
                coordinate = p2,
                distanceMeters = 0.0,
                durationSeconds = 0.0,
                stepGeometry = listOf(p2),
            ),
        )

        return DrivingRoute(
            id = "test_l_route",
            index = 0,
            label = "Route 1",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1, p2),
            distanceMeters = total,
            durationSeconds = 200.0,
            steps = steps,
        )
    }

    @Test
    fun evaluate_calculatesRouteDistanceAlongGeometryRatherThanStraightLine() {
        val route = buildLShapedRoute()
        val tracker = RouteProgressTracker(route)

        // Position at start (13.0000, 80.0000)
        val startEval = tracker.evaluate(13.0000, 80.0000, accuracyMeters = 8f)
        val straightLineToDest = RouteProgressTracker.haversineMeters(
            RoutePoint(13.0000, 80.0000),
            RoutePoint(13.0090, 80.0092),
        )

        // L-shaped route distance (~2000m) must be significantly greater than diagonal (~1414m)
        assertTrue(startEval.remainingRouteDistanceMeters > straightLineToDest + 400.0)
        assertEquals(1, startEval.upcomingStepIndex)
        assertEquals(TurnDirection.RIGHT, startEval.upcomingStep?.turnDirection)
        assertTrue(startEval.distanceToNextManeuverMeters > 900.0)
    }

    @Test
    fun evaluate_advancesManeuverAfterPassingTurnAndDetectsArrival() {
        val route = buildLShapedRoute()
        val tracker = RouteProgressTracker(route)

        // Move halfway up leg 1 (~500m in ~25s)
        val midLeg1 = tracker.evaluate(13.0045, 80.0000, accuracyMeters = 8f, elapsedSecondsSinceLastUpdate = 25.0)
        assertEquals(1, midLeg1.upcomingStepIndex)
        assertFalse(midLeg1.maneuverAdvanced)
        assertFalse(midLeg1.hasArrived)
        assertTrue(midLeg1.distanceToNextManeuverMeters in 450.0..550.0)

        // Move 30m past the turn onto leg 2 (~530m further in ~25s)
        val pastTurn = tracker.evaluate(13.0090, 80.0003, accuracyMeters = 8f, elapsedSecondsSinceLastUpdate = 25.0)
        assertTrue(pastTurn.maneuverAdvanced)
        assertEquals(2, pastTurn.upcomingStepIndex)
        assertEquals(ManeuverType.ARRIVE, pastTurn.upcomingStep?.maneuverType)
        assertFalse(pastTurn.hasArrived)

        // Arrive within 10m of destination (~970m further in ~45s)
        val atDest = tracker.evaluate(13.0090, 80.00915, accuracyMeters = 8f, elapsedSecondsSinceLastUpdate = 45.0)
        assertTrue(atDest.hasArrived)
        assertEquals(0.0, atDest.remainingRouteDistanceMeters, 0.01)
        assertEquals(0.0, atDest.remainingDurationSeconds, 0.01)
    }

    @Test
    fun evaluate_rejectsPoorAccuracyGpsDriftFromAdvancingOrOffRoute() {
        val route = buildLShapedRoute()
        val tracker = RouteProgressTracker(route)

        // Establish initial lock near start
        val lock = tracker.evaluate(13.0010, 80.0000, accuracyMeters = 8f)
        assertTrue(lock.isOnRoute)
        assertEquals(1, lock.upcomingStepIndex)

        // Sudden noisy GPS jump far past the turn with 95m accuracy must NOT advance maneuver or flag off-route
        val noisy = tracker.evaluate(13.0095, 80.0050, accuracyMeters = 95f)
        assertTrue(noisy.isInaccurateForAdvancement)
        assertFalse(noisy.isSignificantOffRouteReading)
        assertEquals(1, noisy.upcomingStepIndex)
        assertEquals(lock.progressAlongRouteMeters, noisy.progressAlongRouteMeters, 0.01)
    }

    @Test
    fun evaluate_handlesRouteLoopsWithoutFalseArrivalAtStartOrBackwardJump() {
        // Loop route: starts at (13.000, 80.000), goes out 600m north, east 300m, south 600m, back to (13.000, 80.000)
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0054, 80.0000)
        val p2 = RoutePoint(13.0054, 80.0028)
        val p3 = RoutePoint(13.0000, 80.0028)
        val p4 = RoutePoint(13.0000, 80.0000) // returns to origin!
        val loopGeom = listOf(p0, p1, p2, p3, p4)
        val totalDist = RouteProgressTracker.computeCumulativeDistances(loopGeom).last()

        val loopRoute = DrivingRoute(
            id = "loop",
            index = 0,
            label = "Route 1",
            summaryTag = "Fastest",
            geometry = loopGeom,
            distanceMeters = totalDist,
            durationSeconds = 180.0,
            steps = listOf(
                RouteManeuverStep(
                    stepIndex = 0,
                    maneuverType = ManeuverType.DEPART,
                    rawManeuverType = "depart",
                    rawModifier = "straight",
                    turnDirection = TurnDirection.DEPART,
                    instructionText = "Depart",
                    streetName = "Loop Rd",
                    coordinate = p0,
                    distanceMeters = totalDist,
                    durationSeconds = 180.0,
                    stepGeometry = loopGeom,
                ),
                RouteManeuverStep(
                    stepIndex = 1,
                    maneuverType = ManeuverType.ARRIVE,
                    rawManeuverType = "arrive",
                    rawModifier = null,
                    turnDirection = TurnDirection.ARRIVE,
                    instructionText = "Arrive",
                    streetName = "Loop Rd",
                    coordinate = p4,
                    distanceMeters = 0.0,
                    durationSeconds = 0.0,
                    stepGeometry = listOf(p4),
                ),
            ),
        )

        val tracker = RouteProgressTracker(loopRoute)

        // At the very beginning of the loop (also geographically identical to destination p4!),
        // arrival MUST NOT trigger because progressFraction < 0.85!
        val atStart = tracker.evaluate(13.0000, 80.0000, accuracyMeters = 6f)
        assertFalse(atStart.hasArrived)
        assertTrue(atStart.remainingRouteDistanceMeters > 1000.0)

        // Progress to p1, p2, p3, then back to p4 -> now arrival MUST trigger
        tracker.evaluate(13.0030, 80.0000, accuracyMeters = 6f, elapsedSecondsSinceLastUpdate = 30.0)
        tracker.evaluate(13.0054, 80.0014, accuracyMeters = 6f, elapsedSecondsSinceLastUpdate = 30.0)
        tracker.evaluate(13.0020, 80.0028, accuracyMeters = 6f, elapsedSecondsSinceLastUpdate = 30.0)
        val nearEnd = tracker.evaluate(13.0000, 80.0001, accuracyMeters = 6f, elapsedSecondsSinceLastUpdate = 30.0)
        assertTrue(nearEnd.progressFraction >= 0.85f)
        assertTrue(nearEnd.hasArrived)
    }

    @Test
    fun evaluate_detectsSignificantOffRouteDeviation() {
        val route = buildLShapedRoute()
        val tracker = RouteProgressTracker(route)
        tracker.evaluate(13.0010, 80.0000, accuracyMeters = 8f)

        // 150m east of leg 1 (far outside ~45m threshold) with good 8m accuracy
        val offRoute = tracker.evaluate(13.0010, 80.0014, accuracyMeters = 8f)
        assertFalse(offRoute.isOnRoute)
        assertTrue(offRoute.isSignificantOffRouteReading)
        assertTrue(offRoute.crossTrackErrorMeters > 100.0)
    }
}
