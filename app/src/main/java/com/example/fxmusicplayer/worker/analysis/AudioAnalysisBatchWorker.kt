package com.example.fxmusicplayer.worker.analysis

import android.content.Context
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.fxmusicplayer.audio.analysis.decoder.AudioAnalysisFailure
import com.example.fxmusicplayer.audio.analysis.decoder.AudioPcmDecoder
import com.example.fxmusicplayer.audio.analysis.dsp.SonicDnaAnalyzer
import com.example.fxmusicplayer.data.intelligence.IntelligenceSettingsStore
import com.example.fxmusicplayer.data.intelligence.db.FxIntelligenceDatabase
import com.example.fxmusicplayer.intelligence.PerformancePolicy
import com.example.fxmusicplayer.intelligence.model.AnalysisStatus
import com.example.fxmusicplayer.intelligence.model.IntelligenceBatteryProfile
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.first

class AudioAnalysisBatchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private val dao = FxIntelligenceDatabase.get(appContext).intelligenceDao()
    private val policy = PerformancePolicy(appContext)
    private val decoder = AudioPcmDecoder(appContext)
    private val settingsStore = IntelligenceSettingsStore(appContext)

    override suspend fun doWork(): Result {
        val settings = settingsStore.settings.first()
        if (!settings.sonicDnaEnabled || isStopped) return Result.success()
        if (!policy.mayAnalyze()) return Result.retry()
        val batchSize = when (settings.batteryProfile) {
            IntelligenceBatteryProfile.ECONOMY -> 3
            IntelligenceBatteryProfile.BALANCED -> 5
            IntelligenceBatteryProfile.AGGRESSIVE -> 10
        }
        val batch = dao.nextAnalysisBatch(batchSize)
        if (batch.isEmpty()) {
            AudioAnalysisScheduler.enqueueSimilarity(applicationContext)
            return Result.success()
        }

        batch.forEachIndexed { index, source ->
            if (isStopped) return Result.success()
            if (!policy.mayAnalyze()) return Result.retry()
            val now = System.currentTimeMillis()
            dao.updateAnalysisState(
                source.trackKey,
                AnalysisStatus.DECODING.name,
                0f,
                "",
                now,
            )
            setProgress(
                Data.Builder()
                    .putString("trackKey", source.trackKey)
                    .putInt("batchIndex", index)
                    .putInt("batchSize", batch.size)
                    .build(),
            )
            try {
                var analyzer: SonicDnaAnalyzer? = null
                var bitrate = 0
                var lastReportedProgress = -1f
                decoder.decode(
                    uri = source.sourceUri.toUri(),
                    onFormat = { format ->
                        if (analyzer == null) analyzer = SonicDnaAnalyzer(format.sampleRate, format.channels)
                        bitrate = format.bitrate
                    },
                    onPcm = { samples -> analyzer?.accept(samples) },
                    onProgress = { progress ->
                        if (progress - lastReportedProgress >= PROGRESS_STEP || progress >= 1f) {
                            lastReportedProgress = progress
                            setProgressAsync(
                                Data.Builder()
                                    .putString("trackKey", source.trackKey)
                                    .putFloat("trackProgress", progress)
                                    .build(),
                            )
                        }
                    },
                )
                dao.updateAnalysisState(
                    source.trackKey,
                    AnalysisStatus.ANALYZING.name,
                    0.95f,
                    "",
                    now,
                )
                val result = requireNotNull(analyzer) { "Decoder não forneceu formato PCM" }.finish()
                dao.upsertAnalysis(
                    source.copy(
                        analyzedAt = System.currentTimeMillis(),
                        sampleRate = result.sampleRate,
                        channels = result.channels,
                        bitrate = bitrate,
                        integratedLufs = result.integratedLufs,
                        loudnessRangeLu = result.loudnessRangeLu,
                        truePeakDbtp = result.truePeakDbtp,
                        rmsDbfs = result.rmsDbfs,
                        crestFactorDb = result.crestFactorDb,
                        bpm = result.bpm,
                        bpmConfidence = result.bpmConfidence,
                        musicalKey = result.musicalKey,
                        keyConfidence = result.keyConfidence,
                        lowEnergy = result.bandEnergy.getOrNull(0),
                        lowMidEnergy = result.bandEnergy.getOrNull(1),
                        midEnergy = result.bandEnergy.getOrNull(2),
                        highMidEnergy = result.bandEnergy.getOrNull(3),
                        highEnergy = result.bandEnergy.getOrNull(4),
                        spectralCentroid = result.spectralCentroid,
                        spectralRolloff = result.spectralRolloff,
                        spectralFlatness = result.spectralFlatness,
                        zeroCrossingRate = result.zeroCrossingRate,
                        introSilenceMs = result.introSilenceMs,
                        outroSilenceMs = result.outroSilenceMs,
                        energyScore = result.energyScore,
                        brightnessScore = result.brightnessScore,
                        dynamicScore = result.dynamicScore,
                        perceptualFingerprint = result.perceptualFingerprint,
                        measurementMethod = result.measurementMethod,
                        status = AnalysisStatus.READY.name,
                        progress = 1f,
                        lastError = "",
                        lastAttemptAt = now,
                        similarityIndexedVersion = 0,
                    ),
                )
            } catch (cancelled: CancellationException) {
                dao.updateAnalysisState(
                    source.trackKey,
                    AnalysisStatus.QUEUED.name,
                    0f,
                    "Análise pausada pelo usuário",
                    System.currentTimeMillis(),
                )
                throw cancelled
            } catch (error: Throwable) {
                val status = if (error is AudioAnalysisFailure.UnsupportedCodec) {
                    AnalysisStatus.UNSUPPORTED
                } else {
                    AnalysisStatus.ERROR
                }
                dao.updateAnalysisState(
                    source.trackKey,
                    status.name,
                    0f,
                    error.message.orEmpty().take(500),
                    System.currentTimeMillis(),
                )
            }
        }
        if (dao.pendingAnalysisCount() > 0) {
            AudioAnalysisScheduler.enqueueContinuation(
                applicationContext,
                onlyCharging = settings.analyzeOnlyCharging,
            )
        } else {
            AudioAnalysisScheduler.enqueueSimilarity(applicationContext)
        }
        return Result.success()
    }

    private companion object {
        const val PROGRESS_STEP = 0.02f
    }
}
