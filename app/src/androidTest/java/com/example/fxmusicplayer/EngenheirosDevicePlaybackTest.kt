package com.example.fxmusicplayer

import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class EngenheirosDevicePlaybackTest {
    @Test
    fun playsTwelveSecondsFromTwelveRepresentativeTracks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val tracks = loadCollectionTracks()

        assumeTrue("Coleção dos Engenheiros não instalada neste aparelho", tracks.isNotEmpty())
        assertEquals("A coleção deduplicada deve ter 215 faixas", 215, tracks.size)

        val eligible = tracks.filter { it.durationMs >= MINIMUM_TRACK_DURATION_MS }
        val samples = linkedMapOf<Long, DeviceTrack>()
        eligible.firstOrNull { it.displayName.startsWith("Negro Amor__android_") }
            ?.let { samples[it.id] = it }
        eligible.firstOrNull { it.mimeType == "audio/mpeg" }
            ?.let { samples[it.id] = it }
        eligible.distinctBy { it.album }.forEach { track ->
            if (samples.size < SAMPLE_COUNT) samples[track.id] = track
        }
        eligible.forEach { track ->
            if (samples.size < SAMPLE_COUNT) samples[track.id] = track
        }
        assertEquals("Não foi possível selecionar a amostra", SAMPLE_COUNT, samples.size)

        val playerReference = AtomicReference<ExoPlayer>()
        instrumentation.runOnMainSync {
            playerReference.set(ExoPlayer.Builder(context).build())
        }
        val player = playerReference.get()

        try {
            samples.values.forEachIndexed { index, track ->
                playAndValidate(instrumentation, player, track, index + 1)
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    private fun loadCollectionTracks(): List<DeviceTrack> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val result = mutableListOf<DeviceTrack>()
        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.RELATIVE_PATH} = ?",
            arrayOf(COLLECTION_PATH),
            "${MediaStore.Audio.Media.ALBUM} COLLATE NOCASE, " +
                "${MediaStore.Audio.Media.TRACK}, ${MediaStore.Audio.Media.TITLE} COLLATE NOCASE",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                result += DeviceTrack(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = cursor.getString(titleColumn).orEmpty(),
                    album = cursor.getString(albumColumn).orEmpty(),
                    durationMs = cursor.getLong(durationColumn),
                    mimeType = cursor.getString(mimeColumn).orEmpty(),
                    displayName = cursor.getString(nameColumn).orEmpty(),
                )
            }
        }
        return result
    }

    private fun playAndValidate(
        instrumentation: android.app.Instrumentation,
        player: ExoPlayer,
        track: DeviceTrack,
        sampleNumber: Int,
    ) {
        val ready = CountDownLatch(1)
        val failure = AtomicReference<PlaybackException?>()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) ready.countDown()
            }

            override fun onPlayerError(error: PlaybackException) {
                failure.set(error)
                ready.countDown()
            }
        }

        instrumentation.runOnMainSync {
            player.addListener(listener)
            player.setMediaItem(MediaItem.fromUri(track.uri))
            player.prepare()
            player.play()
        }
        assertTrue(
            "Faixa não ficou pronta: ${track.title}",
            ready.await(READY_TIMEOUT_SECONDS, TimeUnit.SECONDS),
        )
        assertNull("Erro ao preparar ${track.title}", failure.get())

        val startPosition = AtomicLong()
        instrumentation.runOnMainSync { startPosition.set(player.currentPosition) }
        Thread.sleep(PLAYBACK_WINDOW_MS)

        val endPosition = AtomicLong()
        val isPlaying = AtomicBoolean()
        val playerError = AtomicReference<PlaybackException?>()
        instrumentation.runOnMainSync {
            endPosition.set(player.currentPosition)
            isPlaying.set(player.isPlaying)
            playerError.set(player.playerError)
            player.pause()
            player.removeListener(listener)
        }
        val advancedMs = endPosition.get() - startPosition.get()
        assertNull("Erro durante ${track.title}", playerError.get())
        assertTrue("Reprodução parou em ${track.title}", isPlaying.get())
        assertTrue(
            "${track.title} avançou somente ${advancedMs}ms",
            advancedMs >= MINIMUM_ADVANCE_MS,
        )
        Log.i(
            TAG,
            "PASS $sampleNumber/$SAMPLE_COUNT: ${track.title} | ${track.album} | " +
                "${track.mimeType} | advanced=${advancedMs}ms",
        )
    }

    private data class DeviceTrack(
        val id: Long,
        val uri: Uri,
        val title: String,
        val album: String,
        val durationMs: Long,
        val mimeType: String,
        val displayName: String,
    )

    private companion object {
        const val TAG = "EngenheirosPlaybackTest"
        const val COLLECTION_PATH = "Music/FXMusicPlayer/Engenheiros_do_Hawaii/"
        const val SAMPLE_COUNT = 12
        const val MINIMUM_TRACK_DURATION_MS = 30_000L
        const val READY_TIMEOUT_SECONDS = 20L
        const val PLAYBACK_WINDOW_MS = 12_250L
        const val MINIMUM_ADVANCE_MS = 11_000L
    }
}
