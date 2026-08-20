package com.example.fxmusicplayer.worker.analysis

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.fxmusicplayer.data.intelligence.db.FxIntelligenceDatabase
import com.example.fxmusicplayer.data.intelligence.db.TrackSimilarityEntity
import com.example.fxmusicplayer.intelligence.model.SIMILARITY_VERSION
import com.example.fxmusicplayer.intelligence.recommendation.SonicSimilarity

class SimilarityIndexWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private val dao = FxIntelligenceDatabase.get(appContext).intelligenceDao()

    override suspend fun doWork(): Result {
        val sources = dao.nextSimilarityBatch(SIMILARITY_VERSION, BATCH_SIZE)
        if (sources.isEmpty()) return Result.success()
        val catalog = dao.getReadyAnalyses()
        sources.forEach { source ->
            val neighbors = catalog.asSequence()
                .filter { it.trackKey != source.trackKey }
                .map { target -> target to SonicSimilarity.score(source, target) }
                .filter { it.second >= MIN_SIMILARITY }
                .sortedByDescending(Pair<com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity, Double>::second)
                .take(MAX_NEIGHBORS)
                .map { (target, score) ->
                    TrackSimilarityEntity(
                        sourceTrackKey = source.trackKey,
                        targetTrackKey = target.trackKey,
                        score = score,
                        method = "sonic_vector_v1",
                        version = SIMILARITY_VERSION,
                    )
                }.toList()
            dao.replaceSimilarities(source.trackKey, neighbors)
            dao.markSimilarityIndexed(source.trackKey, SIMILARITY_VERSION)
        }
        if (dao.nextSimilarityBatch(SIMILARITY_VERSION, 1).isNotEmpty()) {
            AudioAnalysisScheduler.enqueueSimilarityContinuation(applicationContext)
        }
        return Result.success()
    }

    private companion object {
        const val BATCH_SIZE = 10
        const val MAX_NEIGHBORS = 20
        const val MIN_SIMILARITY = 0.20
    }
}
