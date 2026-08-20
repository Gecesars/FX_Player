package com.example.fxmusicplayer.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CuratedPlaylistDeviceTest {
    @Test
    fun allTenCuratedPlaylistsResolveToExactly120DeviceTracks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tracks = MusicRepository(context).loadTracks()
        val catalog = CuratedPlaylistCatalog(context)
        val resolutions = catalog.diagnose(tracks)
        val redundantTracks = tracks.filter {
            it.displayName.contains("Redundant", ignoreCase = true)
        }.joinToString("\n") {
            "DEVICE redundant: relative=${it.relativePath}; display=${it.displayName}; " +
                "size=${it.sizeBytes}; key=" +
                CuratedPlaylistCatalog.key("${it.relativePath}/${it.displayName}", it.sizeBytes)
        }
        val details = resolutions.joinToString("\n") { resolution ->
            "${resolution.name}: ${resolution.resolvedTrackIds.size}/" +
                "${resolution.expectedTrackCount}; missing=${resolution.missingKeys}; " +
                "ambiguous=${resolution.ambiguousKeys}"
        }
        val playlists = catalog.resolve(tracks)

        assertEquals(
            "$details\n$redundantTracks",
            (1..10).map { "$it -" },
            playlists.map { "${it.name.substringBefore(" -")} -" },
        )
        playlists.forEach { playlist ->
            assertEquals(playlist.name, 120, playlist.trackIds.size)
        }

        val store = PlaylistStore(context)
        store.syncCuratedPlaylists(playlists)
        val persisted = store.playlists.first()
            .filter { stored -> playlists.any { it.name == stored.name } }
            .sortedBy { it.name.substringBefore(" -").toIntOrNull() ?: Int.MAX_VALUE }
        assertEquals("playlists persistidas", playlists.map { it.name }, persisted.map { it.name })
        persisted.forEach { playlist ->
            assertEquals("${playlist.name} persistida", 120, playlist.trackIds.size)
        }
    }
}
