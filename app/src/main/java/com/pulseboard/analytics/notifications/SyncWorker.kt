package com.pulseboard.analytics.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pulseboard.analytics.PulseboardApp
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.ui.notifications.Notifications
import java.util.concurrent.TimeUnit

/**
 * Periodically refreshes every connected account and surfaces server-generated insights as local
 * notifications. The backend decides what counts as a milestone or a spike; the app only delivers it
 * and respects the user's notification preferences.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PulseboardApp ?: return Result.success()
        val container = app.container
        if (!container.session.state.value.authenticated) return Result.success()
        if (!container.settings.current().notificationsEnabled) return Result.success()

        return runCatching {
            val repo = container.repository
            val prefs = (repo.notificationSettings() as? ApiResult.Ok)?.data
            repo.syncAllConnections()
            if (prefs?.pushEnabled == false) return Result.success()
            val notifications = (repo.notifications(8) as? ApiResult.Ok)?.data ?: return Result.success()
            notifications.items
                .filter { !it.read }
                .filter { allowedByPreferences(it.type, prefs) }
                .take(3)
                .forEach { Notifications.post(applicationContext, it) }
            Result.success()
        }.getOrElse { Result.success() }
    }

    private fun allowedByPreferences(
        type: String,
        prefs: com.pulseboard.analytics.data.api.NotificationSettingsDto?,
    ): Boolean {
        if (prefs == null) return true
        return when (type) {
            "milestone", "follower_milestone", "subscriber_milestone" -> prefs.milestones
            "spike", "views_spike" -> prefs.spikes
            "revenue" -> prefs.revenue
            "content" -> prefs.contentPerformance
            "engagement" -> prefs.unusualEngagement
            else -> true
        }
    }
}

object SyncScheduler {
    private const val WORK_NAME = "pulseboard-periodic-sync"

    fun scheduleBackgroundSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}
