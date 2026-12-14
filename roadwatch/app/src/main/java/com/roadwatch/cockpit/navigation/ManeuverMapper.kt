package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.TurnDirection
import java.util.Locale

/**
 * Maps OSRM maneuver types and modifiers into safe, human-readable cockpit guidance
 * and clear directional icon classifications. Unknown types fall back safely to
 * neutral route-following guidance rather than inventing an incorrect turn.
 */
object ManeuverMapper {

    fun map(step: RouteManeuverStep?): MappedManeuver {
        if (step == null) {
            return MappedManeuver(
                iconType = ManeuverIconType.UNKNOWN,
                maneuverType = ManeuverType.UNKNOWN,
                turnDirection = TurnDirection.UNKNOWN,
                directionTitle = "Follow Route",
                instructionText = "Continue along the highlighted route",
                roadName = null,
                exitNumber = null,
                isFallbackUnknown = true,
            )
        }

        val roadName = formatRoadName(step.streetName, step.roadRef)
        val normalizedModifier = step.rawModifier?.lowercase(Locale.US)?.trim()
        val exitNumber = step.exitNumber?.takeIf { it > 0 }

        return when (step.maneuverType) {
            ManeuverType.DEPART -> MappedManeuver(
                iconType = ManeuverIconType.DEPART,
                maneuverType = ManeuverType.DEPART,
                turnDirection = TurnDirection.DEPART,
                directionTitle = "Depart",
                instructionText = step.instructionText.ifBlank {
                    if (roadName != null) "Start on $roadName" else "Depart along route"
                },
                roadName = roadName,
            )

            ManeuverType.ARRIVE -> MappedManeuver(
                iconType = ManeuverIconType.ARRIVE,
                maneuverType = ManeuverType.ARRIVE,
                turnDirection = TurnDirection.ARRIVE,
                directionTitle = "Destination",
                instructionText = step.instructionText.ifBlank { "Arrive at destination" },
                roadName = roadName,
            )

            ManeuverType.ROUNDABOUT,
            ManeuverType.ROTARY,
            ManeuverType.EXIT_ROUNDABOUT,
            ManeuverType.EXIT_ROTARY,
            -> {
                val isRotary = step.maneuverType == ManeuverType.ROTARY ||
                    step.maneuverType == ManeuverType.EXIT_ROTARY
                val baseTitle = if (isRotary) "Rotary" else "Roundabout"
                val title = if (exitNumber != null) "$baseTitle • Exit $exitNumber" else baseTitle
                val fallbackInstruction = if (exitNumber != null) {
                    val onto = if (roadName != null) " onto $roadName" else ""
                    "Take the ${formatOrdinal(exitNumber)} exit at the ${baseTitle.lowercase(Locale.US)}$onto"
                } else {
                    if (roadName != null) "Navigate ${baseTitle.lowercase(Locale.US)} onto $roadName"
                    else "Navigate ${baseTitle.lowercase(Locale.US)}"
                }
                MappedManeuver(
                    iconType = ManeuverIconType.ROUNDABOUT,
                    maneuverType = step.maneuverType,
                    turnDirection = TurnDirection.ROUNDABOUT,
                    directionTitle = title,
                    instructionText = step.instructionText.ifBlank { fallbackInstruction },
                    roadName = roadName,
                    exitNumber = exitNumber,
                )
            }

            ManeuverType.FORK -> {
                val (icon, title, dir) = when (normalizedModifier) {
                    "left", "slight left", "sharp left" -> Triple(
                        ManeuverIconType.FORK_LEFT,
                        "Keep Left at Fork",
                        TurnDirection.SLIGHT_LEFT,
                    )
                    "right", "slight right", "sharp right" -> Triple(
                        ManeuverIconType.FORK_RIGHT,
                        "Keep Right at Fork",
                        TurnDirection.SLIGHT_RIGHT,
                    )
                    else -> Triple(
                        ManeuverIconType.STRAIGHT,
                        "Continue at Fork",
                        TurnDirection.STRAIGHT,
                    )
                }
                MappedManeuver(
                    iconType = icon,
                    maneuverType = ManeuverType.FORK,
                    turnDirection = dir,
                    directionTitle = title,
                    instructionText = step.instructionText.ifBlank {
                        if (roadName != null) "$title onto $roadName" else title
                    },
                    roadName = roadName,
                )
            }

            ManeuverType.MERGE -> {
                val (icon, title, dir) = when (normalizedModifier) {
                    "left", "slight left", "sharp left" -> Triple(
                        ManeuverIconType.MERGE_LEFT,
                        "Merge Left",
                        TurnDirection.SLIGHT_LEFT,
                    )
                    "right", "slight right", "sharp right" -> Triple(
                        ManeuverIconType.MERGE_RIGHT,
                        "Merge Right",
                        TurnDirection.SLIGHT_RIGHT,
                    )
                    else -> Triple(
                        ManeuverIconType.MERGE,
                        "Merge",
                        TurnDirection.STRAIGHT,
                    )
                }
                MappedManeuver(
                    iconType = icon,
                    maneuverType = ManeuverType.MERGE,
                    turnDirection = dir,
                    directionTitle = title,
                    instructionText = step.instructionText.ifBlank {
                        if (roadName != null) "$title onto $roadName" else title
                    },
                    roadName = roadName,
                )
            }

            ManeuverType.ON_RAMP,
            ManeuverType.OFF_RAMP,
            -> {
                val prefix = if (step.maneuverType == ManeuverType.OFF_RAMP) "Take Exit" else "Take Ramp"
                val (icon, title, dir) = when (normalizedModifier) {
                    "left", "slight left", "sharp left" -> Triple(
                        ManeuverIconType.RAMP_LEFT,
                        "$prefix Left",
                        TurnDirection.SLIGHT_LEFT,
                    )
                    "right", "slight right", "sharp right" -> Triple(
                        ManeuverIconType.RAMP_RIGHT,
                        "$prefix Right",
                        TurnDirection.SLIGHT_RIGHT,
                    )
                    else -> Triple(
                        ManeuverIconType.STRAIGHT,
                        prefix,
                        TurnDirection.STRAIGHT,
                    )
                }
                MappedManeuver(
                    iconType = icon,
                    maneuverType = step.maneuverType,
                    turnDirection = dir,
                    directionTitle = title,
                    instructionText = step.instructionText.ifBlank {
                        if (roadName != null) "$title onto $roadName" else title
                    },
                    roadName = roadName,
                )
            }

            ManeuverType.TURN,
            ManeuverType.END_OF_ROAD,
            ManeuverType.ROUNDABOUT_TURN,
            -> {
                val mappedTurn = mapDirectionalModifier(
                    normalizedModifier = normalizedModifier,
                    fallbackDirection = step.turnDirection,
                    roadName = roadName,
                    maneuverType = step.maneuverType,
                    rawInstruction = step.instructionText,
                )
                mappedTurn
            }

            ManeuverType.CONTINUE,
            ManeuverType.NEW_NAME,
            -> {
                if (normalizedModifier == null || normalizedModifier == "straight") {
                    MappedManeuver(
                        iconType = ManeuverIconType.STRAIGHT,
                        maneuverType = step.maneuverType,
                        turnDirection = TurnDirection.STRAIGHT,
                        directionTitle = "Continue Straight",
                        instructionText = step.instructionText.ifBlank {
                            if (roadName != null) "Continue straight onto $roadName" else "Continue straight"
                        },
                        roadName = roadName,
                    )
                } else {
                    mapDirectionalModifier(
                        normalizedModifier = normalizedModifier,
                        fallbackDirection = step.turnDirection,
                        roadName = roadName,
                        maneuverType = step.maneuverType,
                        rawInstruction = step.instructionText,
                    )
                }
            }

            ManeuverType.NOTIFICATION,
            ManeuverType.UNKNOWN,
            -> {
                when (normalizedModifier) {
                    "left", "right", "slight left", "slight right",
                    "sharp left", "sharp right", "uturn", "straight",
                    -> mapDirectionalModifier(
                        normalizedModifier = normalizedModifier,
                        fallbackDirection = step.turnDirection,
                        roadName = roadName,
                        maneuverType = step.maneuverType,
                        rawInstruction = step.instructionText,
                    )

                    else -> {
                        val safeInstruction = when {
                            roadName != null -> "Continue on $roadName"
                            else -> "Continue along route"
                        }
                        MappedManeuver(
                            iconType = ManeuverIconType.UNKNOWN,
                            maneuverType = ManeuverType.UNKNOWN,
                            turnDirection = TurnDirection.UNKNOWN,
                            directionTitle = "Follow Route",
                            instructionText = safeInstruction,
                            roadName = roadName,
                            isFallbackUnknown = true,
                        )
                    }
                }
            }
        }
    }

