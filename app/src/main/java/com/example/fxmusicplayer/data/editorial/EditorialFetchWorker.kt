package com.example.fxmusicplayer.data.editorial

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.fxmusicplayer.model.EditorialTrackDescriptor
import java.io.IOException
import java.util.concurrent.TimeUnit

class EditorialFetchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val descriptor = EditorialTrackDescriptor.from(inputData) ?: return Result.failure()
        val repository = EditorialRuntime.repository(applicationContext)
        val current = repository.get(descriptor.trackKey)
        val now = System.currentTimeMillis()
        val currentProviderIsFresh = current?.track?.provider in setOf(
            EditorialRepository.PROVIDER_BUNDLED,
            EditorialRepository.PROVIDER_MUSICBRAINZ,
        )
        if ((current?.track?.status == EditorialStatus.READY.name && currentProviderIsFresh) ||
            (current?.track?.status == EditorialStatus.NOT_FOUND.name && now < current.track.retryAfter)
        ) {
            return Result.success()
        }

        val attempt = runAttemptCount + 1
        repository.markLoading(descriptor, attempt)
        return try {
            val editorial = MusicBrainzProvider().find(descriptor)
            if (editorial == null) {
                repository.markNotFound(descriptor, attempt)
                Result.success()
            } else {
                val retainedImage = repository.get(descriptor.trackKey)?.image
                val downloadedImage = if (retainedImage == null) {
                    WikimediaProvider().findImage(editorial.artistForImage)
                        ?.let { repository.saveRemoteImage(it) }
                } else {
                    null
                }
                repository.saveRemote(descriptor, editorial, downloadedImage, attempt)
                Result.success()
            }
        } catch (error: TransientEditorialException) {
            repository.markError(descriptor, attempt, error.message.orEmpty())
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } catch (error: IOException) {
            repository.markError(descriptor, attempt, error.message.orEmpty())
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } catch (error: Exception) {
            repository.markError(descriptor, attempt, error.message.orEmpty())
            Result.failure()
        }

    }

    companion object {
        private const val MAX_RETRIES = 3
    }
}

class EditorialFetchScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun enqueue(descriptor: EditorialTrackDescriptor) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<EditorialFetchWorker>()
            .setInputData(descriptor.toWorkData())
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(
            "editorial-${descriptor.trackKey}",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        const val TAG = "editorial-fetch"
    }
}
