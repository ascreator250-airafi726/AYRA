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

data class TtsSynthesisResult(
    val success: Boolean,
    val pcmBytes: ByteArray? = null,
    val mp3Bytes: ByteArray? = null,
    val sampleRate: Int = 24000,
    val errorMessage: String? = null
)

class CartesiaTtsClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun testConnection(apiKey: String): ApiTestResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ApiTestResult(false, "Cartesia API Key খালি রয়েছে।")
        }
        try {
            val req = Request.Builder()
                .url("https://api.cartesia.ai/voices")
                .addHeader("X-API-Key", apiKey.trim())
                .addHeader("Cartesia-Version", CARTESIA_VERSION)
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiTestResult(
                        false,
                        "Cartesia সংযোগ ব্যর্থ (HTTP ${resp.code})। API Key যাচাই করুন।"
                    )
                }
                val parsed = parseFemaleVoices(raw)
                val voices = if (parsed.isNotEmpty()) parsed else CURATED_FEMALE_VOICES
                ApiTestResult(
                    success = true,
                    message = "Cartesia AI সংযুক্ত হয়েছে (${voices.size}টি Female Voice প্রস্তুত)।",
                    discoveredVoices = voices
                )
            }
        } catch (e: SocketTimeoutException) {
            ApiTestResult(false, "Cartesia সংযোগ টাইমআউট হয়েছে।")
        } catch (e: IOException) {
            ApiTestResult(false, "Cartesia নেটওয়ার্ক সমস্যা: ${e.localizedMessage ?: "সংযোগ ব্যর্থ"}")
        } catch (e: Exception) {
            ApiTestResult(false, "Cartesia ত্রুটি: ${e.localizedMessage ?: "অজানা"}")
        }
    }

    suspend fun synthesizePcm(
        apiKey: String,
        text: String,
        voiceId: String,
        speed: Float,
        languageCode: String
    ): TtsSynthesisResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext TtsSynthesisResult(false, errorMessage = "Cartesia API Key নেই।")
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext TtsSynthesisResult(false, errorMessage = "খালি টেক্সট।")
        }

        val speedTag = when {
            speed < 0.85f -> "slow"
            speed > 1.18f -> "fast"
            else -> "normal"
        }

        val payload = JSONObject().apply {
            put("model_id", "sonic-2")
            put("transcript", cleanText)
            put("voice", JSONObject().apply {
                put("mode", "id")
                put("id", voiceId.ifBlank { CURATED_FEMALE_VOICES.first().id })
                put("__experimental_controls", JSONObject().apply {
                    put("speed", speedTag)
                })
            })
            put("language", languageCode)
            put("output_format", JSONObject().apply {
                put("container", "raw")
                put("encoding", "pcm_s16le")
                put("sample_rate", 24000)
            })
        }

        val req = Request.Builder()
            .url("https://api.cartesia.ai/tts/bytes")
            .addHeader("X-API-Key", apiKey.trim())
            .addHeader("Cartesia-Version", CARTESIA_VERSION)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(120)
                    return@withContext TtsSynthesisResult(
                        false,
                        errorMessage = "Cartesia TTS ব্যর্থ (HTTP ${resp.code}): $err"
                    )
                }
                val bytes = resp.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    return@withContext TtsSynthesisResult(false, errorMessage = "Cartesia থেকে খালি অডিও এসেছে।")
                }
                TtsSynthesisResult(success = true, pcmBytes = bytes, sampleRate = 24000)
            }
        } catch (e: SocketTimeoutException) {
            TtsSynthesisResult(false, errorMessage = "Cartesia TTS টাইমআউট হয়েছে।")
        } catch (e: IOException) {
            TtsSynthesisResult(false, errorMessage = "Cartesia নেটওয়ার্ক ত্রুটি: ${e.localizedMessage}")
        } catch (e: Exception) {
            TtsSynthesisResult(false, errorMessage = "Cartesia ত্রুটি: ${e.localizedMessage}")
        }
    }

    private fun parseFemaleVoices(rawJson: String): List<FemaleVoiceOption> {
        val result = mutableListOf<FemaleVoiceOption>()
        runCatching {
            val array = if (rawJson.trimStart().startsWith("[")) {
                JSONArray(rawJson)
            } else {
                JSONObject(rawJson).optJSONArray("data") ?: JSONArray()
            }
            for (i in 0 until array.length()) {
                val v = array.optJSONObject(i) ?: continue
                val id = v.optString("id")
                val name = v.optString("name")
                val desc = v.optString("description", "")
                val gender = v.optString("gender", "").lowercase()
                val textCheck = "$name $desc $gender".lowercase()

                // Strictly exclude male voices; include explicit female or cloned/feminine voices
                val looksMale = Regex("\\b(male|man|boy|gentleman|masculine|baritone|bass)\\b")
                    .containsMatchIn(textCheck)
                val looksFemale = gender == "feminine" || gender == "female" ||
                    Regex("\\b(female|woman|girl|feminine|lady|soft|warm|ayra)\\b")
                        .containsMatchIn(textCheck)

                if (id.isNotBlank() && name.isNotBlank() && !looksMale && looksFemale) {
                    result.add(
                        FemaleVoiceOption(
                            id = id,
                            name = name,
                            provider = VoiceProviderType.CARTESIA,
                            description = desc.ifBlank { "Natural Female Voice" }
                        )
                    )
                }
            }
        }
        return result.take(25)
    }

    companion object {
        private const val CARTESIA_VERSION = "2024-06-10"

        val CURATED_FEMALE_VOICES = listOf(
            FemaleVoiceOption(
                id = "f786b574-daa5-4673-aa0c-cbe3e8534c02",
                name = "Katie — Warm Friendly Female",
                provider = VoiceProviderType.CARTESIA,
                description = "Soft, clear conversational female voice"
            ),
            FemaleVoiceOption(
                id = "694f9389-aac1-45b6-b726-9d9369183238",
                name = "Sarah — Expressive Assistant",
                provider = VoiceProviderType.CARTESIA,
                description = "Calm, expressive feminine assistant tone"
            ),
            FemaleVoiceOption(
                id = "e07c00bc-4134-4eae-9ea4-1a55fb45746b",
                name = "Brooke — Natural Multilingual",
                provider = VoiceProviderType.CARTESIA,
                description = "Smooth natural intonation and pacing"
            ),
            FemaleVoiceOption(
                id = "79a125e8-cd45-4c13-8a67-188112f4dd22",
                name = "British Lady — Gentle Clear",
                provider = VoiceProviderType.CARTESIA,
                description = "Clear articulated female voice"
            )
        )
    }
}
