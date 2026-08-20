package com.example.fxmusicplayer.worker.analysis

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.fxmusicplayer.data.MusicRepository
import com.example.fxmusicplayer.data.intelligence.db.FxIntelligenceDatabase
import com.example.fxmusicplayer.data.intelligence.db.LibraryIssueEntity
import com.example.fxmusicplayer.intelligence.doctor.DoctorTrack
import com.example.fxmusicplayer.intelligence.doctor.LibraryDoctorEngine

class LibraryDoctorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private val appContext = appContext.applicationContext
    private val dao = FxIntelligenceDatabase.get(appContext).intelligenceDao()

    override suspend fun doWork(): Result {
        val tracks = MusicRepository(appContext).loadTracks()
        val analyses = dao.getReadyAnalyses().associateBy { it.trackKey }
        val candidates = tracks.map { track ->
            val mediaProbe = probeMedia(track.contentUri)
            DoctorTrack(
                trackKey = track.editorialKey,
                title = track.title,
                artist = track.artist,
                album = track.album,
                displayName = track.displayName,
                format = track.format,
                durationMs = track.durationMs,
                sizeBytes = track.sizeBytes,
                sourceFingerprint = track.sourceMd5,
                accessible = mediaProbe.first,
                year = track.year,
                hasArtwork = mediaProbe.second,
            )
        }
        val now = System.currentTimeMillis()
        val issues = LibraryDoctorEngine.inspect(candidates, analyses).map { issue ->
            LibraryIssueEntity(
                issueId = issue.issueId,
                trackKey = issue.trackKey,
                relatedTrackKey = issue.relatedTrackKey,
                type = issue.type,
                severity = issue.severity,
                confidence = issue.confidence,
                message = issue.message,
                recommendation = issue.recommendation,
                detectedAt = now,
                resolvedAt = null,
            )
        }
        dao.replaceLibraryIssues(issues)
        return Result.success()
    }

    private fun probeMedia(uri: Uri): Pair<Boolean, Boolean?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            val hasArtwork = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_IMAGE)
                    ?.equals("yes", ignoreCase = true)
            } else {
                null
            }
            true to hasArtwork
        } catch (_: Throwable) {
            false to null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
