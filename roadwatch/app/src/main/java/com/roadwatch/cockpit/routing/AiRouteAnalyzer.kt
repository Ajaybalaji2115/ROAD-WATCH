package com.roadwatch.cockpit.routing

import com.roadwatch.cockpit.hazard.HazardRouteMatcher
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.RoadHazard
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class RoutePossibilityRole(
    val shortLabel: String,
    val title: String,
) {
    MIN_POTHOLES("Min Potholes", "Minimum Potholes"),
    MIN_DISTANCE("Min Distance", "Minimal Distance"),
    AI_BEST("AI Best", "AI Best Choice"),
}

data class RouteHazardMetrics(
    val routeId: String,
    val potholeCount: Int,
    val minorCount: Int,
    val moderateCount: Int,
    val severeCount: Int,
    val unknownCount: Int,
    val weightedRiskScore: Double,
    val aiScoreOutOf100: Int,
    val assignedRoles: List<RoutePossibilityRole> = emptyList(),
)

data class RouteComparisonSummary(
    val metricsByRouteId: Map<String, RouteHazardMetrics> = emptyMap(),
    val minPotholesRouteIndex: Int = 0,
    val minDistanceRouteIndex: Int = 0,
    val aiRecommendedRouteIndex: Int = 0,
    val aiRecommendationHeadline: String = "",
    val aiRecommendationExplanation: String = "",
)

/**
 * On-device AI Multi-Criteria Decision Analysis (MCDA) model that evaluates candidate driving
 * routes using AWS S3 / sensor pothole overlays along with route distance and duration.
 *
 * Identifies:
 * 1. Minimum Potholes route (lowest severity-weighted pothole risk)
 * 2. Minimal Distance route (shortest driving distance)
 * 3. AI Best Choice (optimal trade-off between pothole safety, distance, and travel time)
 */
object AiRouteAnalyzer {

    private const val WEIGHT_SAFETY = 0.55
    private const val WEIGHT_DISTANCE = 0.25
    private const val WEIGHT_DURATION = 0.20

    fun analyze(
        routes: List<DrivingRoute>,
        hazards: List<RoadHazard>,
        includeDemoHazards: Boolean = true,
    ): RouteComparisonSummary {
        if (routes.isEmpty()) return RouteComparisonSummary()

        val rawMetrics = routes.map { route ->
            val matched = HazardRouteMatcher.matchHazardsToRoute(
                route = route,
                hazards = hazards,
                includeDemoHazards = includeDemoHazards,
            )
            var minor = 0
            var moderate = 0
            var severe = 0
            var unknown = 0
            for (item in matched) {
                when (item.hazard.severity) {
                    HazardSeverity.MINOR -> minor++
                    HazardSeverity.MODERATE -> moderate++
                    HazardSeverity.SEVERE -> severe++
                    HazardSeverity.UNKNOWN -> unknown++
                }
            }
            val riskScore = minor * 1.0 + moderate * 3.0 + severe * 6.0 + unknown * 2.0
            RawRouteStats(
                route = route,
                potholeCount = matched.size,
                minorCount = minor,
                moderateCount = moderate,
                severeCount = severe,
                unknownCount = unknown,
                weightedRisk = riskScore,
            )
        }

        val minDist = rawMetrics.minOf { it.route.distanceMeters }
        val maxDist = rawMetrics.maxOf { it.route.distanceMeters }
        val distSpan = max(1.0, maxDist - minDist)

        val minDur = rawMetrics.minOf { it.route.durationSeconds }
        val maxDur = rawMetrics.maxOf { it.route.durationSeconds }
        val durSpan = max(1.0, maxDur - minDur)

        val minRisk = rawMetrics.minOf { it.weightedRisk }
        val maxRisk = rawMetrics.maxOf { it.weightedRisk }
        val riskSpan = max(1.0, maxRisk - minRisk)

        val scored = rawMetrics.map { stats ->
            val distNorm = if (maxDist - minDist < 1.0) 0.0 else (stats.route.distanceMeters - minDist) / distSpan
            val durNorm = if (maxDur - minDur < 1.0) 0.0 else (stats.route.durationSeconds - minDur) / durSpan
            val riskNorm = if (maxRisk - minRisk < 0.01) 0.0 else (stats.weightedRisk - minRisk) / riskSpan

            // Combined cost [0..1] + absolute severe-pothole penalty
            val combinedCost = (WEIGHT_SAFETY * riskNorm) +
                (WEIGHT_DISTANCE * distNorm) +
                (WEIGHT_DURATION * durNorm)
            val absolutePenalty = (stats.severeCount * 0.06) + (stats.moderateCount * 0.02)
            val rawScore = ((1.0 - (combinedCost * 0.75 + absolutePenalty.coerceAtMost(0.25))) * 100.0)
                .roundToInt()
                .coerceIn(35, 99)

            stats.copy(aiScore = rawScore)
        }

        val minPotholeIdx = scored.indices.minWith(
            compareBy<Int>(
                { scored[it].weightedRisk },
                { scored[it].potholeCount },
                { scored[it].route.distanceMeters },
            ),
        )

        val minDistanceIdx = scored.indices.minWith(
            compareBy<Int>(
                { scored[it].route.distanceMeters },
                { scored[it].weightedRisk },
                { scored[it].route.durationSeconds },
            ),
        )

        val aiBestIdx = scored.indices.maxWith(
            compareBy<Int>(
                { scored[it].aiScore },
                { -scored[it].weightedRisk },
                { -scored[it].route.distanceMeters },
            ),
        )

        val rolesByIndex = scored.indices.associateWith { idx ->
            buildList {
                if (idx == minPotholeIdx) add(RoutePossibilityRole.MIN_POTHOLES)
                if (idx == minDistanceIdx) add(RoutePossibilityRole.MIN_DISTANCE)
                if (idx == aiBestIdx) add(RoutePossibilityRole.AI_BEST)
            }
        }

        val metricsMap = scored.mapIndexed { idx, s ->
            s.route.id to RouteHazardMetrics(
                routeId = s.route.id,
                potholeCount = s.potholeCount,
                minorCount = s.minorCount,
                moderateCount = s.moderateCount,
                severeCount = s.severeCount,
                unknownCount = s.unknownCount,
                weightedRiskScore = s.weightedRisk,
                aiScoreOutOf100 = s.aiScore,
                assignedRoles = rolesByIndex[idx].orEmpty(),
            )
        }.toMap()

        val bestStats = scored[aiBestIdx]
        val minDistStats = scored[minDistanceIdx]
        val minPotholeStats = scored[minPotholeIdx]

        val headline = "AI Recommendation: ${bestStats.route.label} (${bestStats.aiScore}/100)"
        val explanation = buildExplanation(
            bestStats = bestStats,
            minDistStats = minDistStats,
            minPotholeStats = minPotholeStats,
            aiBestIdx = aiBestIdx,
            minDistanceIdx = minDistanceIdx,
            minPotholeIdx = minPotholeIdx,
        )

        return RouteComparisonSummary(
            metricsByRouteId = metricsMap,
            minPotholesRouteIndex = minPotholeIdx,
            minDistanceRouteIndex = minDistanceIdx,
            aiRecommendedRouteIndex = aiBestIdx,
            aiRecommendationHeadline = headline,
            aiRecommendationExplanation = explanation,
        )
    }

