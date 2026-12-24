package com.newapi.admin.data.alerts

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.auth.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Reads the site's supplier balances every now and then, with the app closed too, and reports what needs attention. */
class UpstreamWatch(private val context: Context, private val session: SessionStore, private val alerts: AlertStore) {
    val notifier = AlertNotifier(context)

    private data class Plan(val baseUrl: String, val minutes: Int?)

    /** Keeps the periodic work in step with the signed-in account and the settings. */
    fun start(scope: CoroutineScope) {
        scope.launch {
            var last: Plan? = null
            combine(session.state, alerts.site) { s, site ->
                Plan(s.baseUrl, site.config.intervalMinutes.takeIf { s.isLoggedIn && s.user?.isRoot == true && site.config.enabled })
            }.distinctUntilChanged().collect { plan ->
                if (plan.minutes == null || (last != null && last?.baseUrl != plan.baseUrl)) notifier.clear()
                last = plan
                schedule(plan.minutes)
            }
        }
    }

    private fun schedule(minutes: Int?) {
        val work = WorkManager.getInstance(context)
        val scheduled = session.getPref(PREF_SCHEDULED)
        if (minutes == null) {
            if (scheduled.isNotEmpty()) stop()
            return
        }
        val request = PeriodicWorkRequestBuilder<UpstreamWatchWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // Every start of the process comes through here, also the ones made to run the check itself.
        val policy = if (scheduled == minutes.toString()) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
        work.enqueueUniquePeriodicWork(WORK, policy, request)
        session.putPref(PREF_SCHEDULED, minutes.toString())
    }

    private fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        session.putPref(PREF_SCHEDULED, "")
    }

    suspend fun check() {
        val auth = session.current
        val site = alerts.current
        if (!auth.isLoggedIn || !site.config.enabled) return
        val result = Graph.service.upstreamOverview(CHECK_DAYS)
        // The user may have signed out or switched sites while the request was under way.
        if (session.current.baseUrl != auth.baseUrl || !session.current.isLoggedIn) return
        val now = System.currentTimeMillis() / 1000
        val latest = alerts.current
        // A single 401 can also mean that the site failed to renew the session just then.
        val signInLost = result is ApiResult.Err && result.httpStatus == 401 && latest.state.failingSince > 0
        val outcome = when (result) {
            is ApiResult.Ok -> AlertRules.evaluate(result.data, latest.config, latest.state, now)
            is ApiResult.Err -> AlertRules.failed(result.message, signInLost, result.isMissingEndpoint, latest.state, now)
        }
        // Without permission nothing counts as reported, so it still rings once notifications are allowed.
        if (!notifier.allowed) {
            alerts.saveState(auth.baseUrl, latest.state.copy(checkedAt = outcome.state.checkedAt, failingSince = outcome.state.failingSince, error = outcome.state.error))
            return
        }
        alerts.saveState(auth.baseUrl, outcome.state)
        notifier.post(outcome)
        // Trying again with the same credentials cannot succeed and may lock the account; signing in schedules anew.
        if (signInLost) stop()
    }

    companion object {
        private const val WORK = "upstream_watch"
        private const val PREF_SCHEDULED = "upstream_watch_minutes"

        /** Today and yesterday; yesterday's bill is only final after midnight. */
        private const val CHECK_DAYS = 2
        val INTERVALS = listOf(15, 30, 60, 180, 360)
    }
}

class UpstreamWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Graph.init(applicationContext)
        Graph.watch.check()
        return Result.success()
    }
}
