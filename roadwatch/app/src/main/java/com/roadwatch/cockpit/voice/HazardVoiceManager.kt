package com.roadwatch.cockpit.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.roadwatch.cockpit.hazard.HazardMonitoringAvailability
import com.roadwatch.cockpit.hazard.HazardNavigationUiState
import com.roadwatch.cockpit.hazard.HazardWarningState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class VoiceEngineStatus {
    INITIALIZING,
    READY,
    UNAVAILABLE,
    LANGUAGE_MISSING,
}

data class VoiceUiState(
    val engineStatus: VoiceEngineStatus = VoiceEngineStatus.INITIALIZING,
    val isVoiceEnabled: Boolean = true,
    val activeLocaleTag: String? = null,
    val isOfflineVoiceSelected: Boolean = false,
    val statusMessage: String = "Initializing voice engine...",
    val isSpeaking: Boolean = false,
    val lastSpokenText: String? = null,
)

data class SpeechEngineInitResult(
    val status: VoiceEngineStatus,
    val localeTag: String? = null,
    val isOfflineVoiceSelected: Boolean = false,
    val statusMessage: String,
)

/**
 * Abstraction over Android [TextToSpeech] + navigation audio focus so voice logic
 * can be verified cleanly in JVM unit tests without an Android runtime.
 */
interface SpeechEngine {
    fun initialize(
        onInitComplete: (SpeechEngineInitResult) -> Unit,
        onUtteranceFinished: (utteranceId: String) -> Unit,
    )

    fun speakFlush(text: String, utteranceId: String): Boolean

    fun stop()

    fun shutdown()
}

