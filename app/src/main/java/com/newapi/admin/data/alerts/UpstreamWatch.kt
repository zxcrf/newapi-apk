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
import com.newapi.admin.data.model.ChannelStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Looks at the site every now and then, with the app closed too, and reports what needs attention: supplier balances
 * for root, and for every administrator channels the server switched off, groups that are down and a site that does
 * not answer.
 */
class UpstreamWatch(private val context: Context, private val session: SessionStore, private val alerts: AlertStore) {
    val notifier = AlertNotifier(context)

    private data class Plan(val baseUrl: String, val minutes: Int?)

    @Volatile private var last: Plan? = null

    /** The signed-in site is about to be reached under [baseUrl]. It is still the same site, so its notifications stand. */
    fun siteMoved(baseUrl: String) {
        last = last?.copy(baseUrl = baseUrl)
    }

    /** Keeps the periodic work in step with the signed-in account and the settings. */
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(session.state, alerts.site) { s, site ->
                Plan(s.baseUrl, site.config.intervalMinutes.takeIf { s.isLoggedIn && s.user?.isAdmin == true && site.config.enabled })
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
        val user = auth.user
        if (!auth.isLoggedIn || !site.config.enabled || user?.isAdmin != true) return
        val service = Graph.service
        // A site without supplier reconciliation simply has no balances to watch.
        val billing = if (user.isRoot) service.upstreamOverview(CHECK_DAYS).takeUnless { it is ApiResult.Err && it.isMissingEndpoint } else null
        // Read in any case: it is also how the check learns whether the site answers at all.
        val disabled = service.channels(1, 100, status = "disabled")
        val monitor = if (site.config.groups && disabled is ApiResult.Ok) service.groupMonitor(GROUP_WINDOW).getOrNull() else null
        // The user may have signed out or switched sites while the requests were under way.
        if (session.current.baseUrl != auth.baseUrl || !session.current.isLoggedIn) return
        val now = System.currentTimeMillis() / 1000
        val latest = alerts.current
        // An answer that merely refuses, such as a token without the scope, is not an outage: there is just nothing to watch.
        val down = (disabled as? ApiResult.Err)?.takeUnless { it.httpStatus in REFUSALS }
        val failure = down ?: (billing as? ApiResult.Err)
        // A single 401 can also mean that the site failed to renew the session just then.
        val signInLost = failure?.httpStatus == 401 && latest.state.failingSince > 0
        val base = when {
            failure != null -> AlertRules.failed(failure.message, signInLost, siteDown = down != null, latest.state, now)
            billing is ApiResult.Ok -> AlertRules.evaluate(billing.data, latest.config, latest.state, now)
            else -> AlertRules.withoutBilling(latest.state, now)
        }
        val outcome = if (disabled !is ApiResult.Ok) base else {
            val auto = disabled.data.items.filter { it.status == ChannelStatus.AUTO_DISABLED }
            AlertRules.groups(monitor, latest.config, AlertRules.channels(auto, latest.config, base))
        }
        // Without permission nothing counts as reported, so it still rings once notifications are allowed.
        if (!notifier.allowed) {
            alerts.saveState(auth.baseUrl, latest.state.copy(checkedAt = outcome.state.checkedAt, failingSince = outcome.state.failingSince, failures = outcome.state.failures, error = outcome.state.error))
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
        private const val GROUP_WINDOW = "90m"
        private val REFUSALS = setOf(200, 403, 404)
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
