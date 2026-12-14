package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.NavigationMode

enum class HazardMonitoringAvailability {
    IDLE,
    ACTIVE,
    PAUSED_SIMULATION,
    UNAVAILABLE_GPS_LOST,
    UNAVAILABLE_GPS_STALE_OR_WEAK,
    UNAVAILABLE_REROUTING,
    UNAVAILABLE_OFF_ROUTE,
    COMPLETED_ARRIVED,
}

data class HazardNavigationUiState(
    val isJourneyActive: Boolean = false,
    val mode: NavigationMode = NavigationMode.LIVE,
    val availability: HazardMonitoringAvailability = HazardMonitoringAvailability.IDLE,
    val availabilityMessage: String? = null,
    val warningState: HazardWarningState = HazardWarningState.NO_HAZARD,
    val activeHazard: RoadHazard? = null,
    val distanceToActiveHazardMeters: Double? = null,
    val formattedDistance: String? = null,
    val upcomingHazard: RoadHazard? = null,
    val distanceToUpcomingHazardMeters: Double? = null,
    val formattedUpcomingDistance: String? = null,
    val recentlyPassedHazard: RoadHazard? = null,
    val passedBannerExpiresAtMillis: Long = 0L,
    val totalRouteHazards: Int = 0,
    val upcomingHazardsCount: Int = 0,
    val passedHazardsCount: Int = 0,
    val passedHazardIds: Set<String> = emptySet(),
    val matchedRouteHazards: List<MatchedRouteHazard> = emptyList(),
    val hasDemoHazards: Boolean = false,
    val lastEvaluatedMillis: Long = 0L,
)
