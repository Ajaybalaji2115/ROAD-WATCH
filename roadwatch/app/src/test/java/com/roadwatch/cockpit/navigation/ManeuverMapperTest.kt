package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.TurnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManeuverMapperTest {

    private fun buildStep(
        maneuverType: ManeuverType,
        rawType: String,
        rawModifier: String?,
        turnDirection: TurnDirection,
        instructionText: String = "",
        streetName: String = "Anna Salai",
        roadRef: String? = null,
        exitNumber: Int? = null,
    ): RouteManeuverStep = RouteManeuverStep(
        stepIndex = 0,
        maneuverType = maneuverType,
        rawManeuverType = rawType,
        rawModifier = rawModifier,
        turnDirection = turnDirection,
        instructionText = instructionText,
        streetName = streetName,
        roadRef = roadRef,
        coordinate = RoutePoint(13.0604, 80.2496),
        distanceMeters = 400.0,
        durationSeconds = 40.0,
        stepGeometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0640, 80.2496)),
        exitNumber = exitNumber,
    )

    @Test
    fun map_supportsAllStandardTurnModifiersAndDirections() {
        val cases = listOf(
            Triple("straight", TurnDirection.STRAIGHT, ManeuverIconType.STRAIGHT),
            Triple("left", TurnDirection.LEFT, ManeuverIconType.LEFT),
            Triple("right", TurnDirection.RIGHT, ManeuverIconType.RIGHT),
            Triple("slight left", TurnDirection.SLIGHT_LEFT, ManeuverIconType.SLIGHT_LEFT),
            Triple("slight right", TurnDirection.SLIGHT_RIGHT, ManeuverIconType.SLIGHT_RIGHT),
            Triple("sharp left", TurnDirection.SHARP_LEFT, ManeuverIconType.SHARP_LEFT),
            Triple("sharp right", TurnDirection.SHARP_RIGHT, ManeuverIconType.SHARP_RIGHT),
            Triple("uturn", TurnDirection.U_TURN, ManeuverIconType.U_TURN),
        )

        for ((modifier, expectedDirection, expectedIcon) in cases) {
            val mapped = ManeuverMapper.map(
                buildStep(
                    maneuverType = ManeuverType.TURN,
                    rawType = "turn",
                    rawModifier = modifier,
                    turnDirection = expectedDirection,
                ),
            )
            assertEquals("Failed icon for $modifier", expectedIcon, mapped.iconType)
            assertEquals("Failed direction for $modifier", expectedDirection, mapped.turnDirection)
            assertFalse(mapped.isFallbackUnknown)
            assertTrue(mapped.instructionText.isNotBlank())
        }
    }

    @Test
    fun map_supportsRoundaboutWithExitNumberMergeForkDepartAndArrive() {
        val roundabout = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.ROUNDABOUT,
                rawType = "roundabout",
                rawModifier = "right",
                turnDirection = TurnDirection.ROUNDABOUT,
                streetName = "EVR Periyar Salai",
                exitNumber = 3,
            ),
        )
        assertEquals(ManeuverIconType.ROUNDABOUT, roundabout.iconType)
        assertEquals(3, roundabout.exitNumber)
        assertTrue(roundabout.directionTitle.contains("Exit 3"))
        assertTrue(roundabout.instructionText.contains("3rd exit"))

        val mergeLeft = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.MERGE,
                rawType = "merge",
                rawModifier = "left",
                turnDirection = TurnDirection.SLIGHT_LEFT,
                streetName = "NH48",
            ),
        )
        assertEquals(ManeuverIconType.MERGE_LEFT, mergeLeft.iconType)

        val forkRight = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.FORK,
                rawType = "fork",
                rawModifier = "right",
                turnDirection = TurnDirection.SLIGHT_RIGHT,
            ),
        )
        assertEquals(ManeuverIconType.FORK_RIGHT, forkRight.iconType)

        val depart = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.DEPART,
                rawType = "depart",
                rawModifier = "straight",
                turnDirection = TurnDirection.DEPART,
                instructionText = "Head north on Anna Salai",
            ),
        )
        assertEquals(ManeuverIconType.DEPART, depart.iconType)

        val arrive = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.ARRIVE,
                rawType = "arrive",
                rawModifier = "right",
                turnDirection = TurnDirection.ARRIVE,
                instructionText = "Arrive at destination on your right",
            ),
        )
        assertEquals(ManeuverIconType.ARRIVE, arrive.iconType)
    }

    @Test
    fun map_unknownManeuverUsesSafeFallbackWithoutInventingTurn() {
        val unknown = ManeuverMapper.map(
            buildStep(
                maneuverType = ManeuverType.UNKNOWN,
                rawType = "mystery_maneuver",
                rawModifier = "diagonal_flip",
                turnDirection = TurnDirection.UNKNOWN,
                instructionText = "",
                streetName = "",
            ),
        )
        assertEquals(ManeuverIconType.UNKNOWN, unknown.iconType)
        assertEquals(TurnDirection.UNKNOWN, unknown.turnDirection)
        assertTrue(unknown.isFallbackUnknown)
        assertEquals("Follow Route", unknown.directionTitle)
        assertEquals("Continue along route", unknown.instructionText)
        assertNull(unknown.roadName)
    }
}
