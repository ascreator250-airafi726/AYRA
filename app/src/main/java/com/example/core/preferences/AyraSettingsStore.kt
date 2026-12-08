package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AyraSettings
import com.example.domain.model.VoiceLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ayraDataStore: DataStore<Preferences> by preferencesDataStore(name = "ayra_settings")

class AyraSettingsStore(private val context: Context) {

    val settingsFlow: Flow<AyraSettings> = context.ayraDataStore.data.map { prefs ->
        AyraSettings(
            openRouterModel = prefs[KEY_OPENROUTER_MODEL] ?: "openai/gpt-4o-mini",
            openRouterConnected = prefs[KEY_OPENROUTER_CONNECTED] ?: false,
            cartesiaVoiceId = prefs[KEY_CARTESIA_VOICE_ID] ?: DEFAULT_CARTESIA_FEMALE_ID,
            cartesiaConnected = prefs[KEY_CARTESIA_CONNECTED] ?: false,
            elevenLabsVoiceId = prefs[KEY_ELEVENLABS_VOICE_ID] ?: DEFAULT_ELEVENLABS_FEMALE_ID,
            elevenLabsConnected = prefs[KEY_ELEVENLABS_CONNECTED] ?: false,
            randomFemaleVoice = prefs[KEY_RANDOM_FEMALE_VOICE] ?: false,
            voiceSpeed = (prefs[KEY_VOICE_SPEED] ?: 1.0f).coerceIn(0.7f, 1.4f),
            voiceVolume = (prefs[KEY_VOICE_VOLUME] ?: 1.0f).coerceIn(0.0f, 1.0f),
            voiceLanguage = VoiceLanguage.entries.find {
                it.name == prefs[KEY_VOICE_LANGUAGE]
            } ?: VoiceLanguage.AUTO,
            floatingOrbEnabled = prefs[KEY_FLOATING_ORB_ENABLED] ?: false,
            memoryEnabled = prefs[KEY_MEMORY_ENABLED] ?: true,
            saveConversationHistory = prefs[KEY_SAVE_HISTORY] ?: true,
            powerEnabled = prefs[KEY_POWER_ENABLED] ?: true,
            lastTokenUsage = prefs[KEY_LAST_TOKEN_USAGE] ?: "—"
        )
    }

    suspend fun setOpenRouterModel(model: String) {
        context.ayraDataStore.edit { it[KEY_OPENROUTER_MODEL] = model }
    }

    suspend fun setOpenRouterConnected(connected: Boolean) {
        context.ayraDataStore.edit { it[KEY_OPENROUTER_CONNECTED] = connected }
    }

    suspend fun setCartesiaVoiceId(voiceId: String) {
        context.ayraDataStore.edit { it[KEY_CARTESIA_VOICE_ID] = voiceId }
    }

    suspend fun setCartesiaConnected(connected: Boolean) {
        context.ayraDataStore.edit { it[KEY_CARTESIA_CONNECTED] = connected }
    }

    suspend fun setElevenLabsVoiceId(voiceId: String) {
        context.ayraDataStore.edit { it[KEY_ELEVENLABS_VOICE_ID] = voiceId }
    }

    suspend fun setElevenLabsConnected(connected: Boolean) {
        context.ayraDataStore.edit { it[KEY_ELEVENLABS_CONNECTED] = connected }
    }

    suspend fun setRandomFemaleVoice(enabled: Boolean) {
        context.ayraDataStore.edit { it[KEY_RANDOM_FEMALE_VOICE] = enabled }
    }

    suspend fun setVoiceSpeed(speed: Float) {
        context.ayraDataStore.edit { it[KEY_VOICE_SPEED] = speed.coerceIn(0.7f, 1.4f) }
    }

    suspend fun setVoiceVolume(volume: Float) {
        context.ayraDataStore.edit { it[KEY_VOICE_VOLUME] = volume.coerceIn(0.0f, 1.0f) }
    }

    suspend fun setVoiceLanguage(language: VoiceLanguage) {
        context.ayraDataStore.edit { it[KEY_VOICE_LANGUAGE] = language.name }
    }

    suspend fun setFloatingOrbEnabled(enabled: Boolean) {
        context.ayraDataStore.edit { it[KEY_FLOATING_ORB_ENABLED] = enabled }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.ayraDataStore.edit { it[KEY_MEMORY_ENABLED] = enabled }
    }

    suspend fun setSaveConversationHistory(enabled: Boolean) {
        context.ayraDataStore.edit { it[KEY_SAVE_HISTORY] = enabled }
    }

    suspend fun setPowerEnabled(enabled: Boolean) {
        context.ayraDataStore.edit { it[KEY_POWER_ENABLED] = enabled }
    }

    suspend fun setLastTokenUsage(usage: String) {
        context.ayraDataStore.edit { it[KEY_LAST_TOKEN_USAGE] = usage }
    }

    companion object {
        const val DEFAULT_CARTESIA_FEMALE_ID = "f786b574-daa5-4673-aa0c-cbe3e8534c02"
        const val DEFAULT_ELEVENLABS_FEMALE_ID = "EXAVITQu4vr4xnSDxMaL"

        private val KEY_OPENROUTER_MODEL = stringPreferencesKey("openrouter_model")
        private val KEY_OPENROUTER_CONNECTED = booleanPreferencesKey("openrouter_connected")
        private val KEY_CARTESIA_VOICE_ID = stringPreferencesKey("cartesia_voice_id")
        private val KEY_CARTESIA_CONNECTED = booleanPreferencesKey("cartesia_connected")
        private val KEY_ELEVENLABS_VOICE_ID = stringPreferencesKey("elevenlabs_voice_id")
        private val KEY_ELEVENLABS_CONNECTED = booleanPreferencesKey("elevenlabs_connected")
        private val KEY_RANDOM_FEMALE_VOICE = booleanPreferencesKey("random_female_voice")
        private val KEY_VOICE_SPEED = floatPreferencesKey("voice_speed")
        private val KEY_VOICE_VOLUME = floatPreferencesKey("voice_volume")
        private val KEY_VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        private val KEY_FLOATING_ORB_ENABLED = booleanPreferencesKey("floating_orb_enabled")
        private val KEY_MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        private val KEY_SAVE_HISTORY = booleanPreferencesKey("save_history")
        private val KEY_POWER_ENABLED = booleanPreferencesKey("power_enabled")
        private val KEY_LAST_TOKEN_USAGE = stringPreferencesKey("last_token_usage")
    }
}
