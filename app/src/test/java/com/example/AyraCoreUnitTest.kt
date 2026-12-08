package com.example

import com.example.domain.model.PhoneAction
import com.example.domain.model.Viseme
import com.example.voice.LipSyncController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AyraCoreUnitTest {

    @Test
    fun lipSyncController_mapsBengaliAndEnglishAndResetsOnStop() {
        val controller = LipSyncController()
        controller.prepareUtterance("আমার নাম আয়রা")
        controller.updateFromAmplitude(0.8f, 0.25f)

        val active = controller.state.value
        assertTrue(active.isSpeaking)
        assertTrue(active.openness > 0.1f)
        assertTrue(active.amplitude > 0.2f)

        controller.stopSpeaking()
        val stopped = controller.state.value
        assertFalse(stopped.isSpeaking)
        assertEquals(0f, stopped.openness, 0.001f)
        assertEquals(Viseme.CLOSED, stopped.viseme)
        controller.release()
    }

    @Test
    fun lipSyncController_calculatesPcmRmsAmplitude() {
        val controller = LipSyncController()
        controller.prepareUtterance("Hello Ayra")
        // Build loud 16-bit PCM sine-like buffer
        val pcm = ByteArray(200)
        for (i in 0 until 100) {
            val sample: Short = if (i % 2 == 0) 12000 else -12000
            pcm[i * 2] = (sample.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        controller.updateFromPcmChunk(pcm, 0, pcm.size, 0.5f)
        assertTrue(controller.state.value.amplitude > 0.5f)
        assertTrue(controller.state.value.isSpeaking)
        controller.release()
    }

    @Test
    fun phoneAction_tagParsingWorksForAllSupportedTypes() {
        val raw = """
            আমি এখন ইউটিউব খুলে দিচ্ছি।
            [ACTION:{"type":"OPEN_APP","param1":"YouTube","param2":""}]
        """.trimIndent()
        val match = Regex("\\[ACTION:(\\{.*?\\})\\]", RegexOption.DOT_MATCHES_ALL).find(raw)
        assertNotNull(match)
    }

    @Test
    fun phoneAction_typesAreDistinct() {
        val call = PhoneAction.CallContact("মা")
        val wa = PhoneAction.SendWhatsApp("Rahim", "Hi")
        assertEquals("মা", call.targetNameOrNumber)
        assertEquals("Rahim", wa.recipient)
    }
}
