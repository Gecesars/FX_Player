package com.example.fxmusicplayer.worker.analysis

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class AudioAnalysisScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)

    fun enqueue(onlyCharging: Boolean, immediate: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .setRequiresCharging(onlyCharging && !immediate)
            .build()
        val request = OneTimeWorkRequestBuilder<AudioAnalysisBatchWorker>()
            .setConstraints(constraints)
            .addTag(ANALYSIS_TAG)
            .build()
        workManager.enqueueUniqueWork(
            ANALYSIS_WORK,
            if (immediate) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun cancel() {
        workManager.cancelUniqueWork(ANALYSIS_WORK)
        workManager.cancelAllWorkByTag(ANALYSIS_TAG)
    }

    fun enqueueDoctor() {
        val request = OneTimeWorkRequestBuilder<LibraryDoctorWorker>()
            .setConstraints(
                Constraints.Builder().setRequiresStorageNotLow(true).build(),
            )
            .addTag(DOCTOR_TAG)
            .build()
        workManager.enqueueUniqueWork(DOCTOR_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val ANALYSIS_WORK = "fx-sonic-dna-analysis"
        const val ANALYSIS_TAG = "fx-sonic-dna"
        const val SIMILARITY_WORK = "fx-similarity-index"
        const val DOCTOR_WORK = "fx-library-doctor"
        const val DOCTOR_TAG = "fx-library-doctor"

        internal fun enqueueContinuation(context: Context, onlyCharging: Boolean) {
            val request = OneTimeWorkRequestBuilder<AudioAnalysisBatchWorker>()
                .setInitialDelay(1, TimeUnit.SECONDS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .setRequiresStorageNotLow(true)
                        .setRequiresCharging(onlyCharging)
                        .build(),
                )
                .addTag(ANALYSIS_TAG)
                .build()
            WorkManager.getInstance(context).beginUniqueWork(
                ANALYSIS_WORK,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            ).enqueue()
        }

        internal fun enqueueSimilarity(context: Context) {
            val request = OneTimeWorkRequestBuilder<SimilarityIndexWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                SIMILARITY_WORK,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        internal fun enqueueSimilarityContinuation(context: Context) {
            val request = OneTimeWorkRequestBuilder<SimilarityIndexWorker>()
                .setInitialDelay(1, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).beginUniqueWork(
                SIMILARITY_WORK,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            ).enqueue()
        }
    }
}