    private fun mapDirectionalModifier(
        normalizedModifier: String?,
        fallbackDirection: TurnDirection,
        roadName: String?,
        maneuverType: ManeuverType,
        rawInstruction: String,
    ): MappedManeuver {
        val onto = if (roadName != null) " onto $roadName" else ""
        return when (normalizedModifier) {
            "straight" -> MappedManeuver(
                iconType = ManeuverIconType.STRAIGHT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.STRAIGHT,
                directionTitle = "Continue Straight",
                instructionText = rawInstruction.ifBlank { "Continue straight$onto" },
                roadName = roadName,
            )
            "left" -> MappedManeuver(
                iconType = ManeuverIconType.LEFT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.LEFT,
                directionTitle = "Turn Left",
                instructionText = rawInstruction.ifBlank { "Turn left$onto" },
                roadName = roadName,
            )
            "right" -> MappedManeuver(
                iconType = ManeuverIconType.RIGHT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.RIGHT,
                directionTitle = "Turn Right",
                instructionText = rawInstruction.ifBlank { "Turn right$onto" },
                roadName = roadName,
            )
            "slight left" -> MappedManeuver(
                iconType = ManeuverIconType.SLIGHT_LEFT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.SLIGHT_LEFT,
                directionTitle = "Slight Left",
                instructionText = rawInstruction.ifBlank { "Bear slight left$onto" },
                roadName = roadName,
            )
            "slight right" -> MappedManeuver(
                iconType = ManeuverIconType.SLIGHT_RIGHT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.SLIGHT_RIGHT,
                directionTitle = "Slight Right",
                instructionText = rawInstruction.ifBlank { "Bear slight right$onto" },
                roadName = roadName,
            )
            "sharp left" -> MappedManeuver(
                iconType = ManeuverIconType.SHARP_LEFT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.SHARP_LEFT,
                directionTitle = "Sharp Left",
                instructionText = rawInstruction.ifBlank { "Turn sharp left$onto" },
                roadName = roadName,
            )
            "sharp right" -> MappedManeuver(
                iconType = ManeuverIconType.SHARP_RIGHT,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.SHARP_RIGHT,
                directionTitle = "Sharp Right",
                instructionText = rawInstruction.ifBlank { "Turn sharp right$onto" },
                roadName = roadName,
            )
            "uturn" -> MappedManeuver(
                iconType = ManeuverIconType.U_TURN,
                maneuverType = maneuverType,
                turnDirection = TurnDirection.U_TURN,
                directionTitle = "Make a U-turn",
                instructionText = rawInstruction.ifBlank { "Make a U-turn$onto" },
                roadName = roadName,
            )
            else -> MappedManeuver(
                iconType = ManeuverIconType.UNKNOWN,
                maneuverType = maneuverType,
                turnDirection = if (fallbackDirection == TurnDirection.UNKNOWN) {
                    TurnDirection.UNKNOWN
                } else {
                    TurnDirection.UNKNOWN
                },
                directionTitle = "Follow Route",
                instructionText = if (roadName != null) {
                    "Continue on $roadName"
                } else {
                    "Continue along route"
                },
                roadName = roadName,
                isFallbackUnknown = true,
            )
        }
    }

    private fun formatRoadName(streetName: String, roadRef: String?): String? {
        val cleanStreet = streetName.trim()
        val cleanRef = roadRef?.trim()?.takeIf { it.isNotBlank() }
        return when {
            cleanStreet.isNotBlank() && cleanRef != null && !cleanStreet.contains(cleanRef) ->
                "$cleanStreet ($cleanRef)"
            cleanStreet.isNotBlank() -> cleanStreet
            cleanRef != null -> cleanRef
            else -> null
        }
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
}
