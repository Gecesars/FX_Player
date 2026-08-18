package com.example.fxmusicplayer.data.editorial

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import com.example.fxmusicplayer.data.EditorialCatalog
import com.example.fxmusicplayer.model.EditorialContext
import com.example.fxmusicplayer.model.EditorialTrackDescriptor
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class EditorialRepository(
    context: Context,
    private val dao: EditorialDao = EditorialDatabase.get(context).editorialDao(),
) {
    private val applicationContext = context.applicationContext
    private val bundledCatalog = EditorialCatalog(applicationContext)
    private val imageStore = EditorialImageStore(applicationContext)

    fun observe(trackKey: String): Flow<EditorialContext?> = dao.observe(trackKey).map { row ->
        row?.toContext()
    }

    suspend fun get(trackKey: String): EditorialTrackWithImage? = dao.get(trackKey)

    /** Returns true when a constrained network job should be enqueued. */
    suspend fun ensureLocal(descriptor: EditorialTrackDescriptor): Boolean = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = dao.get(descriptor.trackKey)
        if (existing?.track?.status == EditorialStatus.READY.name && (
            existing.track.provider == PROVIDER_BUNDLED ||
                (existing.track.provider == PROVIDER_MUSICBRAINZ &&
                    now - existing.track.fetchedAt < REMOTE_TTL_MS)
            )
        ) {
            return@withContext false
        }
        if (existing?.track?.status == EditorialStatus.NOT_FOUND.name && now < existing.track.retryAfter) {
            return@withContext false
        }

        val bundled = bundledCatalog.find(descriptor.displayName)
        if (bundled != null) {
            val image = bundled.imageLocalPath.takeIf(String::isNotBlank)?.let { localPath ->
                EditorialImageEntity(
                    imageId = sha256(localPath),
                    localPath = localPath,
                    sourceUrl = bundled.imageSourceUrl,
                    description = bundled.imageDescription,
                    author = bundled.imageAttribution.substringBefore('/').trim(),
                    attribution = bundled.imageAttribution,
                    licenseName = bundled.imageLicense,
                    licenseUrl = bundled.imageLicenseUrl,
                    sha256 = "",
                    width = 0,
                    height = 0,
                    sizeBytes = 0,
                    fetchedAt = now,
                )
            }
            dao.upsertContent(
                descriptor.toEntity(
                    status = EditorialStatus.READY,
                    text = bundled.text,
                    factType = bundled.factType,
                    sourceLabel = bundled.sourceLabel,
                    sourceUrl = bundled.sourceUrl,
                    provider = PROVIDER_BUNDLED,
                    confidence = bundled.confidence,
                    imageId = image?.imageId,
                    hasEmbeddedArtwork = bundled.hasEmbeddedArtwork,
                    fetchedAt = now,
                ),
                image,
            )
            return@withContext false
        }

        val retainedImage = existing?.image ?: extractEmbeddedArtwork(descriptor)
        dao.upsertContent(
            descriptor.toEntity(
                status = EditorialStatus.QUEUED,
                text = existing?.track?.text.orEmpty(),
                factType = existing?.track?.factType.orEmpty().ifBlank { "metadata" },
                sourceLabel = existing?.track?.sourceLabel.orEmpty(),
                sourceUrl = existing?.track?.sourceUrl.orEmpty(),
                provider = existing?.track?.provider.orEmpty().ifBlank { PROVIDER_LOCAL },
                confidence = existing?.track?.confidence ?: 0.0,
                imageId = retainedImage?.imageId,
                hasEmbeddedArtwork = retainedImage != null,
                fetchedAt = existing?.track?.fetchedAt ?: 0L,
                attemptCount = existing?.track?.attemptCount ?: 0,
            ),
            retainedImage,
        )
        true
    }

    suspend fun markLoading(descriptor: EditorialTrackDescriptor, attempt: Int) {
        val existing = dao.get(descriptor.trackKey)
        dao.upsertTrack(
            descriptor.toEntity(
                status = EditorialStatus.LOADING,
                text = existing?.track?.text.orEmpty(),
                factType = existing?.track?.factType.orEmpty().ifBlank { "metadata" },
                sourceLabel = existing?.track?.sourceLabel.orEmpty(),
                sourceUrl = existing?.track?.sourceUrl.orEmpty(),
                provider = existing?.track?.provider.orEmpty().ifBlank { PROVIDER_LOCAL },
                confidence = existing?.track?.confidence ?: 0.0,
                imageId = existing?.image?.imageId,
                hasEmbeddedArtwork = existing?.track?.hasEmbeddedArtwork ?: false,
                fetchedAt = existing?.track?.fetchedAt ?: 0L,
                attemptCount = attempt,
            ),
        )
    }

    suspend fun saveRemote(
        descriptor: EditorialTrackDescriptor,
        result: RemoteEditorialResult,
        image: EditorialImageEntity?,
        attempt: Int,
    ) {
        val current = dao.get(descriptor.trackKey)
        val selectedImage = image ?: current?.image
        val now = System.currentTimeMillis()
        dao.upsertContent(
            descriptor.toEntity(
                status = EditorialStatus.READY,
                text = result.text,
                factType = result.factType,
                sourceLabel = result.sourceLabel,
                sourceUrl = result.sourceUrl,
                provider = result.provider,
                confidence = result.confidence,
                imageId = selectedImage?.imageId,
                hasEmbeddedArtwork = current?.track?.hasEmbeddedArtwork ?: false,
                fetchedAt = now,
                attemptCount = attempt,
            ),
            image,
        )
    }

    suspend fun markNotFound(descriptor: EditorialTrackDescriptor, attempt: Int) {
        val now = System.currentTimeMillis()
        val current = dao.get(descriptor.trackKey)
        dao.upsertTrack(
            descriptor.toEntity(
                status = EditorialStatus.NOT_FOUND,
                text = current?.track?.text.orEmpty(),
                factType = current?.track?.factType.orEmpty().ifBlank { "metadata" },
                sourceLabel = current?.track?.sourceLabel.orEmpty(),
                sourceUrl = current?.track?.sourceUrl.orEmpty(),
                provider = current?.track?.provider.orEmpty().ifBlank { PROVIDER_MUSICBRAINZ },
                confidence = current?.track?.confidence ?: 0.0,
                imageId = current?.image?.imageId,
                hasEmbeddedArtwork = current?.track?.hasEmbeddedArtwork ?: false,
                fetchedAt = now,
                retryAfter = now + NEGATIVE_CACHE_MS,
                attemptCount = attempt,
            ),
        )
    }

    suspend fun markError(descriptor: EditorialTrackDescriptor, attempt: Int, message: String) {
        val current = dao.get(descriptor.trackKey) ?: return
        dao.updateFetchState(
            trackKey = descriptor.trackKey,
            status = EditorialStatus.ERROR.name,
            fetchedAt = System.currentTimeMillis(),
            retryAfter = 0L,
            attemptCount = attempt,
            lastError = message.take(500),
        )
    }

    suspend fun saveRemoteImage(candidate: RemoteImageCandidate): EditorialImageEntity =
        imageStore.download(candidate)

    private fun extractEmbeddedArtwork(descriptor: EditorialTrackDescriptor): EditorialImageEntity? {
        if (descriptor.contentUri.isBlank()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(applicationContext, descriptor.contentUri.toUri())
            val bytes = retriever.embeddedPicture ?: return null
            imageStore.saveEmbedded(descriptor.trackKey, bytes)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun EditorialTrackDescriptor.toEntity(
        status: EditorialStatus,
        text: String,
        factType: String,
        sourceLabel: String,
        sourceUrl: String,
        provider: String,
        confidence: Double,
        imageId: String?,
        hasEmbeddedArtwork: Boolean,
        fetchedAt: Long,
        retryAfter: Long = 0L,
        attemptCount: Int = 0,
    ) = EditorialTrackEntity(
        trackKey = trackKey,
        title = title,
        artist = artist,
        album = album,
        displayName = displayName,
        contentUri = contentUri,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        status = status.name,
        text = text,
        factType = factType,
        sourceLabel = sourceLabel,
        sourceUrl = sourceUrl,
        provider = provider,
        confidence = confidence,
        imageId = imageId,
        hasEmbeddedArtwork = hasEmbeddedArtwork,
        fetchedAt = fetchedAt,
        retryAfter = retryAfter,
        attemptCount = attemptCount,
        lastError = "",
    )

    private fun EditorialTrackWithImage.toContext() = EditorialContext(
        text = track.text,
        sourceLabel = track.sourceLabel,
        sourceUrl = track.sourceUrl,
        imageAsset = image?.localPath?.removePrefix("asset://").orEmpty(),
        imageDescription = image?.description.orEmpty(),
        imageAttribution = image?.attribution.orEmpty(),
        imageSourceUrl = image?.sourceUrl.orEmpty(),
        hasEmbeddedArtwork = track.hasEmbeddedArtwork,
        imageLocalPath = image?.localPath.orEmpty(),
        imageLicense = image?.licenseName.orEmpty(),
        imageLicenseUrl = image?.licenseUrl.orEmpty(),
        provider = track.provider,
        factType = track.factType,
        confidence = track.confidence,
        status = track.status,
    )

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private val REMOTE_TTL_MS = TimeUnit.DAYS.toMillis(180)
        private val NEGATIVE_CACHE_MS = TimeUnit.DAYS.toMillis(7)
        const val PROVIDER_BUNDLED = "bundled"
        const val PROVIDER_LOCAL = "local"
        const val PROVIDER_MUSICBRAINZ = "musicbrainz-v2"
    }
}

object EditorialRuntime {
    @Volatile
    private var repository: EditorialRepository? = null

    fun repository(context: Context): EditorialRepository = repository ?: synchronized(this) {
        repository ?: EditorialRepository(context.applicationContext).also { repository = it }
    }
}
