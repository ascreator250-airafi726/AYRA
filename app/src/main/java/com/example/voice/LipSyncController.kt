package com.example.voice

import com.example.domain.model.LipSyncState
import com.example.domain.model.Viseme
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
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Coordinates real-time audio-amplitude and Bengali/English phoneme-viseme synchronization
 * plus natural eye blinking for AYRA AI's live female character.
 */
class LipSyncController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(LipSyncState())
    val state: StateFlow<LipSyncState> = _state.asStateFlow()

    private var blinkJob: Job? = null
    private var visemeTimeline: List<Viseme> = emptyList()
    private var timelineIndex: Int = 0
    private var smoothedAmplitude: Float = 0f

    init {
        startNaturalBlinking()
    }

    private fun startNaturalBlinking() {
        blinkJob?.cancel()
        blinkJob = scope.launch {
            while (isActive) {
                delay(Random.nextLong(2600L, 5200L))
                _state.value = _state.value.copy(isBlinking = true)
                delay(135L)
                _state.value = _state.value.copy(isBlinking = false)
                if (Random.nextFloat() < 0.22f) {
                    delay(180L)
                    _state.value = _state.value.copy(isBlinking = true)
                    delay(120L)
                    _state.value = _state.value.copy(isBlinking = false)
                }
            }
        }
    }

    fun prepareUtterance(text: String) {
        visemeTimeline = textToVisemes(text)
        timelineIndex = 0
        smoothedAmplitude = 0f
    }

    fun updateFromPcmChunk(pcm16Le: ByteArray, offset: Int, length: Int, progressFraction: Float) {
        val sampleCount = length / 2
        if (sampleCount <= 0) return
        var sumSq = 0.0
        var i = offset
        val end = minOf(offset + length - 1, pcm16Le.size - 1)
        while (i < end) {
            val lo = pcm16Le[i].toInt() and 0xFF
            val hi = pcm16Le[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sumSq += norm * norm
            i += 2
        }
        val rms = sqrt(sumSq / sampleCount).toFloat()
        val scaledAmp = (rms * 4.2f).coerceIn(0f, 1f)
        updateFrame(scaledAmp, progressFraction)
    }

    fun updateFromAmplitude(rawAmplitude: Float, progressFraction: Float) {
        updateFrame(rawAmplitude.coerceIn(0f, 1f), progressFraction)
    }

    private fun updateFrame(targetAmp: Float, progressFraction: Float) {
        // Smooth exponential attack/release for organic lip motion
        val alpha = if (targetAmp > smoothedAmplitude) 0.55f else 0.35f
        smoothedAmplitude = smoothedAmplitude + alpha * (targetAmp - smoothedAmplitude)

        val viseme = if (smoothedAmplitude < 0.06f) {
            Viseme.CLOSED
        } else if (visemeTimeline.isNotEmpty()) {
            val idx = (progressFraction.coerceIn(0f, 0.999f) * visemeTimeline.size).toInt()
            visemeTimeline[idx]
        } else {
            Viseme.SLIGHT
        }

        val (targetOpen, targetWidth) = when (viseme) {
            Viseme.CLOSED -> 0.0f to 1.0f
            Viseme.LABIODENTAL -> 0.22f to 0.96f
            Viseme.SLIGHT -> 0.42f to 1.04f
            Viseme.SMILE -> 0.34f to 1.14f
            Viseme.ROUND -> 0.65f to 0.78f
            Viseme.WIDE -> 0.92f to 1.06f
        }

        val dynamicOpen = (targetOpen * (0.35f + 0.85f * smoothedAmplitude)).coerceIn(0f, 1f)

        _state.value = _state.value.copy(
            amplitude = smoothedAmplitude,
            viseme = viseme,
            openness = dynamicOpen,
            widthScale = targetWidth,
            isSpeaking = true
        )
    }

    fun stopSpeaking() {
        smoothedAmplitude = 0f
        visemeTimeline = emptyList()
        _state.value = _state.value.copy(
            amplitude = 0f,
            viseme = Viseme.CLOSED,
            openness = 0f,
            widthScale = 1f,
            isSpeaking = false
        )
    }

    private fun textToVisemes(text: String): List<Viseme> {
        val list = mutableListOf<Viseme>()
        for (ch in text.lowercase()) {
            val v = when (ch) {
                ' ', ',', '.', '।', '?', '!', '\n' -> Viseme.CLOSED
                // Bilabials (lips press together)
                'p', 'b', 'm', 'প', 'ফ', 'ব', 'ভ', 'ম' -> Viseme.CLOSED
                // Labiodentals
                'f', 'v' -> Viseme.LABIODENTAL
                // Wide open vowels (আ, অ, a)
                'a', 'আ', 'অ', 'া' -> Viseme.WIDE
                // Rounded vowels (উ, ও, ওকার, u, o)
                'o', 'u', 'w', 'উ', 'ঊ', 'ও', 'ঔ', 'ু', 'ূ', 'ো', 'ৌ' -> Viseme.ROUND
                // Smile vowels (ই, এ, e, i)
                'e', 'i', 'y', 'ই', 'ঈ', 'এ', 'ঐ', 'ি', 'ী', 'ে', 'ৈ' -> Viseme.SMILE
                else -> if (abs(ch.code) % 3 == 0) Viseme.WIDE else Viseme.SLIGHT
            }
            list.add(v)
        }
        if (list.isEmpty()) list.add(Viseme.SLIGHT)
        return list
    }

    fun release() {
        blinkJob?.cancel()
    }
}
