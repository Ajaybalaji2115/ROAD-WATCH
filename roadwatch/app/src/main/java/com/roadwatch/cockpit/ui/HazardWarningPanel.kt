package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.hazard.HazardMonitoringAvailability
import com.roadwatch.cockpit.hazard.HazardNavigationUiState
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardWarningState
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitRed
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import java.util.Locale

private val WarningOrange = Color(0xFFFF8C00)
private val WarningOrangeBg = Color(0xFF23170A)
private val CriticalRedBg = Color(0xFF290E13)

@Composable
fun HazardWarningPanel(
    hazardNavState: HazardNavigationUiState,
    modifier: Modifier = Modifier,
) {
    val availability = hazardNavState.availability
    val warningState = hazardNavState.warningState
    val activeHazard = hazardNavState.activeHazard
    val distanceText = hazardNavState.formattedDistance

    val isPausedOrUnavailable = availability == HazardMonitoringAvailability.PAUSED_SIMULATION ||
        availability == HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST ||
        availability == HazardMonitoringAvailability.UNAVAILABLE_GPS_STALE_OR_WEAK ||
        availability == HazardMonitoringAvailability.UNAVAILABLE_REROUTING ||
        availability == HazardMonitoringAvailability.UNAVAILABLE_OFF_ROUTE

    val isCritical = !isPausedOrUnavailable && warningState == HazardWarningState.CRITICAL
    val isWarning = !isPausedOrUnavailable && warningState == HazardWarningState.WARNING
    val isPassed = !isPausedOrUnavailable && warningState == HazardWarningState.PASSED
    val isUpcoming = !isPausedOrUnavailable && warningState == HazardWarningState.UPCOMING

    val bgColor = when {
        isCritical -> CriticalRedBg
        isWarning -> WarningOrangeBg
        isPassed -> CockpitNavyElevated
        isPausedOrUnavailable -> CockpitNavySurface
        else -> CockpitNavySurface
    }
    val borderColor = when {
        isCritical -> CockpitRed
        isWarning -> WarningOrange
        isPassed -> CockpitCyan.copy(alpha = 0.8f)
        availability == HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST -> CockpitRed.copy(alpha = 0.65f)
        isPausedOrUnavailable -> CockpitAmber.copy(alpha = 0.65f)
        else -> CockpitBorder
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor, RoundedCornerShape(12.dp))
            .border(if (isCritical || isWarning) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                val badgeSeverity = when {
                    isCritical || isWarning || isUpcoming -> activeHazard?.severity ?: HazardSeverity.UNKNOWN
                    else -> HazardSeverity.UNKNOWN
                }
                if (activeHazard != null && (isCritical || isWarning || isUpcoming)) {
                    PotholeSymbolBadge(
                        severity = badgeSeverity,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    when {
                        isPausedOrUnavailable -> {
                            val title = when (availability) {
                                HazardMonitoringAvailability.PAUSED_SIMULATION ->
                                    "Hazard Proximity Paused"
                                HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST ->
                                    "Hazard Proximity Unavailable"
                                HazardMonitoringAvailability.UNAVAILABLE_GPS_STALE_OR_WEAK ->
                                    "Hazard Proximity Paused (GPS)"
                                HazardMonitoringAvailability.UNAVAILABLE_REROUTING,
                                HazardMonitoringAvailability.UNAVAILABLE_OFF_ROUTE,
                                -> "Hazard Monitoring Paused"
                                else -> "Hazard Monitoring Paused"
                            }
                            Text(
                                text = title,
                                color = if (availability == HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST) {
                                    CockpitRed
                                } else {
                                    CockpitAmber
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hazardNavState.availabilityMessage
                                    ?: "Waiting for reliable navigation progress.",
                                color = CockpitTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        isCritical && activeHazard != null -> {
                            Text(
                                text = "CAUTION! ROAD HAZARD NEARBY",
                                color = CockpitRed,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${activeHazard.type.displayLabel} • ${activeHazard.severity.displayLabel} severity",
                                color = CockpitTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        isWarning && activeHazard != null -> {
                            val warningTitle = when {
                                activeHazard.status == HazardStatus.CONFIRMED &&
                                    activeHazard.type == HazardType.POTHOLE -> "POTHOLE AHEAD"
                                activeHazard.status == HazardStatus.CONFIRMED ->
                                    "${activeHazard.type.displayLabel.uppercase(Locale.US)} AHEAD"
                                else -> "POSSIBLE ROAD HAZARD AHEAD"
                            }
                            Text(
                                text = warningTitle,
                                color = WarningOrange,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${activeHazard.severity.displayLabel} severity • Slow down safely.",
                                color = CockpitTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        isUpcoming && activeHazard != null -> {
                            Text(
                                text = "Upcoming Road Hazard",
                                color = CockpitTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${activeHazard.type.displayLabel} • ${activeHazard.severity.displayLabel} (${activeHazard.status.displayLabel})",
                                color = CockpitTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        isPassed -> {
                            Text(
                                text = "Hazard Passed",
                                color = CockpitCyan,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (hazardNavState.upcomingHazard != null) {
                                    "Warning cleared • Monitoring next hazard ahead"
                                } else {
                                    "Warning cleared"
                                },
                                color = CockpitTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        else -> {
                            Text(
                                text = "No upcoming recorded hazards",
                                color = CockpitTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (availability == HazardMonitoringAvailability.COMPLETED_ARRIVED) {
                                    "Destination reached • Based on recorded route data"
                                } else {
                                    "Based on available route records only"
                                },
                                color = CockpitTextMuted,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (!isPausedOrUnavailable && distanceText != null && (isCritical || isWarning || isUpcoming)) {
                Spacer(modifier = Modifier.width(8.dp))
                val pillColor = when {
                    isCritical -> CockpitRed
                    isWarning -> WarningOrange
                    else -> CockpitCyan
                }
                Surface(
                    color = pillColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, pillColor.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = distanceText,
                        color = pillColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Compact journey hazard statistics + DEMO HAZARDS safety pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CockpitNavy.copy(alpha = 0.75f), RoundedCornerShape(7.dp))
                .border(1.dp, CockpitBorder.copy(alpha = 0.7f), RoundedCornerShape(7.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Route Hazards: ${hazardNavState.totalRouteHazards}  •  Upcoming: ${hazardNavState.upcomingHazardsCount}  •  Passed: ${hazardNavState.passedHazardsCount}",
                color = CockpitTextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            val showDemoTag = hazardNavState.hasDemoHazards ||
                activeHazard?.source == HazardSource.DEMO
            if (showDemoTag) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = CockpitAmber.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.65f)),
                ) {
                    Text(
                        text = "DEMO HAZARDS",
                        color = CockpitAmber,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                    )
                }
            }
        }
    }
}
