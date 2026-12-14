package com.roadwatch.cockpit.hazard

enum class HazardType(val displayLabel: String) {
    POTHOLE("Pothole"),
    ROAD_DEPRESSION("Road Depression"),
    UNEVEN_SURFACE("Uneven Surface"),
    OTHER("Road Hazard"),
}

enum class HazardSeverity(
    val displayLabel: String,
    val sortPriority: Int,
) {
    MINOR("Minor", 1),
    MODERATE("Moderate", 2),
    SEVERE("Severe", 3),
    UNKNOWN("Unknown", 0),
}

enum class HazardStatus(val displayLabel: String) {
    SUSPECTED("Suspected"),
    CONFIRMED("Confirmed"),
    REPAIRED("Repaired"),
}

enum class HazardSource(val displayLabel: String) {
    DEMO("DEMO DATA"),
    MANUAL("Manual Report"),
    SENSOR("Vehicle Sensor"),
}

data class RoadHazard(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val type: HazardType = HazardType.POTHOLE,
    val severity: HazardSeverity = HazardSeverity.UNKNOWN,
    val status: HazardStatus = HazardStatus.SUSPECTED,
    val detectedAtMillis: Long,
    val source: HazardSource,
    val reportCount: Int = 1,
)

data class MatchedRouteHazard(
    val hazard: RoadHazard,
    val distanceAlongRouteMeters: Double,
    val crossTrackErrorMeters: Double,
)

enum class DemoHazardPreset {
    NONE,
    ROUTE_PERCENTAGES,
    SIMULATION_TEST_DISTANCES,
}

data class HazardUiState(
    val allHazards: List<RoadHazard> = emptyList(),
    val routeMatchedHazards: List<MatchedRouteHazard> = emptyList(),
    val isDemoDataActive: Boolean = false,
    val demoPreset: DemoHazardPreset = DemoHazardPreset.NONE,
    val demoRouteId: String? = null,
    val selectedHazard: RoadHazard? = null,
) {
    val activeHazardList: List<RoadHazard>
        get() = routeMatchedHazards.map { it.hazard }

    val matchedCount: Int
        get() = routeMatchedHazards.size
}
