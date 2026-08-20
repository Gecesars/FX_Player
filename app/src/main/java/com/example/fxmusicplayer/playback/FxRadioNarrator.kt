package com.example.fxmusicplayer.playback

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.net.toUri
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class FxRadioNarrator(context: Context) {
    private val cacheDir = File(context.applicationContext.cacheDir, "radio_tts").apply { mkdirs() }
    private val callbacks = ConcurrentHashMap<String, (android.net.Uri?) -> Unit>()
    private var ready = false
    private var engine: TextToSpeech? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            val tts = engine ?: return@TextToSpeech
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            val availableVoices = tts.voices.orEmpty()
            val selectedCandidate = OfflineTtsVoiceSelector.selectBrazilianFemale(
                availableVoices.map { voice ->
                    OfflineTtsVoiceCandidate(
                        name = voice.name,
                        language = voice.locale.language,
                        country = voice.locale.country,
                        networkRequired = voice.isNetworkConnectionRequired,
                        installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features,
                        quality = voice.quality,
                        latency = voice.latency,
                    )
                },
            )
            val offlineVoice = selectedCandidate?.let { candidate ->
                availableVoices.firstOrNull { voice -> voice.name == candidate.name }
            }
            if (offlineVoice != null && tts.setVoice(offlineVoice) == TextToSpeech.SUCCESS) {
                tts.setSpeechRate(BRAZILIAN_NARRATION_RATE)
                tts.setPitch(NATURAL_PITCH)
                ready = true
                Log.i(
                    TAG,
                    "Using offline Brazilian narration voice name=${offlineVoice.name} " +
                        "locale=${offlineVoice.locale.toLanguageTag()}",
                )
            } else {
                Log.w(TAG, "No installed offline Brazilian narration voice is available")
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onDone(utteranceId: String) = complete(utteranceId, true)
                @Deprecated("Deprecated by Android but required for compatibility")
                override fun onError(utteranceId: String) = complete(utteranceId, false)
                override fun onError(utteranceId: String, errorCode: Int) = complete(utteranceId, false)
            })
        }
    }

    fun synthesize(text: String, cacheKey: String, onResult: (android.net.Uri?) -> Unit) {
        val tts = engine
        if (!ready || tts == null || text.isBlank()) {
            onResult(null)
            return
        }
        pruneCache()
        val utteranceId = "radio-${cacheKey.take(24)}-${System.nanoTime()}"
        val target = File(cacheDir, "$utteranceId.wav")
        callbacks[utteranceId] = { uri -> onResult(uri) }
        val result = tts.synthesizeToFile(text, Bundle(), target, utteranceId)
        if (result != TextToSpeech.SUCCESS) complete(utteranceId, false)
    }

    fun release() {
        callbacks.values.forEach { it(null) }
        callbacks.clear()
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
    }

    private fun complete(utteranceId: String, success: Boolean) {
        val callback = callbacks.remove(utteranceId) ?: return
        val target = File(cacheDir, "$utteranceId.wav")
        callback(target.takeIf { success && it.isFile && it.length() > 0L }?.toUri())
    }

    private fun pruneCache() {
        cacheDir.listFiles()?.sortedByDescending(File::lastModified)?.drop(MAX_CACHE_FILES)?.forEach { file ->
            runCatching { file.delete() }
        }
    }

    private companion object {
        const val TAG = "FxRadioNarrator"
        const val MAX_CACHE_FILES = 20
        const val BRAZILIAN_NARRATION_RATE = 0.96f
        const val NATURAL_PITCH = 1.0f
    }
}
