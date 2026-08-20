package com.example.fxmusicplayer.playback

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PtBrVoiceAcousticTest {
    @Test
    fun synthesizeInstalledOfflineBrazilianVoices() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engineRef = AtomicReference<TextToSpeech>()
        val initStatus = AtomicInteger(TextToSpeech.ERROR)
        val initLatch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            lateinit var created: TextToSpeech
            created = TextToSpeech(context) { status ->
                engineRef.set(created)
                initStatus.set(status)
                initLatch.countDown()
            }
        }

        assertTrue("The device TTS engine did not initialize", initLatch.await(20, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.SUCCESS, initStatus.get())
        val engine = requireNotNull(engineRef.get())
        try {
            val voices = engine.voices
                .orEmpty()
                .filter { voice ->
                    !voice.isNetworkConnectionRequired &&
                        voice.locale.language == "pt" &&
                        voice.locale.country == "BR"
                }
                .sortedBy { it.name }
            assertTrue("No offline pt-BR voice is installed", voices.isNotEmpty())

            val sampleDir = File(requireNotNull(context.getExternalFilesDir(null)), "tts-voice-samples")
                .apply { mkdirs() }
            voices.forEachIndexed { index, voice ->
                val utteranceId = "pt-br-$index"
                val completionLatch = CountDownLatch(1)
                val succeeded = AtomicReference(false)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) = Unit
                    override fun onDone(id: String) {
                        if (id == utteranceId) {
                            succeeded.set(true)
                            completionLatch.countDown()
                        }
                    }

                    @Deprecated("Required for compatibility")
                    override fun onError(id: String) {
                        if (id == utteranceId) completionLatch.countDown()
                    }

                    override fun onError(id: String, errorCode: Int) {
                        if (id == utteranceId) completionLatch.countDown()
                    }
                })
                assertEquals(TextToSpeech.SUCCESS, engine.setVoice(voice))
                val output = File(sampleDir, "${voice.name}.wav")
                assertEquals(
                    TextToSpeech.SUCCESS,
                    engine.synthesizeToFile(SAMPLE_TEXT, Bundle(), output, utteranceId),
                )
                assertTrue(
                    "Timed out synthesizing ${voice.name}",
                    completionLatch.await(30, TimeUnit.SECONDS),
                )
                assertTrue("Synthesis failed for ${voice.name}", succeeded.get())
                assertTrue("Empty sample for ${voice.name}", output.length() > 0L)
                Log.i(TAG, "Sample name=${voice.name} file=${output.absolutePath}")
            }
        } finally {
            engine.stop()
            engine.shutdown()
        }
    }

    private companion object {
        const val TAG = "PtBrVoiceAcousticTest"
        const val SAMPLE_TEXT =
            "Olá. Você está ouvindo o FX Player. Uma experiência musical feita para funcionar totalmente offline."
    }
}
