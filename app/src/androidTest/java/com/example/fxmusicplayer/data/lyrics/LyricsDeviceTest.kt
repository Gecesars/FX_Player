package com.example.fxmusicplayer.data.lyrics

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fxmusicplayer.data.MusicRepository
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsDeviceTest {
    @Test
    fun fetchesAndCachesSynchronizedLyricsForRealDeviceTrack() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val track = MusicRepository(context).loadTracks().first {
            it.displayName == "03-Tempo Perdido - Legião Urbana - Best Of [Part 01].mp3"
        }
        val repository = LyricsRepository(context)

        repository.ensureLyrics(track, deepSeekApiKey = "", force = true)
        val document = withTimeout(45_000L) {
            repository.observe(track.editorialKey).filterNotNull().first {
                it.status != LyricsStatus.LOADING
            }
        }

        assertEquals(LyricsStatus.READY, document.status)
        assertTrue(document.hasLyrics)
        assertTrue(document.isSynchronized)
        assertEquals("LRCLIB", document.provider)
    }

    @Test
    fun protectsDeepSeekKeyWithAndroidKeystore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DeepSeekApiKeyStore(context)
        try {
            store.save("sk-device-test-only")
            assertEquals("sk-device-test-only", store.load())
        } finally {
            store.clear()
        }
        assertEquals("", store.load())
    }
}