class AndroidSpeechEngine(
    context: Context,
) : SpeechEngine {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val navAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var tts: TextToSpeech? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var isReady: Boolean = false
    private var isShutdown: Boolean = false

    override fun initialize(
        onInitComplete: (SpeechEngineInitResult) -> Unit,
        onUtteranceFinished: (utteranceId: String) -> Unit,
    ) {
        if (isShutdown) return
        try {
            tts = TextToSpeech(appContext) { status ->
                if (isShutdown) return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    isReady = false
                    onInitComplete(
                        SpeechEngineInitResult(
                            status = VoiceEngineStatus.UNAVAILABLE,
                            statusMessage = "Speech engine unavailable on this device.",
                        ),
                    )
                    return@TextToSpeech
                }

                val engine = tts ?: return@TextToSpeech
                try {
                    engine.setAudioAttributes(navAudioAttributes)
                    engine.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit

                            override fun onDone(utteranceId: String?) {
                                abandonNavAudioFocus()
                                if (utteranceId != null) {
                                    onUtteranceFinished(utteranceId)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                abandonNavAudioFocus()
                                if (utteranceId != null) {
                                    onUtteranceFinished(utteranceId)
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                abandonNavAudioFocus()
                                if (utteranceId != null) {
                                    onUtteranceFinished(utteranceId)
                                }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                abandonNavAudioFocus()
                                if (utteranceId != null) {
                                    onUtteranceFinished(utteranceId)
                                }
                            }
                        },
                    )
                } catch (_: Exception) {
                    // Continue even if OEM TTS throws on optional configuration
                }

                val selection = selectPreferredVoiceOrLocale(engine)
                isReady = selection.status == VoiceEngineStatus.READY
                onInitComplete(selection)
            }
        } catch (_: Exception) {
            isReady = false
            onInitComplete(
                SpeechEngineInitResult(
                    status = VoiceEngineStatus.UNAVAILABLE,
                    statusMessage = "Speech engine initialization failed.",
                ),
            )
        }
    }

    override fun speakFlush(text: String, utteranceId: String): Boolean {
        val engine = tts
        if (!isReady || isShutdown || engine == null) return false

        requestNavAudioFocus()
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        val result = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        } catch (_: Exception) {
            TextToSpeech.ERROR
        }

        if (result == TextToSpeech.ERROR) {
            abandonNavAudioFocus()
            return false
        }
        return true
    }

    override fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Ignore OEM TTS stop exceptions
        } finally {
            abandonNavAudioFocus()
        }
    }

    override fun shutdown() {
        isShutdown = true
        isReady = false
        abandonNavAudioFocus()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // Ignore shutdown errors
        } finally {
            tts = null
        }
    }

    private fun requestNavAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (activeFocusRequest == null) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(navAudioAttributes)
                    .setOnAudioFocusChangeListener { }
                    .build()
                activeFocusRequest = request
            }
            activeFocusRequest?.let { manager.requestAudioFocus(it) }
        } catch (_: Exception) {
            // Graceful fallback if audio focus is denied or unavailable
        }
    }

    private fun abandonNavAudioFocus() {
        val manager = audioManager ?: return
        val request = activeFocusRequest ?: return
        try {
            manager.abandonAudioFocusRequest(request)
        } catch (_: Exception) {
            // Ignore
        }
    }

    companion object {
        internal fun selectPreferredVoiceOrLocale(engine: TextToSpeech): SpeechEngineInitResult {
            val enInLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()
            val candidateLocales = listOf(
                enInLocale,
                Locale.US,
                Locale.UK,
                Locale.ENGLISH,
            )

            val installedVoices: Set<Voice> = try {
                engine.voices.orEmpty()
            } catch (_: Exception) {
                emptySet()
            }

            // 1. Prefer an installed offline voice for English (India), then fallback English locales
            for (candidate in candidateLocales) {
                val offlineVoice = installedVoices.firstOrNull { voice ->
                    !voice.isNetworkConnectionRequired &&
                        matchesLocale(voice.locale, candidate) &&
                        isVoiceUsable(engine, voice.locale)
                }
                if (offlineVoice != null) {
                    val voiceApplied = try {
                        engine.setVoice(offlineVoice) == TextToSpeech.SUCCESS
                    } catch (_: Exception) {
                        false
                    }
                    if (voiceApplied) {
                        val tag = offlineVoice.locale.toLanguageTag()
                        return SpeechEngineInitResult(
                            status = VoiceEngineStatus.READY,
                            localeTag = tag,
                            isOfflineVoiceSelected = true,
                            statusMessage = "Voice ready ($tag • Offline)",
                        )
                    }
                }
            }

            // 2. Fallback to any installed offline English voice
            val anyOfflineEnglishVoice = installedVoices.firstOrNull { voice ->
                !voice.isNetworkConnectionRequired &&
                    voice.locale.language.equals("en", ignoreCase = true) &&
                    isVoiceUsable(engine, voice.locale)
            }
            if (anyOfflineEnglishVoice != null) {
                val voiceApplied = try {
                    engine.setVoice(anyOfflineEnglishVoice) == TextToSpeech.SUCCESS
                } catch (_: Exception) {
                    false
                }
                if (voiceApplied) {
                    val tag = anyOfflineEnglishVoice.locale.toLanguageTag()
                    return SpeechEngineInitResult(
                        status = VoiceEngineStatus.READY,
                        localeTag = tag,
                        isOfflineVoiceSelected = true,
                        statusMessage = "Voice ready ($tag • Offline)",
                    )
                }
            }

            // 3. Fallback to setLanguage on en-IN, then other English locales
            for (candidate in candidateLocales) {
                val availability = try {
                    engine.isLanguageAvailable(candidate)
                } catch (_: Exception) {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                if (availability >= TextToSpeech.LANG_AVAILABLE) {
                    val setRes = try {
                        engine.setLanguage(candidate)
                    } catch (_: Exception) {
                        TextToSpeech.LANG_NOT_SUPPORTED
                    }
                    if (setRes >= TextToSpeech.LANG_AVAILABLE) {
                        val tag = candidate.toLanguageTag()
                        val currentVoiceOffline = try {
                            engine.voice?.isNetworkConnectionRequired == false
                        } catch (_: Exception) {
                            false
                        }
                        return SpeechEngineInitResult(
                            status = VoiceEngineStatus.READY,
                            localeTag = tag,
                            isOfflineVoiceSelected = currentVoiceOffline,
                            statusMessage = if (currentVoiceOffline) {
                                "Voice ready ($tag • Offline)"
                            } else {
                                "Voice ready ($tag)"
                            },
                        )
                    }
                }
            }

            return SpeechEngineInitResult(
                status = VoiceEngineStatus.LANGUAGE_MISSING,
                statusMessage = "English speech data not installed on device.",
            )
        }

        private fun matchesLocale(voiceLocale: Locale?, target: Locale): Boolean {
            if (voiceLocale == null) return false
            if (!voiceLocale.language.equals(target.language, ignoreCase = true)) return false
            return target.country.isEmpty() ||
                voiceLocale.country.equals(target.country, ignoreCase = true)
        }

        private fun isVoiceUsable(engine: TextToSpeech, locale: Locale?): Boolean {
            if (locale == null) return false
            return try {
                engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
            } catch (_: Exception) {
                false
            }
        }
    }
}

/**
 * Coordinates Android TextToSpeech initialization, mute/unmute persistence,
 * per-journey hazard warning speech, and test-voice announcements.
 */
