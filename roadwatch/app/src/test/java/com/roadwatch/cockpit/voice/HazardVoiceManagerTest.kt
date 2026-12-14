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
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardVoiceManagerTest {

    private class FakeSpeechEngine(
        private val initResult: SpeechEngineInitResult = SpeechEngineInitResult(
            status = VoiceEngineStatus.READY,
            localeTag = "en-IN",
            isOfflineVoiceSelected = true,
            statusMessage = "Voice ready (en-IN • Offline)",
        ),
    ) : SpeechEngine {

        val spokenCalls = mutableListOf<Pair<String, String>>()
        var stopCount = 0
        var shutdownCount = 0
        var initializeCount = 0
        private var onUtteranceFinishedCallback: ((String) -> Unit)? = null

        override fun initialize(
            onInitComplete: (SpeechEngineInitResult) -> Unit,
            onUtteranceFinished: (utteranceId: String) -> Unit,
        ) {
            initializeCount++
            onUtteranceFinishedCallback = onUtteranceFinished
            onInitComplete(initResult)
        }

        override fun speakFlush(text: String, utteranceId: String): Boolean {
            if (initResult.status != VoiceEngineStatus.READY) return false
            spokenCalls.add(text to utteranceId)
            return true
        }

        override fun stop() {
            stopCount++
        }

        override fun shutdown() {
            shutdownCount++
        }

        fun finishUtterance(utteranceId: String) {
            onUtteranceFinishedCallback?.invoke(utteranceId)
        }
    }

    private fun makeHazard(
        id: String = "h1",
        status: HazardStatus = HazardStatus.CONFIRMED,
        source: HazardSource = HazardSource.DEMO,
    ): RoadHazard = RoadHazard(
        id = id,
        latitude = 13.0,
        longitude = 80.0,
        type = HazardType.POTHOLE,
        severity = HazardSeverity.MODERATE,
        status = status,
        detectedAtMillis = 1_760_000_000_000L,
        source = source,
        reportCount = 4,
    )

    private fun makeNavState(
        hazard: RoadHazard = makeHazard(),
        warningState: HazardWarningState = HazardWarningState.WARNING,
        distanceMeters: Double = 180.0,
        mode: NavigationMode = NavigationMode.SIMULATED,
        availability: HazardMonitoringAvailability = HazardMonitoringAvailability.ACTIVE,
        isJourneyActive: Boolean = true,
        passedIds: Set<String> = emptySet(),
    ): HazardNavigationUiState = HazardNavigationUiState(
        isJourneyActive = isJourneyActive,
        mode = mode,
        availability = availability,
        warningState = warningState,
        activeHazard = hazard,
        distanceToActiveHazardMeters = distanceMeters,
        passedHazardIds = passedIds,
        matchedRouteHazards = listOf(MatchedRouteHazard(hazard, 400.0, 0.0)),
    )

    @Test
    fun initialization_reportsReadyAndHandlesUnavailableEngineGracefully() {
        val readyEngine = FakeSpeechEngine()
        val manager = HazardVoiceManager(readyEngine, InMemoryVoiceSettingsStore())
        manager.initialize()

        assertEquals(VoiceEngineStatus.READY, manager.uiState.value.engineStatus)
        assertEquals("en-IN", manager.uiState.value.activeLocaleTag)
        assertTrue(manager.uiState.value.isOfflineVoiceSelected)

        val unavailableEngine = FakeSpeechEngine(
            initResult = SpeechEngineInitResult(
                status = VoiceEngineStatus.UNAVAILABLE,
                statusMessage = "Speech engine unavailable on this device.",
            ),
        )
        val unavailableManager = HazardVoiceManager(unavailableEngine, InMemoryVoiceSettingsStore())
        unavailableManager.initialize()

        assertEquals(VoiceEngineStatus.UNAVAILABLE, unavailableManager.uiState.value.engineStatus)
        assertFalse(unavailableManager.speakTestVoice())
        unavailableManager.onHazardNavigationStateChanged(makeNavState())
        assertTrue(unavailableEngine.spokenCalls.isEmpty())
    }

    @Test
    fun muteAndUnmute_stopsSpeechImmediately_persistsSetting_andDoesNotReplayPreviousWarning() {
        val engine = FakeSpeechEngine()
        val store = InMemoryVoiceSettingsStore(initialEnabled = true)
        val manager = HazardVoiceManager(engine, store)
        manager.initialize()
        manager.startJourney()

        val stateCritical = makeNavState(warningState = HazardWarningState.CRITICAL, distanceMeters = 48.0)
        manager.onHazardNavigationStateChanged(stateCritical)
        assertEquals(1, engine.spokenCalls.size)
        assertTrue(manager.uiState.value.isSpeaking)

        // Mute during speech
        manager.toggleVoiceEnabled()
        assertFalse(manager.uiState.value.isVoiceEnabled)
        assertFalse(store.isVoiceEnabled())
        assertFalse(manager.uiState.value.isSpeaking)
        assertTrue(engine.stopCount >= 1)

        // Closer distance while muted — should NOT speak
        val stateCloser = makeNavState(warningState = HazardWarningState.CRITICAL, distanceMeters = 25.0)
        manager.onHazardNavigationStateChanged(stateCloser)
        assertEquals(1, engine.spokenCalls.size)

        // Unmute — should NOT replay already-spoken 50m warning
        manager.toggleVoiceEnabled()
        assertTrue(manager.uiState.value.isVoiceEnabled)
        assertTrue(store.isVoiceEnabled())
        manager.onHazardNavigationStateChanged(stateCritical)
        assertEquals(1, engine.spokenCalls.size)
    }

    @Test
    fun testVoice_speaksReadyMessageWhenSafe_andDoesNotInterfereWithActiveWarning() {
        val engine = FakeSpeechEngine()
        val manager = HazardVoiceManager(engine, InMemoryVoiceSettingsStore())
        manager.initialize()

        // Safe before navigation
        assertTrue(manager.speakTestVoice())
        assertEquals(1, engine.spokenCalls.size)
        assertEquals(
            "ROADWATCH 2.0 voice warning system is ready.",
            engine.spokenCalls.first().first,
        )
        engine.finishUtterance(VoiceAnnouncementTracker.TEST_UTTERANCE_ID)
        assertFalse(manager.uiState.value.isSpeaking)

        // Trigger active 50m hazard warning
        manager.startJourney()
        manager.onHazardNavigationStateChanged(
            makeNavState(warningState = HazardWarningState.CRITICAL, distanceMeters = 45.0),
        )
        assertEquals(2, engine.spokenCalls.size)

        // Test voice must NOT interrupt active warning
        assertFalse(manager.speakTestVoice())
        assertEquals(2, engine.spokenCalls.size)

        // Safe again when upcoming (>200m) and prior utterance finished
        engine.finishUtterance(engine.spokenCalls.last().second)
        manager.onHazardNavigationStateChanged(
            makeNavState(warningState = HazardWarningState.UPCOMING, distanceMeters = 600.0),
        )
        assertTrue(manager.speakTestVoice())
        assertEquals(3, engine.spokenCalls.size)
    }

    @Test
    fun lifecycle_pauseRerouteArrivalAndReleaseStopSpeechAndShutdownEngine() {
        val engine = FakeSpeechEngine()
        val manager = HazardVoiceManager(engine, InMemoryVoiceSettingsStore())
        manager.initialize()
        manager.startJourney()

        manager.onHazardNavigationStateChanged(
            makeNavState(warningState = HazardWarningState.CRITICAL, distanceMeters = 45.0),
        )
        assertEquals(1, engine.spokenCalls.size)
        val stopsBeforePause = engine.stopCount

        // Simulation pause stops active speech
        manager.onHazardNavigationStateChanged(
            makeNavState(
                warningState = HazardWarningState.WARNING,
                distanceMeters = 175.0,
                availability = HazardMonitoringAvailability.PAUSED_SIMULATION,
            ),
        )
        assertTrue(engine.stopCount > stopsBeforePause)
        assertFalse(manager.uiState.value.isSpeaking)

        // Arrival stops speech
        val stopsBeforeArrive = engine.stopCount
        manager.onHazardNavigationStateChanged(
            makeNavState(
                warningState = HazardWarningState.NO_HAZARD,
                distanceMeters = 0.0,
                availability = HazardMonitoringAvailability.COMPLETED_ARRIVED,
            ),
        )
        assertTrue(engine.stopCount > stopsBeforeArrive)

        // Release shuts down SpeechEngine cleanly
        manager.release()
        assertEquals(1, engine.shutdownCount)
    }
}
