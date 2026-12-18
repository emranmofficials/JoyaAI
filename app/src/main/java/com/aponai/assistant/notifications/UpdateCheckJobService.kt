package com.aponai.assistant.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.aponai.assistant.BuildConfig
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.update.GitHubAppUpdater
import com.aponai.assistant.update.UpdateCheckResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Shared background GitHub Releases checker used both by periodic Android [JobScheduler]
 * and throttled app-startup checks so users receive update push alerts promptly without waiting 12h.
 */
object UpdateCheckRunner {
    suspend fun checkAndNotifyIfAvailable(appContext: Context): Boolean {
        val prefs = JoyaPreferences(appContext)
        if (!prefs.isPushNotificationsEnabled() || !prefs.isUpdateAlertsEnabled()) {
            return false
        }

        val updater = GitHubAppUpdater(appContext)
        val result = updater.checkLatestRelease(BuildConfig.VERSION_NAME)
        prefs.setLastUpdateCheckMs(System.currentTimeMillis())

        if (result is UpdateCheckResult.UpdateAvailable) {
            val release = result.release
            if (NotificationPolicy.shouldTriggerBackgroundUpdateAlert(
                    remoteTag = release.tagName,
                    installedVersion = BuildConfig.VERSION_NAME,
                    lastNotifiedTag = prefs.getLastNotifiedUpdateTag()
                )
            ) {
                prefs.setLastNotifiedUpdateTag(release.tagName)
                val store = NotificationCenterProvider.get(appContext)
                JoyaNotificationDispatcher(appContext, store, prefs).dispatchPushWithOutcome(
                    IncomingPushPayload(
                        title = "Apon AI ${release.tagName} আপডেট এসেছে",
                        body = "নতুন ভার্সন ডাউনলোড ও ইনস্টল করতে ট্যাপ করুন।",
                        source = PushSource.APP_UPDATE,
                        priority = PushPriority.HIGH,
                        actionRoute = NotificationPolicy.ACTION_ROUTE_UPDATE,
                        tag = release.tagName
                    )
                )
            }
            return true
        }
        return result !is UpdateCheckResult.Error
    }
}

/**
 * Periodic Android [JobService] checking GitHub Releases (`emranmofficials/JoyaAI`)
 * in the background and dispatching a push notification when a newer APK is published.
 */
class UpdateCheckJobService : JobService() {

    private var jobHandle: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val appContext = applicationContext
        jobHandle = serviceScope.launch {
            val ok = runCatching {
                UpdateCheckRunner.checkAndNotifyIfAvailable(appContext)
            }.onFailure { err ->
                AppLogger.w("UpdateJob", "Background update check failed: ${err.message}")
            }.getOrDefault(false)
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        jobHandle?.cancel()
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

object UpdateJobScheduler {
    private const val UPDATE_JOB_ID = 4102
    private const val PERIODIC_INTERVAL_MS = 12L * 60L * 60L * 1_000L // 12 hours

    fun schedulePeriodicChecks(context: Context) {
        val appContext = context.applicationContext
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val pending = scheduler.getPendingJob(UPDATE_JOB_ID)
        if (pending != null) return

        val info = JobInfo.Builder(
            UPDATE_JOB_ID,
            ComponentName(appContext, UpdateCheckJobService::class.java)
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(PERIODIC_INTERVAL_MS)
            .setPersisted(true)
            .build()

        runCatching { scheduler.schedule(info) }
    }

    fun cancelPeriodicChecks(context: Context) {
        val scheduler = context.applicationContext
            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        runCatching { scheduler.cancel(UPDATE_JOB_ID) }
    }
}
