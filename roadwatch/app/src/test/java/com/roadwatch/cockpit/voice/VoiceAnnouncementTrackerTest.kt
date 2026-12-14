package com.roadwatch.cockpit.voice

import com.roadwatch.cockpit.hazard.HazardMonitoringAvailability
import com.roadwatch.cockpit.hazard.HazardNavigationUiState
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardWarningState
import com.roadwatch.cockpit.hazard.MatchedRouteHazard
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.navigation.NavigationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAnnouncementTrackerTest {

    private fun makeHazard(
        id: String = "h1",
        type: HazardType = HazardType.POTHOLE,
        status: HazardStatus = HazardStatus.CONFIRMED,
        source: HazardSource = HazardSource.SENSOR,
    ): RoadHazard = RoadHazard(
        id = id,
        latitude = 11.0168,
        longitude = 76.9674,
        type = type,
        severity = HazardSeverity.MODERATE,
        status = status,
        detectedAtMillis = 1_760_000_000_000L,
        source = source,
        reportCount = 3,
    )

    private fun makeState(
        hazard: RoadHazard? = makeHazard(),
        warningState: HazardWarningState = HazardWarningState.CRITICAL,
        distanceMeters: Double? = 48.0,
        mode: NavigationMode = NavigationMode.LIVE,
        availability: HazardMonitoringAvailability = HazardMonitoringAvailability.ACTIVE,
        isJourneyActive: Boolean = true,
        passedIds: Set<String> = emptySet(),
        matchedIds: List<String> = listOfNotNull(hazard?.id),
    ): HazardNavigationUiState = HazardNavigationUiState(
        isJourneyActive = isJourneyActive,
        mode = mode,
        availability = availability,
        warningState = warningState,
        activeHazard = hazard,
        distanceToActiveHazardMeters = distanceMeters,
        passedHazardIds = passedIds,
        matchedRouteHazards = matchedIds.map { id ->
            MatchedRouteHazard(
                hazard = makeHazard(id = id),
                distanceAlongRouteMeters = 500.0,
                crossTrackErrorMeters = 0.0,
            )
        },
    )

    @Test
    fun warningOnlyTriggersAtFiftyMetersBeforePothole() {
        val tracker = VoiceAnnouncementTracker()
        val hazard = makeHazard(id = "h_50m")

        // Outside 50 m (UPCOMING or WARNING at 180m / 60m) must stay silent
        assertNull(
            tracker.evaluate(
                makeState(hazard = hazard, warningState = HazardWarningState.UPCOMING, distanceMeters = 320.0),
                isVoiceEnabled = true,
            ).utteranceText,
        )
        assertNull(
            tracker.evaluate(
                makeState(hazard = hazard, warningState = HazardWarningState.WARNING, distanceMeters = 180.0),
                isVoiceEnabled = true,
            ).utteranceText,
        )
        assertFalse(tracker.hasAnnounced("h_50m"))

        // Entering <= 50 m speaks the pothole warning
        val decision50m = tracker.evaluate(
            makeState(hazard = hazard, warningState = HazardWarningState.CRITICAL, distanceMeters = 48.0),
            isVoiceEnabled = true,
        )
        assertEquals(AnnouncementStage.CRITICAL_PROXIMITY, decision50m.stage)
        assertEquals("Caution! Pothole ahead in 50 metres. Slow down safely.", decision50m.utteranceText)
        assertTrue(tracker.hasAnnounced("h_50m"))
    }

    @Test
    fun formatsConfirmedSuspectedOtherTypesAndDemoNotice() {
        val suspectedDecision = VoiceAnnouncementTracker().evaluate(
            hazardNavState = makeState(
                hazard = makeHazard(id = "h_suspected", type = HazardType.POTHOLE, status = HazardStatus.SUSPECTED),
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 42.0,
            ),
            isVoiceEnabled = true,
        )
        assertEquals(
            "Caution! Possible road hazard ahead in 40 metres. Slow down safely.",
            suspectedDecision.utteranceText,
        )

        val otherTypeDecision = VoiceAnnouncementTracker().evaluate(
            hazardNavState = makeState(
                hazard = makeHazard(id = "h_dep", type = HazardType.ROAD_DEPRESSION, status = HazardStatus.CONFIRMED),
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 28.0,
            ),
            isVoiceEnabled = true,
        )
        assertEquals(
            "Caution! Road Depression ahead in 30 metres. Slow down safely.",
            otherTypeDecision.utteranceText,
        )

        val simDemo = VoiceAnnouncementTracker().evaluate(
            hazardNavState = makeState(
                hazard = makeHazard(id = "h_demo", status = HazardStatus.SUSPECTED, source = HazardSource.DEMO),
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 35.0,
                mode = NavigationMode.SIMULATED,
            ),
            isVoiceEnabled = true,
        )
        assertEquals(
            "Caution! Possible road hazard ahead in 40 metres. Slow down safely. Demo warning.",
            simDemo.utteranceText,
        )
    }

    @Test
    fun duplicatePrevention_speaksAtMostOncePerHazardPerJourney() {
        val tracker = VoiceAnnouncementTracker()
        val hazard = makeHazard(id = "h1")

        // Entering <=50m speaks once
        val firstCritical = tracker.evaluate(
            makeState(hazard = hazard, warningState = HazardWarningState.CRITICAL, distanceMeters = 48.0),
            isVoiceEnabled = true,
        )
        assertNotNull(firstCritical.utteranceText)

        // Repeated ticks inside <=50m never repeat
        listOf(40.0, 25.0, 10.0).forEach { dist ->
            val repeatCritical = tracker.evaluate(
                makeState(hazard = hazard, warningState = HazardWarningState.CRITICAL, distanceMeters = dist),
                isVoiceEnabled = true,
            )
            assertNull(repeatCritical.utteranceText)
        }

        // New journey resets tracking cleanly
        tracker.resetJourney()
        val nextJourneyWarning = tracker.evaluate(
            makeState(hazard = hazard, warningState = HazardWarningState.CRITICAL, distanceMeters = 47.0),
            isVoiceEnabled = true,
        )
        assertNotNull(nextJourneyWarning.utteranceText)
    }

    @Test
    fun passedHazardAndUnavailabilityStopOutdatedSpeech() {
        val tracker = VoiceAnnouncementTracker()
        val hazard = makeHazard(id = "h1")

        assertNotNull(
            tracker.evaluate(
                makeState(hazard = hazard, warningState = HazardWarningState.CRITICAL, distanceMeters = 45.0),
                isVoiceEnabled = true,
            ).utteranceText,
        )

        // Passing hazard stops outdated speech
        val passedDecision = tracker.evaluate(
            makeState(
                hazard = hazard,
                warningState = HazardWarningState.PASSED,
                distanceMeters = 0.0,
                passedIds = setOf("h1"),
            ),
            isVoiceEnabled = true,
        )
        assertNull(passedDecision.utteranceText)
        assertTrue(passedDecision.shouldStopActiveNavigationSpeech)

        // Next hazard h2 announces independently at 50m
        val h2 = makeHazard(id = "h2")
        val h2Decision = tracker.evaluate(
            makeState(
                hazard = h2,
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 49.0,
                passedIds = setOf("h1"),
                matchedIds = listOf("h1", "h2"),
            ),
            isVoiceEnabled = true,
        )
        assertEquals("Caution! Pothole ahead in 50 metres. Slow down safely.", h2Decision.utteranceText)

        // GPS lost stops active speech
        val gpsLostDecision = tracker.evaluate(
            makeState(
                hazard = h2,
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 30.0,
                availability = HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST,
                passedIds = setOf("h1"),
                matchedIds = listOf("h1", "h2"),
            ),
            isVoiceEnabled = true,
        )
        assertNull(gpsLostDecision.utteranceText)
        assertTrue(gpsLostDecision.shouldStopActiveNavigationSpeech)
    }

    @Test
    fun liveNavigationNeverAnnouncesDemoHazards() {
        val tracker = VoiceAnnouncementTracker()
        val demoHazard = makeHazard(id = "demo_1", source = HazardSource.DEMO)

        val decision = tracker.evaluate(
            makeState(
                hazard = demoHazard,
                warningState = HazardWarningState.CRITICAL,
                distanceMeters = 30.0,
                mode = NavigationMode.LIVE,
            ),
            isVoiceEnabled = true,
        )
        assertNull(decision.utteranceText)
        assertFalse(tracker.hasAnnounced("demo_1", AnnouncementStage.CRITICAL_PROXIMITY))
    }

    @Test
    fun routeChangeDroppingActiveHazardStopsOutdatedSpeech() {
        val tracker = VoiceAnnouncementTracker()
        val h1 = makeHazard(id = "h1")
        assertNotNull(
            tracker.evaluate(
                makeState(
                    hazard = h1,
                    warningState = HazardWarningState.CRITICAL,
                    distanceMeters = 45.0,
                    matchedIds = listOf("h1"),
                ),
                isVoiceEnabled = true,
            ).utteranceText,
        )

        val reroutedDecision = tracker.evaluate(
            makeState(
                hazard = makeHazard(id = "h_other"),
                warningState = HazardWarningState.UPCOMING,
                distanceMeters = 900.0,
                matchedIds = listOf("h_other"),
            ),
            isVoiceEnabled = true,
        )
        assertNull(reroutedDecision.utteranceText)
        assertTrue(reroutedDecision.shouldStopActiveNavigationSpeech)
    }
}
