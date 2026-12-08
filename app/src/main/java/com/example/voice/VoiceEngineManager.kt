package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.core.preferences.AyraSettingsStore
import com.example.core.security.SecureKeyStorage
import com.example.data.remote.CartesiaTtsClient
import com.example.data.remote.ElevenLabsTtsClient
import com.example.domain.model.AyraSettings
import com.example.domain.model.FemaleVoiceOption
import com.example.domain.model.VoiceLanguage
import com.example.domain.model.VoiceProviderType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

data class VoicePlaybackStatus(
    val activeProvider: VoiceProviderType = VoiceProviderType.LOCAL_ANDROID,
    val failoverNotice: String? = null,
    val localFemaleVoiceAvailable: Boolean = true,
    val localFemaleVoiceNotice: String? = null
)

class VoiceEngineManager(
    private val context: Context,
    private val keyStorage: SecureKeyStorage,
    private val cartesiaClient: CartesiaTtsClient,
    private val elevenLabsClient: ElevenLabsTtsClient,
    val lipSyncController: LipSyncController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val speechMutex = Mutex()

    private var androidTts: TextToSpeech? = null
    private var androidTtsReady = false
    private var selectedLocalFemaleVoice: Voice? = null

    private var activeTrack: AudioTrack? = null
    private var activeMediaPlayer: MediaPlayer? = null
    private var activeVisualizer: Visualizer? = null
    private var playbackJob: Job? = null
    private var isStoppedManually = false

    private var cartesiaCooldownUntilMs: Long = 0L
    private var elevenCooldownUntilMs: Long = 0L

    private val _status = MutableStateFlow(VoicePlaybackStatus())
    val status: StateFlow<VoicePlaybackStatus> = _status.asStateFlow()

    var discoveredCartesiaVoices: List<FemaleVoiceOption> = CartesiaTtsClient.CURATED_FEMALE_VOICES
    var discoveredElevenVoices: List<FemaleVoiceOption> = ElevenLabsTtsClient.CURATED_FEMALE_VOICES

    init {
        initAndroidTts()
    }

    private fun initAndroidTts() {
        androidTts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                androidTtsReady = true
                selectBestLocalFemaleVoice(VoiceLanguage.AUTO)
            } else {
                androidTtsReady = false
                _status.value = _status.value.copy(
                    localFemaleVoiceAvailable = false,
                    localFemaleVoiceNotice = "ডিভাইসে Local TTS ইঞ্জিন চালু করা যায়নি।"
                )
            }
        }
    }

    private fun selectBestLocalFemaleVoice(language: VoiceLanguage): Voice? {
        val tts = androidTts ?: return null
        val allVoices = runCatching { tts.voices?.toList().orEmpty() }.getOrDefault(emptyList())

        val preferredLocales = when (language) {
            VoiceLanguage.BENGALI -> listOf("bn", "en")
            VoiceLanguage.ENGLISH -> listOf("en", "bn")
            VoiceLanguage.AUTO -> listOf("bn", "en")
        }

        // Strict female voice filter — never select male voices
        val femaleCandidates = allVoices.filter { voice ->
            val nameLow = voice.name.lowercase()
            val featuresLow = voice.features?.joinToString(" ")?.lowercase().orEmpty()
            val combined = "$nameLow $featuresLow"
            val isMale = Regex("(\\bmale\\b|#male|_m\\b|man|boy|masculine|bpd|iod)").containsMatchIn(combined)
            val isFemale = Regex("(\\bfemale\\b|#female|_f\\b|woman|sfg|sfb|bn-bd-x-ban|bn-in-x-bnf|en-us-x-sfg|en-us-x-tpf|en-gb-x-gba|iob|iol|iom)")
                .containsMatchIn(combined)
            !isMale && (isFemale || !combined.contains("male"))
        }

        val explicitlyFemale = allVoices.filter { voice ->
            val combined = "${voice.name} ${voice.features?.joinToString(" ").orEmpty()}".lowercase()
            val hasMaleTag = Regex("(\\bmale\\b|#male|_m\\b|-m-|-male-)").containsMatchIn(combined)
            val hasFemaleTag = Regex("(\\bfemale\\b|#female|_f\\b|-f-|-female-|sfg|tpf|iob|gba|bnf|ban)")
                .containsMatchIn(combined)
            hasFemaleTag && !hasMaleTag
        }

        val pool = if (explicitlyFemale.isNotEmpty()) explicitlyFemale else femaleCandidates

        val chosen = preferredLocales.firstNotNullOfOrNull { lang ->
            pool.firstOrNull { it.locale?.language.equals(lang, ignoreCase = true) && !it.isNetworkConnectionRequired }
                ?: pool.firstOrNull { it.locale?.language.equals(lang, ignoreCase = true) }
        } ?: pool.firstOrNull()

        if (chosen == null) {
            _status.value = _status.value.copy(
                localFemaleVoiceAvailable = false,
                localFemaleVoiceNotice = "ডিভাইসে কোনো Female Local TTS Voice পাওয়া যায়নি।"
            )
            return null
        }

        selectedLocalFemaleVoice = chosen
        tts.voice = chosen
        chosen.locale?.let { tts.language = it }
        _status.value = _status.value.copy(
            localFemaleVoiceAvailable = true,
            localFemaleVoiceNotice = null
        )
        return chosen
    }

    /**
     * Speaks the response using strict priority failover:
     * 1. Cartesia AI (Primary)
     * 2. ElevenLabs (Secondary)
     * 3. Android Local Female TTS (Fallback)
     */
    suspend fun speak(
        text: String,
        settings: AyraSettings,
        onStarted: () -> Unit = {},
        onFinished: () -> Unit = {}
    ) {
        val cleanText = cleanTextForSpeech(text)
        if (cleanText.isBlank()) {
            onFinished()
            return
        }

        stopSpeaking()

        speechMutex.withLock {
            isStoppedManually = false
            lipSyncController.prepareUtterance(cleanText)

            val now = System.currentTimeMillis()
            val cartesiaKey = keyStorage.getApiKey(SecureKeyStorage.KEY_CARTESIA)
            val elevenKey = keyStorage.getApiKey(SecureKeyStorage.KEY_ELEVENLABS)
            val detectedLangCode = detectLanguageCode(cleanText, settings.voiceLanguage)

            var spoken = false
            var notice: String? = null

            // Priority 1: Cartesia AI (Primary)
            if (cartesiaKey.isNotBlank() && now >= cartesiaCooldownUntilMs) {
                val voiceId = pickFemaleVoiceId(
                    configuredId = settings.cartesiaVoiceId,
                    pool = discoveredCartesiaVoices,
                    randomMode = settings.randomFemaleVoice,
                    defaultId = AyraSettingsStore.DEFAULT_CARTESIA_FEMALE_ID
                )
                val res = cartesiaClient.synthesizePcm(
                    apiKey = cartesiaKey,
                    text = cleanText,
                    voiceId = voiceId,
                    speed = settings.voiceSpeed,
                    languageCode = detectedLangCode
                )
                if (res.success && res.pcmBytes != null && !isStoppedManually) {
                    _status.value = _status.value.copy(
                        activeProvider = VoiceProviderType.CARTESIA,
                        failoverNotice = null
                    )
                    onStarted()
                    playPcmBytesWithLipSync(res.pcmBytes, res.sampleRate, settings.voiceVolume)
                    spoken = true
                } else if (!isStoppedManually) {
                    cartesiaCooldownUntilMs = System.currentTimeMillis() + 90_000L
                    notice = "Cartesia ব্যর্থ হওয়ায় ElevenLabs-এ সুইচ করা হয়েছে।"
                }
            }

            // Priority 2: ElevenLabs (Backup)
            if (!spoken && !isStoppedManually && elevenKey.isNotBlank() && now >= elevenCooldownUntilMs) {
                val voiceId = pickFemaleVoiceId(
                    configuredId = settings.elevenLabsVoiceId,
                    pool = discoveredElevenVoices,
                    randomMode = settings.randomFemaleVoice,
                    defaultId = AyraSettingsStore.DEFAULT_ELEVENLABS_FEMALE_ID
                )
                val res = elevenLabsClient.synthesizeSpeech(
                    apiKey = elevenKey,
                    text = cleanText,
                    voiceId = voiceId,
                    speed = settings.voiceSpeed
                )
                if (res.success && !isStoppedManually) {
                    _status.value = _status.value.copy(
                        activeProvider = VoiceProviderType.ELEVENLABS,
                        failoverNotice = notice
                    )
                    onStarted()
                    if (res.pcmBytes != null) {
                        playPcmBytesWithLipSync(res.pcmBytes, res.sampleRate, settings.voiceVolume)
                        spoken = true
                    } else if (res.mp3Bytes != null) {
                        playMp3BytesWithLipSync(res.mp3Bytes, settings.voiceVolume)
                        spoken = true
                    }
                } else if (!isStoppedManually) {
                    elevenCooldownUntilMs = System.currentTimeMillis() + 90_000L
                    notice = "ElevenLabs ব্যর্থ হওয়ায় Local Female TTS ব্যবহৃত হচ্ছে।"
                }
            }

            // Priority 3: Android Local Female TTS (Final Fallback)
            if (!spoken && !isStoppedManually) {
                _status.value = _status.value.copy(
                    activeProvider = VoiceProviderType.LOCAL_ANDROID,
                    failoverNotice = notice
                )
                onStarted()
                speakWithAndroidLocalTts(cleanText, settings)
            }

            lipSyncController.stopSpeaking()
            onFinished()
        }
    }

    suspend fun previewVoice(
        provider: VoiceProviderType,
        voiceId: String,
        settings: AyraSettings
    ): String {
        val sample = if (settings.voiceLanguage == VoiceLanguage.ENGLISH) {
            "Hello! I am AYRA, your personal female AI assistant."
        } else {
            "হ্যালো! আমি আয়রা, আপনার ব্যক্তিগত এআই অ্যাসিস্ট্যান্ট।"
        }

        stopSpeaking()
        lipSyncController.prepareUtterance(sample)

        return when (provider) {
            VoiceProviderType.CARTESIA -> {
                val key = keyStorage.getApiKey(SecureKeyStorage.KEY_CARTESIA)
                if (key.isBlank()) return "Cartesia API Key দেওয়া হয়নি।"
                val res = cartesiaClient.synthesizePcm(key, sample, voiceId, settings.voiceSpeed, "bn")
                if (res.success && res.pcmBytes != null) {
                    playPcmBytesWithLipSync(res.pcmBytes, res.sampleRate, settings.voiceVolume)
                    lipSyncController.stopSpeaking()
                    "Cartesia ভয়েস প্রিভিউ সম্পন্ন।"
                } else {
                    res.errorMessage ?: "Cartesia প্রিভিউ ব্যর্থ।"
                }
            }
            VoiceProviderType.ELEVENLABS -> {
                val key = keyStorage.getApiKey(SecureKeyStorage.KEY_ELEVENLABS)
                if (key.isBlank()) return "ElevenLabs API Key দেওয়া হয়নি।"
                val res = elevenLabsClient.synthesizeSpeech(key, sample, voiceId, settings.voiceSpeed)
                if (res.success) {
                    if (res.pcmBytes != null) {
                        playPcmBytesWithLipSync(res.pcmBytes, res.sampleRate, settings.voiceVolume)
                    } else if (res.mp3Bytes != null) {
                        playMp3BytesWithLipSync(res.mp3Bytes, settings.voiceVolume)
                    }
                    lipSyncController.stopSpeaking()
                    "ElevenLabs ভয়েস প্রিভিউ সম্পন্ন।"
                } else {
                    res.errorMessage ?: "ElevenLabs প্রিভিউ ব্যর্থ।"
                }
            }
            VoiceProviderType.LOCAL_ANDROID -> {
                speakWithAndroidLocalTts(sample, settings)
                lipSyncController.stopSpeaking()
                "Local Female TTS প্রিভিউ সম্পন্ন।"
            }
        }
    }

    fun resetFailoverCooldowns() {
        cartesiaCooldownUntilMs = 0L
        elevenCooldownUntilMs = 0L
    }

    private fun pickFemaleVoiceId(
        configuredId: String,
        pool: List<FemaleVoiceOption>,
        randomMode: Boolean,
        defaultId: String
    ): String {
        if (randomMode && pool.isNotEmpty()) {
            return pool.random().id
        }
        return configuredId.ifBlank { pool.firstOrNull()?.id ?: defaultId }
    }

    private suspend fun playPcmBytesWithLipSync(
        pcmBytes: ByteArray,
        sampleRate: Int,
        volume: Float
    ) = withContext(Dispatchers.IO) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        track.setVolume(volume.coerceIn(0f, 1f))
        track.play()

        // Stream in ~25ms frames (1200 bytes at 24kHz 16-bit mono) for real-time lip sync
        val chunkSize = 1200
        var offset = 0
        val total = pcmBytes.size
        while (offset < total && !isStoppedManually) {
            val len = minOf(chunkSize, total - offset)
            val written = track.write(pcmBytes, offset, len)
            if (written > 0) {
                val progress = offset.toFloat() / total.coerceAtLeast(1)
                lipSyncController.updateFromPcmChunk(pcmBytes, offset, written, progress)
                offset += written
            } else {
                break
            }
        }

        if (!isStoppedManually) {
            // Brief drain for audio buffer tail
            delay(180L)
        }
        runCatching {
            track.stop()
            track.release()
        }
        if (activeTrack === track) activeTrack = null
    }

    private suspend fun playMp3BytesWithLipSync(mp3Bytes: ByteArray, volume: Float) =
        withContext(Dispatchers.IO) {
            val tempFile = File.createTempFile("ayra_tts_", ".mp3", context.cacheDir)
            try {
                tempFile.writeBytes(mp3Bytes)
                val done = CompletableDeferred<Unit>()
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(tempFile.absolutePath)
                    setVolume(volume, volume)
                    setOnCompletionListener {
                        if (!done.isCompleted) done.complete(Unit)
                    }
                    setOnErrorListener { _, _, _ ->
                        if (!done.isCompleted) done.complete(Unit)
                        true
                    }
                    prepare()
                    start()
                }
                activeMediaPlayer = player

                val durationMs = player.duration.coerceAtLeast(500)
                val visualizer = runCatching {
                    Visualizer(player.audioSessionId).apply {
                        captureSize = Visualizer.getCaptureSizeRange()[0]
                        enabled = true
                    }
                }.getOrNull()
                activeVisualizer = visualizer

                val waveform = ByteArray(visualizer?.captureSize ?: 128)
                while (!done.isCompleted && !isStoppedManually && player.isPlaying) {
                    val progress = (player.currentPosition.toFloat() / durationMs).coerceIn(0f, 1f)
                    val amp = if (visualizer != null && visualizer.getWaveForm(waveform) == Visualizer.SUCCESS) {
                        var sum = 0.0
                        for (b in waveform) {
                            val centered = ((b.toInt() and 0xFF) - 128) / 128.0
                            sum += centered * centered
                        }
                        (sqrt(sum / waveform.size).toFloat() * 3.2f).coerceIn(0f, 1f)
                    } else {
                        0.45f
                    }
                    lipSyncController.updateFromAmplitude(amp, progress)
                    delay(35L)
                }
                if (!done.isCompleted) done.complete(Unit)
                runCatching {
                    visualizer?.enabled = false
                    visualizer?.release()
                    player.stop()
                    player.release()
                }
            } finally {
                activeVisualizer = null
                activeMediaPlayer = null
                tempFile.delete()
            }
        }

    private suspend fun speakWithAndroidLocalTts(text: String, settings: AyraSettings) {
        val tts = androidTts
        if (tts == null || !androidTtsReady) {
            _status.value = _status.value.copy(
                localFemaleVoiceAvailable = false,
                localFemaleVoiceNotice = "ডিভাইসে Local Female TTS উপলব্ধ নয়।"
            )
            return
        }

        val chosenVoice = selectBestLocalFemaleVoice(settings.voiceLanguage)
        if (chosenVoice == null) {
            return
        }

        // Apply gentle feminine pitch & speed
        val isBangla = text.any { it in '\u0980'..'\u09FF' }
        val targetLocale = if (isBangla) Locale("bn", "BD") else Locale.US
        if (tts.isLanguageAvailable(targetLocale) >= TextToSpeech.LANG_AVAILABLE) {
            tts.language = targetLocale
        }
        tts.voice = chosenVoice
        tts.setSpeechRate(settings.voiceSpeed)
        tts.setPitch(1.08f)

        val done = CompletableDeferred<Unit>()
        val utteranceId = UUID.randomUUID().toString()
        val estDurationMs = (text.length * 68L / settings.voiceSpeed).toLong().coerceIn(800L, 28000L)

        var cadenceJob: Job? = null
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                if (id != utteranceId) return
                cadenceJob = scope.launch(Dispatchers.Default) {
                    val startMs = System.currentTimeMillis()
                    while (isActive && !done.isCompleted && !isStoppedManually) {
                        val elapsed = (System.currentTimeMillis() - startMs).toFloat()
                        val progress = (elapsed / estDurationMs).coerceIn(0f, 0.99f)
                        // Speech envelope modulated with syllable cadence
                        val syllablePulse = (0.45f + 0.45f * kotlin.math.sin(elapsed / 55f) *
                            kotlin.math.cos(elapsed / 125f)).coerceIn(0.15f, 0.95f)
                        lipSyncController.updateFromAmplitude(syllablePulse, progress)
                        delay(33L)
                    }
                }
            }

            override fun onDone(id: String?) {
                if (id == utteranceId && !done.isCompleted) done.complete(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && !done.isCompleted) done.complete(Unit)
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && !done.isCompleted) done.complete(Unit)
            }
        })

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.voiceVolume)
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        done.await()
        cadenceJob?.cancel()
    }

    fun stopSpeaking() {
        isStoppedManually = true
        playbackJob?.cancel()
        runCatching {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null

        runCatching {
            activeVisualizer?.enabled = false
            activeVisualizer?.release()
            activeMediaPlayer?.stop()
            activeMediaPlayer?.release()
        }
        activeVisualizer = null
        activeMediaPlayer = null

        runCatching { androidTts?.stop() }
        lipSyncController.stopSpeaking()
    }

    private fun detectLanguageCode(text: String, pref: VoiceLanguage): String {
        return when (pref) {
            VoiceLanguage.ENGLISH -> "en"
            VoiceLanguage.BENGALI -> "bn"
            VoiceLanguage.AUTO -> {
                val hasBengali = text.any { it in '\u0980'..'\u09FF' }
                if (hasBengali) "bn" else "en"
            }
        }
    }

    private fun cleanTextForSpeech(raw: String): String {
        return raw
            .replace(Regex("\\[ACTION:\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("\\[MEMORY:\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun release() {
        stopSpeaking()
        lipSyncController.release()
        runCatching { androidTts?.shutdown() }
    }
}
