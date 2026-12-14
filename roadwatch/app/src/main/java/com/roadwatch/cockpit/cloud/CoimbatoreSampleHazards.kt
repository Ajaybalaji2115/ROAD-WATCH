package com.roadwatch.cockpit.cloud

import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.RoadHazard
import org.json.JSONArray
import org.json.JSONObject

/**
 * Realistic sample pothole dataset along major Coimbatore corridors
 * (Avinashi Road, Sathy Road / Ganapathy, RS Puram, Trichy Road, Sungam, Ukkadam, Mettupalayam Road).
 *
 * Stored as [HazardSource.SENSOR] so potholes are visible and voice-alerted during both
 * Live GPS navigation and Simulated Journey testing, and exportable directly as AWS S3 JSON.
 */
object CoimbatoreSampleHazards {

    const val REGION_NAME = "Coimbatore, Tamil Nadu"
    const val DEFAULT_CENTER_LATITUDE = 11.0168
    const val DEFAULT_CENTER_LONGITUDE = 76.9674

    fun createDefaultHazards(baseTimestampMillis: Long = 1_765_450_000_000L): List<RoadHazard> = listOf(
        // Avinashi Road corridor (Gandhipuram -> Airport direct / shortest corridor)
        RoadHazard(
            id = "cbe_avinashi_lakshmi_mills",
            latitude = 11.013992,
            longitude = 76.979062,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 15 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 7,
        ),
        RoadHazard(
            id = "cbe_avinashi_nava_india",
            latitude = 11.017360,
            longitude = 76.990238,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 32 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 5,
        ),
        RoadHazard(
            id = "cbe_avinashi_peelamedu",
            latitude = 11.022661,
            longitude = 77.000240,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 48 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 9,
        ),
        RoadHazard(
            id = "cbe_avinashi_hopes",
            latitude = 11.025664,
            longitude = 77.015764,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.SUSPECTED,
            detectedAtMillis = baseTimestampMillis - 70 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 3,
        ),

        // Sathy Road / Ganapathy corridor (North alternative Gandhipuram -> Airport)
        RoadHazard(
            id = "cbe_sathy_ganapathy",
            latitude = 11.032987,
            longitude = 76.978056,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MINOR,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 95 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 2,
        ),

        // Central & West Coimbatore (RS Puram, Race Course, Sungam, Mettupalayam Rd)
        RoadHazard(
            id = "cbe_rspuram_db_road",
            latitude = 11.008349,
            longitude = 76.951030,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 110 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 4,
        ),
        RoadHazard(
            id = "cbe_sungam_bypass",
            latitude = 11.004362,
            longitude = 76.993155,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MINOR,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 135 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 2,
        ),

        // Trichy Road & South Coimbatore (Ramanathapuram, Singanallur, Ukkadam)
        RoadHazard(
            id = "cbe_trichy_ramanathapuram",
            latitude = 10.996953,
            longitude = 77.006714,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 150 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 6,
        ),
        RoadHazard(
            id = "cbe_trichy_singanallur",
            latitude = 10.998965,
            longitude = 77.027994,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.SUSPECTED,
            detectedAtMillis = baseTimestampMillis - 175 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 3,
        ),
        RoadHazard(
            id = "cbe_ukkadam_townhall",
            latitude = 10.990500,
            longitude = 76.961200,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = baseTimestampMillis - 210 * 60_000L,
            source = HazardSource.SENSOR,
            reportCount = 8,
        ),
    )

    fun toAwsS3JsonString(
        hazards: List<RoadHazard> = createDefaultHazards(),
        updatedAtMillis: Long = System.currentTimeMillis(),
    ): String {
        val array = JSONArray()
        for (hazard in hazards) {
            array.put(
                JSONObject().apply {
                    put("id", hazard.id)
                    put("latitude", hazard.latitude)
                    put("longitude", hazard.longitude)
                    put("type", hazard.type.name)
                    put("severity", hazard.severity.name)
                    put("status", hazard.status.name)
                    put("source", hazard.source.name)
                    put("detectedAtMillis", hazard.detectedAtMillis)
                    put("reportCount", hazard.reportCount)
                },
            )
        }
        return JSONObject().apply {
            put("region", REGION_NAME)
            put("updatedAtMillis", updatedAtMillis)
            put("hazards", array)
        }.toString(2)
    }
}
