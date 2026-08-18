package com.example.fxmusicplayer.data

import android.content.Context
import com.example.fxmusicplayer.model.EditorialContext
import org.json.JSONObject
import java.util.Locale

/**
 * Conteúdo editorial empacotado no APK e disponível sem conexão. O catálogo
 * completo também inclui os arquivos bloqueados por DRM para manter o
 * inventário auditável; somente alvos reproduzíveis são indexados aqui.
 */
internal class EditorialCatalog(context: Context) {
    private val assets = context.applicationContext.assets

    private val tracksByName: Map<String, EditorialContext> by lazy(
        LazyThreadSafetyMode.SYNCHRONIZED,
    ) { loadTracks() }

    fun find(displayName: String): EditorialContext? =
        tracksByName[displayName.lowercase(Locale.ROOT)]

    private fun loadTracks(): Map<String, EditorialContext> = runCatching {
        val json = assets.open(FILE_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(json)
        val imageArray = root.getJSONArray("images")
        val sourceArray = root.getJSONArray("sources")
        val trackArray = root.getJSONArray("tracks")

        val images = buildMap {
            repeat(imageArray.length()) { index ->
                val item = imageArray.getJSONObject(index)
                put(item.cleanString("id"), item)
            }
        }
        val sources = buildMap {
            repeat(sourceArray.length()) { index ->
                val item = sourceArray.getJSONObject(index)
                put(item.cleanString("id"), item)
            }
        }

        buildMap(trackArray.length()) {
            repeat(trackArray.length()) { index ->
                val item = trackArray.getJSONObject(index)
                val targetName = item.cleanString("targetName")
                if (!item.optBoolean("playable", false) || targetName.isEmpty()) {
                    return@repeat
                }
                val image = images[item.cleanString("imageId")]
                val source = sources[item.cleanString("sourceId")]
                put(
                    targetName.lowercase(Locale.ROOT),
                    EditorialContext(
                        text = item.cleanString("text"),
                        sourceLabel = source?.cleanString("label").orEmpty(),
                        sourceUrl = source?.cleanString("url").orEmpty(),
                        imageAsset = image?.cleanString("asset").orEmpty(),
                        imageDescription = image?.cleanString("description").orEmpty(),
                        imageAttribution = image?.cleanString("attribution").orEmpty(),
                        imageSourceUrl = image?.cleanString("sourceUrl").orEmpty(),
                        hasEmbeddedArtwork = item.optBoolean("embeddedArtwork", false),
                        imageLocalPath = image?.cleanString("asset")
                            ?.takeIf(String::isNotBlank)
                            ?.let { "asset://$it" }
                            .orEmpty(),
                        imageLicense = image?.cleanString("license").orEmpty(),
                        imageLicenseUrl = image?.cleanString("licenseUrl").orEmpty(),
                        provider = "bundled",
                        factType = "curiosity",
                        confidence = 1.0,
                    ),
                )
            }
        }
    }.getOrDefault(emptyMap())

    private fun JSONObject.cleanString(name: String): String =
        optString(name, "").takeUnless { it == "null" }?.trim().orEmpty()

    private companion object {
        const val FILE_NAME = "editorial/music_context_catalog.json"
    }
}
