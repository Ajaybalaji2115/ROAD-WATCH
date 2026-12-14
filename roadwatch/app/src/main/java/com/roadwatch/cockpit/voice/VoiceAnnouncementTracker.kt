package com.roadwatch.cockpit.voice

import com.roadwatch.cockpit.hazard.HazardMonitoringAvailability
import com.roadwatch.cockpit.hazard.HazardNavigationUiState
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardWarningState
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.navigation.NavigationMode
import kotlin.math.roundToInt

enum class AnnouncementStage {
    CRITICAL_PROXIMITY,
}

data class VoiceAnnouncementDecision(
    val utteranceText: String? = null,
    val utteranceId: String? = null,
    val hazardId: String? = null,
    val stage: AnnouncementStage? = null,
    val shouldStopActiveNavigationSpeech: Boolean = false,
)

/**
 * Tracks per-journey road hazard voice announcements so each pothole triggers
 * a single spoken warning 50 m before reaching it (CRITICAL proximity range),
 * skipping outdated warnings on jumps, passed hazards, or route changes.
 */
class VoiceAnnouncementTracker {

    private val announcedHazardIds = LinkedHashSet<String>()
    private var lastSpokenHazardId: String? = null
    private var lastRouteSignature: String? = null

    fun resetJourney() {
        announcedHazardIds.clear()
        lastSpokenHazardId = null
        lastRouteSignature = null
    }

    fun hasAnnounced(hazardId: String, stage: AnnouncementStage = AnnouncementStage.CRITICAL_PROXIMITY): Boolean =
        stage == AnnouncementStage.CRITICAL_PROXIMITY && hazardId in announcedHazardIds

    fun evaluate(
        hazardNavState: HazardNavigationUiState,
        isVoiceEnabled: Boolean,
    ): VoiceAnnouncementDecision {
        if (!hazardNavState.isJourneyActive) {
            val hadSpeech = lastSpokenHazardId != null
            lastSpokenHazardId = null
            lastRouteSignature = null
            return VoiceAnnouncementDecision(shouldStopActiveNavigationSpeech = hadSpeech)
        }

        val routeSig = hazardNavState.matchedRouteHazards.joinToString("|") { it.hazard.id }
        val routeChangedAndDroppedActive = lastRouteSignature != null &&
            lastRouteSignature != routeSig &&
            lastSpokenHazardId != null &&
            hazardNavState.matchedRouteHazards.none { it.hazard.id == lastSpokenHazardId }
        lastRouteSignature = routeSig

        if (!isVoiceEnabled) {
            return VoiceAnnouncementDecision(shouldStopActiveNavigationSpeech = true)
        }

        if (hazardNavState.availability != HazardMonitoringAvailability.ACTIVE) {
            return VoiceAnnouncementDecision(shouldStopActiveNavigationSpeech = true)
        }

        var pendingStopOutdatedSpeech = false
        if (routeChangedAndDroppedActive) {
            lastSpokenHazardId = null
            pendingStopOutdatedSpeech = true
        }

        val lastIdPassed = lastSpokenHazardId != null && lastSpokenHazardId in hazardNavState.passedHazardIds
        if (hazardNavState.warningState == HazardWarningState.PASSED ||
            hazardNavState.warningState == HazardWarningState.NO_HAZARD ||
            hazardNavState.warningState == HazardWarningState.UPCOMING ||
            hazardNavState.warningState == HazardWarningState.WARNING
        ) {
            if (lastIdPassed) {
                lastSpokenHazardId = null
            }
            return VoiceAnnouncementDecision(
                shouldStopActiveNavigationSpeech = pendingStopOutdatedSpeech || lastIdPassed,
            )
        }

        val hazard = hazardNavState.activeHazard
            ?: return VoiceAnnouncementDecision(
                shouldStopActiveNavigationSpeech = pendingStopOutdatedSpeech || lastIdPassed,
            )

        // Never announce fictional DEMO hazards during real-world live GPS navigation
        if (hazardNavState.mode == NavigationMode.LIVE && hazard.source == HazardSource.DEMO) {
            return VoiceAnnouncementDecision(
                shouldStopActiveNavigationSpeech = pendingStopOutdatedSpeech || lastIdPassed,
            )
        }

        if (hazard.id in hazardNavState.passedHazardIds) {
            val stop = pendingStopOutdatedSpeech || lastSpokenHazardId == hazard.id || lastIdPassed
            if (stop) lastSpokenHazardId = null
            return VoiceAnnouncementDecision(shouldStopActiveNavigationSpeech = stop)
        }

        // Trigger voice alert strictly 50 m before the pothole (CRITICAL state or <= 50 m)
        val distanceMeters = hazardNavState.distanceToActiveHazardMeters ?: VOICE_TRIGGER_METERS
        if (hazardNavState.warningState != HazardWarningState.CRITICAL && distanceMeters > VOICE_TRIGGER_METERS) {
            return VoiceAnnouncementDecision(
                shouldStopActiveNavigationSpeech = pendingStopOutdatedSpeech || lastIdPassed,
            )
        }

        if (hazard.id in announcedHazardIds) {
            return VoiceAnnouncementDecision(shouldStopActiveNavigationSpeech = false)
        }

        announcedHazardIds.add(hazard.id)
        lastSpokenHazardId = hazard.id

        val isDemoSimulated = hazardNavState.mode == NavigationMode.SIMULATED &&
            hazard.source == HazardSource.DEMO
        val text = buildFiftyMeterWarningText(
            hazard = hazard,
            distanceMeters = distanceMeters,
            isDemoSimulated = isDemoSimulated,
        )

        return VoiceAnnouncementDecision(
            utteranceText = text,
            utteranceId = "$NAV_UTTERANCE_PREFIX${hazard.id}_${AnnouncementStage.CRITICAL_PROXIMITY.name}",
            hazardId = hazard.id,
            stage = AnnouncementStage.CRITICAL_PROXIMITY,
            shouldStopActiveNavigationSpeech = false,
        )
    }

    companion object {
        const val VOICE_TRIGGER_METERS = 50.0
        const val NAV_UTTERANCE_PREFIX = "rw_nav_"
        const val TEST_UTTERANCE_ID = "rw_test_voice_ready"
        const val TEST_VOICE_PHRASE = "ROADWATCH 2.0 voice warning system is ready."

        fun buildFiftyMeterWarningText(
            hazard: RoadHazard,
            distanceMeters: Double = VOICE_TRIGGER_METERS,
            isDemoSimulated: Boolean = false,
        ): String {
            val roundedMeters = ((distanceMeters.coerceIn(10.0, VOICE_TRIGGER_METERS) / 10.0).roundToInt() * 10)
                .coerceIn(10, 50)
            val base = if (hazard.status == HazardStatus.CONFIRMED) {
                if (hazard.type == HazardType.POTHOLE) {
                    "Caution! Pothole ahead in $roundedMeters metres. Slow down safely."
                } else {
                    "Caution! ${hazard.type.displayLabel} ahead in $roundedMeters metres. Slow down safely."
                }
            } else {
                "Caution! Possible road hazard ahead in $roundedMeters metres. Slow down safely."
            }
            return if (isDemoSimulated) "$base Demo warning." else base
        }
    }
}
