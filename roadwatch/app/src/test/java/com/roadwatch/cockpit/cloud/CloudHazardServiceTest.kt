package com.roadwatch.cockpit.cloud

import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudHazardServiceTest {

    private val service = CloudHazardService()

    @Test
    fun parseHazardsJson_parsesCoimbatoreExportedAwsJson() {
        val rawJson = CoimbatoreSampleHazards.toAwsS3JsonString(updatedAtMillis = 1_765_450_000_000L)
        val parsed = service.parseHazardsJson(rawJson)

        assertEquals(10, parsed.hazards.size)
        assertEquals(1_765_450_000_000L, parsed.updatedAtMillis)
        val first = parsed.hazards.first()
        assertEquals("cbe_avinashi_lakshmi_mills", first.id)
        assertEquals(HazardSeverity.SEVERE, first.severity)
        assertEquals(HazardStatus.CONFIRMED, first.status)
        assertEquals(HazardSource.SENSOR, first.source)
    }

    @Test
    fun parseHazardsJson_supportsRootArrayAndAliases() {
        val rootArrayJson = """
            [
              {
                "id": "aws_cbe_1",
                "lat": 11.0168,
                "lon": 76.9674,
                "severity": "HIGH",
                "status": "CONFIRMED",
                "reportCount": 5
              }
            ]
        """.trimIndent()

        val parsed = service.parseHazardsJson(rootArrayJson)
        assertEquals(1, parsed.hazards.size)
        assertEquals("aws_cbe_1", parsed.hazards.first().id)
        assertEquals(HazardSeverity.SEVERE, parsed.hazards.first().severity)
        assertTrue(parsed.hazards.first().reportCount == 5)
    }
}
