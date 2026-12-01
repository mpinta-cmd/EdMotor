package com.example.edmotor.online

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.edmotor.BuildConfig
import java.util.concurrent.TimeUnit

internal class OnlineBusinessNotificationWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val api = OnlineApi.fromUrl(BuildConfig.EDMOTOR_ONLINE_URL, BuildConfig.DEBUG) ?: return Result.success()
        val delivered = OnlineBusinessNotifications.pollSavedSession(applicationContext, api)
        return if (delivered) Result.success() else Result.retry()
    }

    companion object {
        private const val POLL_MINUTES = 15L

        fun schedule(context: Context, project: String) {
            val request = PeriodicWorkRequestBuilder<OnlineBusinessNotificationWorker>(POLL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(POLL_MINUTES, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(workName(project), ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context, project: String) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(project))
        }

        private fun workName(project: String) = "edmotor-notificaciones-$project"
    }
}
