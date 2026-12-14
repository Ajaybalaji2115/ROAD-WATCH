package com.roadwatch.cockpit.navigation

import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.search.Destination

data class NavigationUiState(
    val status: NavigationStatus = NavigationStatus.IDLE,
    val mode: NavigationMode = NavigationMode.LIVE,
    val activeRoute: DrivingRoute? = null,
    val destination: Destination? = null,
    val gpsHealth: GpsNavigationHealth = GpsNavigationHealth.UNAVAILABLE,
    val gpsStatusText: String = "Waiting for GPS",
    val areInstructionsReliable: Boolean = true,
    val statusBannerMessage: String? = null,
    val upcomingManeuver: MappedManeuver? = null,
    val nextManeuverCoordinate: RoutePoint? = null,
    val currentRoadName: String? = null,
    val distanceToNextManeuverMeters: Double = 0.0,
    val remainingRouteDistanceMeters: Double = 0.0,
    val remainingDurationSeconds: Double = 0.0,
    val etaMillis: Long = 0L,
    val progressFraction: Float = 0f,
    val progressAlongRouteMeters: Double = 0.0,
    val totalRouteGeometryMeters: Double = 0.0,
    val isOnRoute: Boolean = true,
    val travelledGeometry: List<RoutePoint> = emptyList(),
    val remainingGeometry: List<RoutePoint> = emptyList(),
    val simulatedPosition: SimulatedPosition? = null,
    val simulationSpeed: SimulationSpeed = SimulationSpeed.X1,
    val isSimulationPaused: Boolean = false,
    val liveMarker: NavigationMapMarker? = null,
    val isAutoFollowEnabled: Boolean = true,
    val isRerouting: Boolean = false,
    val rerouteAttemptCount: Int = 0,
    val lastUpdatedMillis: Long = 0L,
    val phase8Snapshot: NavigationInstructionSnapshot = NavigationInstructionSnapshot(),
) {
    val isActive: Boolean
        get() = status != NavigationStatus.IDLE
}
