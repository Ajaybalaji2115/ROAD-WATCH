package com.roadwatch.cockpit.voice

import android.content.Context

interface VoiceSettingsStore {
    fun isVoiceEnabled(): Boolean
    fun setVoiceEnabled(enabled: Boolean)
}

class SharedPreferencesVoiceSettingsStore(
    context: Context,
) : VoiceSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun isVoiceEnabled(): Boolean = prefs.getBoolean(KEY_VOICE_ENABLED, true)

    override fun setVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "roadwatch_voice_settings"
        private const val KEY_VOICE_ENABLED = "voice_warnings_enabled"
    }
}

class InMemoryVoiceSettingsStore(
    initialEnabled: Boolean = true,
) : VoiceSettingsStore {
    private var enabled: Boolean = initialEnabled

    override fun isVoiceEnabled(): Boolean = enabled

    override fun setVoiceEnabled(enabled: Boolean) {
        this.enabled = enabled
    }
}