    private fun buildExplanation(
        bestStats: RawRouteStats,
        minDistStats: RawRouteStats,
        minPotholeStats: RawRouteStats,
        aiBestIdx: Int,
        minDistanceIdx: Int,
        minPotholeIdx: Int,
    ): String {
        val distText = RouteFormatting.formatDistanceKm(bestStats.route.distanceMeters)
        val durText = RouteFormatting.formatDuration(bestStats.route.durationSeconds)
        val potholeWord = if (bestStats.potholeCount == 1) "pothole" else "potholes"

        return when {
            bestStats.potholeCount == 0 && aiBestIdx == minDistanceIdx ->
                "Clean road with 0 potholes detected and shortest distance ($distText • $durText)."

            aiBestIdx == minPotholeIdx && aiBestIdx == minDistanceIdx ->
                "Wins both safety & distance ($distText, ${bestStats.potholeCount} $potholeWord)."

            aiBestIdx == minPotholeIdx -> {
                val extraKm = max(0.0, bestStats.route.distanceMeters - minDistStats.route.distanceMeters) / 1000.0
                val avoided = max(0, minDistStats.potholeCount - bestStats.potholeCount)
                if (avoided > 0) {
                    String.format(
                        Locale.US,
                        "Safest choice: avoids %d %s vs shortest route for +%.1f km (%s • %s).",
                        avoided,
                        if (avoided == 1) "pothole" else "potholes",
                        extraKm,
                        distText,
                        durText,
                    )
                } else {
                    "Lowest road risk (${bestStats.potholeCount} $potholeWord) with balanced distance ($distText • $durText)."
                }
            }

            aiBestIdx == minDistanceIdx -> {
                val extraDetourKm = abs(minPotholeStats.route.distanceMeters - bestStats.route.distanceMeters) / 1000.0
                String.format(
                    Locale.US,
                    "Shortest path (%s, %d %s); avoids a %.1f km detour while keeping risk low.",
                    distText,
                    bestStats.potholeCount,
                    potholeWord,
                    extraDetourKm,
                )
            }

            else -> {
                val extraKm = max(0.0, bestStats.route.distanceMeters - minDistStats.route.distanceMeters) / 1000.0
                val avoided = max(0, minDistStats.potholeCount - bestStats.potholeCount)
                String.format(
                    Locale.US,
                    "Best balance: %d %s (%s • %s), avoids %d hazards vs shortest (+%.1f km).",
                    bestStats.potholeCount,
                    potholeWord,
                    distText,
                    durText,
                    avoided,
                    extraKm,
                )
            }
        }
    }

    private data class RawRouteStats(
        val route: DrivingRoute,
        val potholeCount: Int,
        val minorCount: Int,
        val moderateCount: Int,
        val severeCount: Int,
        val unknownCount: Int,
        val weightedRisk: Double,
        val aiScore: Int = 0,
    )
}
