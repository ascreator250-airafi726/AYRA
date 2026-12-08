package com.example.domain.model

enum class AiStatus(val labelBn: String, val labelEn: String) {
    READY("প্রস্তুত", "Ready"),
    CONNECTING("সংযুক্ত হচ্ছে", "Connecting"),
    LISTENING("শুনছি...", "Listening"),
    THINKING("ভাবছি...", "Thinking"),
    SPEAKING("কথা বলছি", "Speaking"),
    PROCESSING("কাজ করছি...", "Processing"),
    OFFLINE("অফলাইন", "Offline"),
    ERROR("ত্রুটি", "Error")
}

enum class VoiceLanguage(val labelBn: String, val speechTag: String) {
    BENGALI("বাংলা ও সিলেটি", "bn-BD"),
    ENGLISH("English", "en-US"),
    AUTO("অটো (বাংলা + English)", "bn-BD")
}

enum class VoiceProviderType(val displayName: String) {
    CARTESIA("Cartesia AI (Primary)"),
    ELEVENLABS("ElevenLabs (Backup)"),
    LOCAL_ANDROID("Android Female TTS (Fallback)")
}

enum class Viseme {
    CLOSED,
    SLIGHT,
    WIDE,
    ROUND,
    LABIODENTAL,
    SMILE
}

data class LipSyncState(
    val amplitude: Float = 0f,
    val viseme: Viseme = Viseme.CLOSED,
    val openness: Float = 0f,
    val widthScale: Float = 1f,
    val isSpeaking: Boolean = false,
    val isBlinking: Boolean = false
)

data class FemaleVoiceOption(
    val id: String,
    val name: String,
    val provider: VoiceProviderType,
    val description: String
)

data class OpenRouterModelOption(
    val id: String,
    val name: String,
    val contextLength: Int = 0
)

sealed class PhoneAction {
    data class OpenApp(val appQuery: String) : PhoneAction()
    data class SearchGoogle(val query: String) : PhoneAction()
    data class SearchYouTube(val query: String) : PhoneAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "AYRA Alarm") : PhoneAction()
    data class SetTimer(val seconds: Int, val label: String = "AYRA Timer") : PhoneAction()
    data object CheckBattery : PhoneAction()
    data class AdjustVolume(val direction: Int) : PhoneAction() // +1 up, -1 down, 0 mute
    data class ToggleTorch(val turnOn: Boolean) : PhoneAction()
    data class OpenAndroidSettings(val section: String) : PhoneAction()
    data class CallContact(val targetNameOrNumber: String) : PhoneAction()
    data class SendWhatsApp(val recipient: String, val message: String) : PhoneAction()
    data class SendSms(val recipient: String, val message: String) : PhoneAction()
    data class SystemNavigation(val command: String) : PhoneAction() // back, home, recents, notifications
}

data class ActionConfirmationRequest(
    val title: String,
    val description: String,
    val action: PhoneAction
)

data class ApiTestResult(
    val success: Boolean,
    val message: String,
    val discoveredModels: List<OpenRouterModelOption> = emptyList(),
    val discoveredVoices: List<FemaleVoiceOption> = emptyList()
)

data class AyraSettings(
    val openRouterModel: String = "openai/gpt-4o-mini",
    val openRouterConnected: Boolean = false,
    val cartesiaVoiceId: String = "f786b574-daa5-4673-aa0c-cbe3e8534c02",
    val cartesiaConnected: Boolean = false,
    val elevenLabsVoiceId: String = "EXAVITQu4vr4xnSDxMaL",
    val elevenLabsConnected: Boolean = false,
    val randomFemaleVoice: Boolean = false,
    val voiceSpeed: Float = 1.0f,
    val voiceVolume: Float = 1.0f,
    val voiceLanguage: VoiceLanguage = VoiceLanguage.AUTO,
    val floatingOrbEnabled: Boolean = false,
    val memoryEnabled: Boolean = true,
    val saveConversationHistory: Boolean = true,
    val powerEnabled: Boolean = true,
    val lastTokenUsage: String = "—"
)
