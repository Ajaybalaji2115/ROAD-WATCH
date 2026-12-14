package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.routing.DrivingRoute
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction for road hazard storage and route-based querying.
 * Can later be backed by the project shop's database or REST API without changing UI code.
 */
interface HazardRepository {
    val uiState: StateFlow<HazardUiState>

    fun setActiveRoute(route: DrivingRoute?)

    fun loadDemoHazardsForRoute(route: DrivingRoute)

    fun loadSimulationProximityTestHazardsForRoute(route: DrivingRoute): Boolean

    fun clearDemoHazards()

    fun selectHazard(hazard: RoadHazard?)

    fun selectHazardById(hazardId: String)

    fun hazardsForNavigationMode(isSimulated: Boolean): List<RoadHazard>

    fun release()
}
