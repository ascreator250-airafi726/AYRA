package com.example.data.remote

import com.example.domain.model.ApiTestResult
import com.example.domain.model.FemaleVoiceOption
import com.example.domain.model.VoiceProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class ElevenLabsTtsClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun testConnection(apiKey: String): ApiTestResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ApiTestResult(false, "ElevenLabs API Key খালি রয়েছে।")
        }
        try {
            val req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/voices")
                .addHeader("xi-api-key", apiKey.trim())
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiTestResult(
                        false,
                        "ElevenLabs সংযোগ ব্যর্থ (HTTP ${resp.code})। API Key যাচাই করুন।"
                    )
                }
                val parsed = parseFemaleVoices(raw)
                val voices = if (parsed.isNotEmpty()) parsed else CURATED_FEMALE_VOICES
                ApiTestResult(
                    success = true,
                    message = "ElevenLabs সংযুক্ত হয়েছে (${voices.size}টি Female Voice পাওয়া গেছে)।",
                    discoveredVoices = voices
                )
            }
        } catch (e: SocketTimeoutException) {
            ApiTestResult(false, "ElevenLabs সংযোগ টাইমআউট হয়েছে।")
        } catch (e: IOException) {
            ApiTestResult(false, "ElevenLabs নেটওয়ার্ক সমস্যা: ${e.localizedMessage ?: "সংযোগ ব্যর্থ"}")
        } catch (e: Exception) {
            ApiTestResult(false, "ElevenLabs ত্রুটি: ${e.localizedMessage ?: "অজানা"}")
        }
    }

    suspend fun synthesizeSpeech(
        apiKey: String,
        text: String,
        voiceId: String,
        speed: Float
    ): TtsSynthesisResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext TtsSynthesisResult(false, errorMessage = "ElevenLabs API Key নেই।")
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext TtsSynthesisResult(false, errorMessage = "খালি টেক্সট।")
        }
        val targetVoice = voiceId.ifBlank { CURATED_FEMALE_VOICES.first().id }

        val payload = JSONObject().apply {
            put("text", cleanText)
            put("model_id", "eleven_multilingual_v2")
            put("voice_settings", JSONObject().apply {
                put("stability", 0.52)
                put("similarity_boost", 0.78)
                put("style", 0.35)
                put("use_speaker_boost", true)
                put("speed", speed.coerceIn(0.7f, 1.2f))
            })
        }

        // First try raw PCM 24kHz for zero-overhead AudioTrack lip sync; fallback to mp3 if restricted by tier
        val pcmReq = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$targetVoice?output_format=pcm_24000")
            .addHeader("xi-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            client.newCall(pcmReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        return@withContext TtsSynthesisResult(
                            success = true,
                            pcmBytes = bytes,
                            sampleRate = 24000
                        )
                    }
                } else if (resp.code != 403 && resp.code != 400) {
                    val err = resp.body?.string().orEmpty().take(120)
                    return@withContext TtsSynthesisResult(
                        false,
                        errorMessage = "ElevenLabs TTS ব্যর্থ (HTTP ${resp.code}): $err"
                    )
                }
            }

            // Tier fallback to MP3 44.1kHz
            val mp3Req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$targetVoice?output_format=mp3_44100_128")
                .addHeader("xi-api-key", apiKey.trim())
                .addHeader("Accept", "audio/mpeg")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(mp3Req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(120)
                    return@withContext TtsSynthesisResult(
                        false,
                        errorMessage = "ElevenLabs MP3 TTS ব্যর্থ (HTTP ${resp.code}): $err"
                    )
                }
                val bytes = resp.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    return@withContext TtsSynthesisResult(false, errorMessage = "ElevenLabs থেকে খালি অডিও এসেছে।")
                }
                TtsSynthesisResult(success = true, mp3Bytes = bytes)
            }
        } catch (e: SocketTimeoutException) {
            TtsSynthesisResult(false, errorMessage = "ElevenLabs TTS টাইমআউট হয়েছে।")
        } catch (e: IOException) {
            TtsSynthesisResult(false, errorMessage = "ElevenLabs নেটওয়ার্ক ত্রুটি: ${e.localizedMessage}")
        } catch (e: Exception) {
            TtsSynthesisResult(false, errorMessage = "ElevenLabs ত্রুটি: ${e.localizedMessage}")
        }
    }

    private fun parseFemaleVoices(rawJson: String): List<FemaleVoiceOption> {
        val result = mutableListOf<FemaleVoiceOption>()
        runCatching {
            val voicesArr = JSONObject(rawJson).optJSONArray("voices") ?: JSONArray()
            for (i in 0 until voicesArr.length()) {
                val obj = voicesArr.optJSONObject(i) ?: continue
                val id = obj.optString("voice_id")
                val name = obj.optString("name")
                val labels = obj.optJSONObject("labels")
                val gender = labels?.optString("gender", "")?.lowercase().orEmpty()
                val desc = labels?.optString("description", "")?.ifBlank {
                    obj.optString("description", "")
                }.orEmpty()

                val isExplicitlyMale = gender == "male" ||
                    Regex("\\b(male|man|boy|masculine)\\b").containsMatchIn("$name $desc".lowercase())
                val isFemale = gender == "female" ||
                    Regex("\\b(female|woman|girl|soft|gentle|sarah|rachel|aria|bella|alice|lily|jessica)\\b")
                        .containsMatchIn("$name $desc".lowercase())

                if (id.isNotBlank() && name.isNotBlank() && !isExplicitlyMale && isFemale) {
                    result.add(
                        FemaleVoiceOption(
                            id = id,
                            name = name,
                            provider = VoiceProviderType.ELEVENLABS,
                            description = desc.ifBlank { "Multilingual Female Voice" }
                        )
                    )
                }
            }
        }
        return result.take(25)
    }

    companion object {
        val CURATED_FEMALE_VOICES = listOf(
            FemaleVoiceOption(
                id = "EXAVITQu4vr4xnSDxMaL",
                name = "Sarah — Soft Natural Female",
                provider = VoiceProviderType.ELEVENLABS,
                description = "Warm conversational multilingual female voice"
            ),
            FemaleVoiceOption(
                id = "9BWtsMINqrJLrRacOk9x",
                name = "Aria — Expressive Assistant",
                provider = VoiceProviderType.ELEVENLABS,
                description = "Clear expressive voice with natural pauses"
            ),
            FemaleVoiceOption(
                id = "21m00Tcm4TlvDq8ikWAM",
                name = "Rachel — Calm Friendly",
                provider = VoiceProviderType.ELEVENLABS,
                description = "Calm, articulate female voice"
            ),
            FemaleVoiceOption(
                id = "pFZP5JQG7iQjIQuC4Bku",
                name = "Lily — Velvety Female",
                provider = VoiceProviderType.ELEVENLABS,
                description = "Gentle warm female tone"
            )
        )
    }
}
