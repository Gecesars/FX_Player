package com.example.fxmusicplayer.data

import android.content.Context
import org.json.JSONObject
import java.util.Locale

internal data class InventoryTrack(
    val sourceId: String,
    val sourceMd5: String,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val genre: String,
    val composer: String,
    val year: Int,
    val track: Int,
    val disc: Int,
    val codec: String,
    val container: String,
    val compatibility: String,
    val ready: Boolean,
    val recoveredSecondsLost: Double,
)

/**
 * Catálogo técnico gerado no computador após a validação real dos arquivos.
 * O MediaStore continua sendo a fonte da biblioteca; este catálogo apenas
 * completa tags ausentes e mantém a rastreabilidade das conversões.
 */
internal class InventoryCatalog(context: Context) {
    private val assets = context.applicationContext.assets

    private val tracksByName: Map<String, InventoryTrack> by lazy(
        LazyThreadSafetyMode.SYNCHRONIZED,
    ) { loadTracks() }

    fun find(displayName: String): InventoryTrack? =
        tracksByName[displayName.lowercase(Locale.ROOT)]

    private fun loadTracks(): Map<String, InventoryTrack> = runCatching {
        val json = assets.open(FILE_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONObject(json).getJSONArray("tracks")
        buildMap(array.length()) {
            repeat(array.length()) { index ->
                val item = array.getJSONObject(index)
                val name = item.cleanString("name")
                if (name.isNotEmpty()) {
                    put(
                        name.lowercase(Locale.ROOT),
                        InventoryTrack(
                            sourceId = item.cleanString("sourceId"),
                            sourceMd5 = item.cleanString("sourceMd5"),
                            title = item.cleanString("title"),
                            artist = item.cleanString("artist"),
                            albumArtist = item.cleanString("albumArtist"),
                            album = item.cleanString("album"),
                            genre = item.cleanString("genre"),
                            composer = item.cleanString("composer"),
                            year = item.optInt("year", 0),
                            track = item.optInt("track", 0),
                            disc = item.optInt("disc", 0),
                            codec = item.cleanString("codec"),
                            container = item.cleanString("container"),
                            compatibility = item.cleanString("compatibility"),
                            ready = item.optBoolean("ready", false),
                            recoveredSecondsLost = item.optDouble(
                                "recoveredSecondsLost",
                                0.0,
                            ),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyMap())

    private fun JSONObject.cleanString(name: String): String =
        optString(name, "").takeUnless { it == "null" }?.trim().orEmpty()

    private companion object {
        const val FILE_NAME = "library_inventory.json"
    }
}
