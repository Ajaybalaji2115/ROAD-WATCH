package com.roadwatch.cockpit.routing

import com.roadwatch.cockpit.search.Destination

enum class RouteStatus {
    IDLE,
    LOADING,
    READY,
    ERROR,
}

data class RouteUiState(
    val status: RouteStatus = RouteStatus.IDLE,
    val routes: List<DrivingRoute> = emptyList(),
    val selectedRouteIndex: Int = 0,
    val origin: RouteOriginInfo? = null,
    val destination: Destination? = null,
    val calculatedAtMillis: Long? = null,
    val errorMessage: String? = null,
    val isStaleOriginWarning: Boolean = false,
    val isFromCache: Boolean = false,
    val hasLiveTraffic: Boolean = false,
    val comparisonSummary: RouteComparisonSummary = RouteComparisonSummary(),
) {
    val selectedRoute: DrivingRoute?
        get() = routes.getOrNull(selectedRouteIndex)
}
