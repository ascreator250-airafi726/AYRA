package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.domain.model.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SpeechRecognitionManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        language: VoiceLanguage,
        onSpeechFinished: (String) -> Unit,
        onError: (String, Boolean) -> Unit // message, isNoMatchOrTimeout
    ) {
        mainHandler.post {
            if (!isAvailable()) {
                onError("এই ডিভাইসে Speech Recognition সার্ভিস পাওয়া যায়নি।", false)
                return@post
            }

            destroyRecognizerInternal()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                    _partialText.value = ""
                }

                override fun onBeginningOfSpeech() {
                    _isListening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Map typical Android SpeechRecognizer RMS (-2..10 dB) to 0..1
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _rmsLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    val (msg, recoverable) = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH ->
                            "কথা পরিষ্কারভাবে বোঝা যায়নি। আবার বলুন।" to true
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "কোনো কথা শোনা যায়নি।" to true
                        SpeechRecognizer.ERROR_AUDIO ->
                            "মাইক্রোফোন অডিও সমস্যা হয়েছে।" to false
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "মাইক্রোফোন অনুমতি প্রয়োজন।" to false
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "স্পিচ রিকগনিশন নেটওয়ার্ক সমস্যা।" to false
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                            "স্পিচ রিকগনিশন ব্যস্ত আছে।" to true
                        else ->
                            "ভয়েস রিকগনিশন ত্রুটি ($error)।" to false
                    }
                    onError(msg, recoverable)
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    _partialText.value = best
                    if (best.isNotEmpty()) {
                        onSpeechFinished(best)
                    } else {
                        onError("কোনো কথা শনাক্ত করা যায়নি।", true)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        _partialText.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                // Give user natural pause room so AYRA never interrupts mid-sentence
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
            }

            runCatching {
                recognizer.startListening(intent)
                _isListening.value = true
            }.onFailure { err ->
                _isListening.value = false
                onError("মাইক্রোফোন চালু করা যায়নি: ${err.localizedMessage ?: "ত্রুটি"}", false)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            _isListening.value = false
            _rmsLevel.value = 0f
            runCatching { speechRecognizer?.stopListening() }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            destroyRecognizerInternal()
        }
    }

    private fun destroyRecognizerInternal() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun release() {
        cancelListening()
    }
}