class HazardVoiceManager(
    private val speechEngine: SpeechEngine,
    private val settingsStore: VoiceSettingsStore,
    private val announcementTracker: VoiceAnnouncementTracker = VoiceAnnouncementTracker(),
) {
    constructor(context: Context) : this(
        speechEngine = AndroidSpeechEngine(context),
        settingsStore = SharedPreferencesVoiceSettingsStore(context),
    )

    private val _uiState = MutableStateFlow(
        VoiceUiState(isVoiceEnabled = settingsStore.isVoiceEnabled()),
    )
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private var activeUtteranceId: String? = null
    private var latestHazardNavState: HazardNavigationUiState = HazardNavigationUiState()
    private var isInitialized: Boolean = false

    fun initialize() {
        if (isInitialized) return
        isInitialized = true
        speechEngine.initialize(
            onInitComplete = { initResult ->
                _uiState.update { current ->
                    current.copy(
                        engineStatus = initResult.status,
                        activeLocaleTag = initResult.localeTag,
                        isOfflineVoiceSelected = initResult.isOfflineVoiceSelected,
                        statusMessage = initResult.statusMessage,
                    )
                }
            },
            onUtteranceFinished = { utteranceId ->
                if (activeUtteranceId == utteranceId) {
                    activeUtteranceId = null
                    _uiState.update { it.copy(isSpeaking = false) }
                }
            },
        )
    }

    fun startJourney() {
        announcementTracker.resetJourney()
        stopNavigationSpeech()
    }

    fun endJourney() {
        announcementTracker.resetJourney()
        stopNavigationSpeech()
        latestHazardNavState = HazardNavigationUiState()
    }

    fun toggleVoiceEnabled() {
        setVoiceEnabled(!_uiState.value.isVoiceEnabled)
    }

    fun setVoiceEnabled(enabled: Boolean) {
        settingsStore.setVoiceEnabled(enabled)
        _uiState.update { it.copy(isVoiceEnabled = enabled) }
        if (!enabled) {
            speechEngine.stop()
            activeUtteranceId = null
            _uiState.update { it.copy(isSpeaking = false) }
        }
    }

    fun onHazardNavigationStateChanged(hazardNavState: HazardNavigationUiState) {
        latestHazardNavState = hazardNavState
        val isEnabled = _uiState.value.isVoiceEnabled
        val decision = announcementTracker.evaluate(
            hazardNavState = hazardNavState,
            isVoiceEnabled = isEnabled,
        )

        if (decision.shouldStopActiveNavigationSpeech) {
            stopNavigationSpeech()
        }

        val text = decision.utteranceText
        val utteranceId = decision.utteranceId
        if (!text.isNullOrBlank() && !utteranceId.isNullOrBlank() && isEnabled) {
            speakNavigationWarning(text = text, utteranceId = utteranceId)
        }
    }

    /**
     * Announces the test phrase without interrupting active navigation warnings.
     * Returns true if speech was triggered, false if engine unavailable or blocked by active nav warning.
     */
    fun speakTestVoice(): Boolean {
        val state = _uiState.value
        if (state.engineStatus != VoiceEngineStatus.READY) return false

        // Do not interfere with active navigation speech or imminent active warnings
        val isNavUtterancePlaying = activeUtteranceId?.startsWith(VoiceAnnouncementTracker.NAV_UTTERANCE_PREFIX) == true
        val hasImminentNavWarning = latestHazardNavState.isJourneyActive &&
            latestHazardNavState.availability == HazardMonitoringAvailability.ACTIVE &&
            (latestHazardNavState.warningState == HazardWarningState.WARNING ||
                latestHazardNavState.warningState == HazardWarningState.CRITICAL)
        if (isNavUtterancePlaying || hasImminentNavWarning) {
            return false
        }

        val started = speechEngine.speakFlush(
            text = VoiceAnnouncementTracker.TEST_VOICE_PHRASE,
            utteranceId = VoiceAnnouncementTracker.TEST_UTTERANCE_ID,
        )
        if (started) {
            activeUtteranceId = VoiceAnnouncementTracker.TEST_UTTERANCE_ID
            _uiState.update {
                it.copy(
                    isSpeaking = true,
                    lastSpokenText = VoiceAnnouncementTracker.TEST_VOICE_PHRASE,
                )
            }
        }
        return started
    }

    private fun speakNavigationWarning(text: String, utteranceId: String) {
        if (_uiState.value.engineStatus != VoiceEngineStatus.READY) return
        val started = speechEngine.speakFlush(text = text, utteranceId = utteranceId)
        if (started) {
            activeUtteranceId = utteranceId
            _uiState.update {
                it.copy(
                    isSpeaking = true,
                    lastSpokenText = text,
                )
            }
        }
    }

    private fun stopNavigationSpeech() {
        val currentId = activeUtteranceId
        if (currentId == null || currentId.startsWith(VoiceAnnouncementTracker.NAV_UTTERANCE_PREFIX)) {
            speechEngine.stop()
            activeUtteranceId = null
            _uiState.update { it.copy(isSpeaking = false) }
        }
    }

    fun release() {
        announcementTracker.resetJourney()
        activeUtteranceId = null
        _uiState.update { it.copy(isSpeaking = false) }
        speechEngine.shutdown()
    }
}
