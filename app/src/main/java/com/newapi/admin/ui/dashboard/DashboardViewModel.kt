package com.newapi.admin.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.AnalyticsSummary
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelHealthStatus
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.LogType
import com.newapi.admin.data.model.PerfSummaryAll
import com.newapi.admin.data.model.QuotaDataItem
import com.newapi.admin.data.model.SelfUser
import com.newapi.admin.data.model.SystemStatus
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.ops.UserRisk
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

data class DayPoint(val dayStart: Long, val quota: Long, val count: Long, val tokens: Long)
data class ModelShare(val model: String, val quota: Long, val count: Long, val tokens: Long)
data class UserShare(val username: String, val quota: Long, val count: Long)

data class DashboardUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val status: SystemStatus? = null,
    val self: SelfUser? = null,
    val todayStat: LogStat? = null,
    /** Yesterday from midnight up to the same time of day, to tell whether today is running ahead or behind. */
    val yesterdayStat: LogStat? = null,
    /** Outcome of real requests over the running and the previous clock hour; null where the site has no such data. */
    val perf: PerfSummaryAll? = null,
    /** Error log rows of today, -1 when unknown. A site that does not record error logs reports 0. */
    val errorLogs: Int = -1,
    val isRoot: Boolean = false,
    val isAdmin: Boolean = false,
    /** Null until read; channels the server switched off by itself, with its reason. */
    val autoDisabled: List<Channel>? = null,
    /** Fork, root: per-channel health from real traffic. */
    val health: ChannelHealthStatus? = null,
    /** Fork: cost basis per channel, with the groups it cannot serve at a profit. */
    val costs: List<UpstreamRateSummary>? = null,
    /** Null while loading and when the site keeps no per-user usage. */
    val risks: List<UserRisk>? = null,
    val risksLoading: Boolean = false,
    /** Balance per user id, for the followed users' top-up agreements. */
    val balances: Map<Int, Long>? = null,
    val rangeDays: Int = 7,
    val days: List<DayPoint> = emptyList(),
    val models: List<ModelShare> = emptyList(),
    val users: List<UserShare> = emptyList(),
    val rangeQuota: Long = 0,
    val rangeCount: Long = 0,
    val rangeTokens: Long = 0,
    val enabledChannels: Int = -1,
    val disabledChannels: Int = -1,
    /** Fork: hourly usage aggregates, present when `/api/status` reports `usage_stats_enabled`. */
    val analytics: AnalyticsSummary? = null,
    /** Fork: synthetic group probes, present when `group_monitor_enabled`. */
    val monitor: GroupMonitorStatus? = null,
    val monitorWindow: String = "90m",
    /** Fork: supplier wallets, for root on a site that reconciles its suppliers. */
    val upstream: BillingOverview? = null,
    /** When the figures were last asked for, epoch seconds; the alerts are only as fresh as this. */
    val checkedAt: Long = 0,
)

class DashboardViewModel : ViewModel() {
    private val service = Graph.service
    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state

    init { refresh() }

    fun setRange(days: Int) {
        _state.update { it.copy(rangeDays = days) }
        refresh()
    }

    /** Pull-to-refresh and the refresh button: also re-reads what is otherwise shared for a few minutes. */
    fun reload() = refresh(force = true)

    /**
     * Coming back to the page: what it says about channels goes out of date within minutes, a pause by health routing
     * lasts one to eight, so anything older than [STALE_SECONDS] is read again instead of being shown as current.
     */
    fun refreshIfStale() {
        val s = _state.value
        if (s.loading || s.refreshing || s.checkedAt == 0L) return
        if (System.currentTimeMillis() / 1000 - s.checkedAt >= STALE_SECONDS) refresh()
    }

    fun refresh(force: Boolean = false) {
        val me = Graph.store.current.user
        val isRoot = me?.isRoot == true
        val isAdmin = me?.isAdmin == true
        viewModelScope.launch {
            val now = System.currentTimeMillis() / 1000
            _state.update { it.copy(refreshing = it.status != null, loading = it.status == null, error = null, isRoot = isRoot, isAdmin = isAdmin, checkedAt = now) }
            val todayStart = startOfDay(now)
            val yesterdayStart = startOfDay(todayStart - 3600)
            val rangeStart = todayStart - (_state.value.rangeDays - 1) * 86400L

            val statusD = async { service.status() }
            val selfD = async { service.self() }
            val todayD = async { service.logStat(NewApiService.LogQuery(startTimestamp = todayStart, endTimestamp = now + 60)) }
            val yesterdayD = async { service.logStat(NewApiService.LogQuery(startTimestamp = yesterdayStart, endTimestamp = yesterdayStart + (now - todayStart))) }
            val dataD = async { service.quotaData(rangeStart, now + 60) }
            val usersD = async { if (isAdmin) service.usageByUser(rangeStart, now + 60).getOrNull() else null }
            val enabledD = async { service.channels(1, 1, status = "enabled") }
            val disabledD = async { service.channels(1, 100, status = "disabled") }
            val perfD = async { service.perfSummary(PERF_HOURS).getOrNull() }
            val errorsD = async { service.logs(NewApiService.LogQuery(type = LogType.ERROR, startTimestamp = todayStart, endTimestamp = now + 60), 1, 1).getOrNull()?.total ?: -1 }

            // Slower extras fill in as they arrive; the page does not wait for them.
            launch {
                if (!isRoot) return@launch
                // The same days the reconciliation screen opens on, so both count the same billing anomalies.
                launch { (service.upstreamOverview(UPSTREAM_DAYS) as? ApiResult.Ok)?.let { r -> _state.update { it.copy(upstream = r.data) } } }
                launch { service.channelHealth().getOrNull().let { h -> _state.update { it.copy(health = h) } } }
            }
            launch {
                if (!isAdmin) return@launch
                launch { service.upstreamRateSummaries().getOrNull().let { c -> _state.update { it.copy(costs = c) } } }
                _state.update { it.copy(risksLoading = true) }
                val risks = Graph.ops.risks(force)
                val balances = Graph.ops.allUsers().getOrNull()?.associate { it.id to it.quota }
                _state.update { it.copy(risks = risks, balances = balances, risksLoading = false) }
            }

            val status = statusD.await().getOrNull()
            if (status != null) Format.applyStatus(status)
            val analyticsD = async { if (status?.usage_stats_enabled == true) service.analyticsSummary(rangeStart, now + 60, "day").getOrNull() else null }
            val monitorD = async { if (status?.group_monitor_enabled == true) service.groupMonitor(_state.value.monitorWindow).getOrNull() else null }
            val self = selfD.await().getOrNull()
            val today = todayD.await().getOrNull()
            val yesterday = yesterdayD.await().getOrNull()
            val data = dataD.await()
            val enabled = enabledD.await().getOrNull()?.total ?: -1
            val disabledPage = disabledD.await().getOrNull()
            val disabled = disabledPage?.total ?: -1
            val autoDisabled = disabledPage?.items?.filter { it.status == ChannelStatus.AUTO_DISABLED }
            val perf = perfD.await()
            val errors = errorsD.await()
            val userShares = usersD.await()?.let(::rankUsers)
            val analytics = analyticsD.await()
            val monitor = monitorD.await()
            _state.update {
                it.copy(
                    analytics = analytics, monitor = monitor, perf = perf, errorLogs = errors, yesterdayStat = yesterday ?: it.yesterdayStat,
                    autoDisabled = autoDisabled ?: it.autoDisabled, users = userShares ?: it.users,
                )
            }

            when (data) {
                is ApiResult.Ok -> {
                    val agg = aggregate(data.data, rangeStart, _state.value.rangeDays)
                    _state.update {
                        it.copy(
                            loading = false, refreshing = false, status = status ?: it.status, self = self ?: it.self, todayStat = today ?: it.todayStat,
                            days = agg.days, models = agg.models,
                            rangeQuota = agg.days.sumOf { d -> d.quota }, rangeCount = agg.days.sumOf { d -> d.count }, rangeTokens = agg.days.sumOf { d -> d.tokens },
                            enabledChannels = enabled, disabledChannels = disabled,
                        )
                    }
                }
                is ApiResult.Err -> _state.update {
                    it.copy(loading = false, refreshing = false, status = status ?: it.status, self = self ?: it.self, todayStat = today ?: it.todayStat,
                        error = if (it.status == null && status == null) data.message else null,
                        enabledChannels = enabled, disabledChannels = disabled)
                }.also { Graph.notify(data.message) }
            }
        }
    }

    /** `/api/data/` has no user names unless one user is asked for, so the ranking is built from the per-user rows. */
    private fun rankUsers(rows: List<QuotaDataItem>): List<UserShare> =
        rows.filter { it.username.isNotBlank() }.groupBy { it.username }
            .map { (name, list) -> UserShare(name, list.sumOf { it.quota }, list.sumOf { it.count }) }
            .sortedByDescending { it.quota }.take(10)

    fun setMonitorWindow(window: String) {
        _state.update { it.copy(monitorWindow = window) }
        viewModelScope.launch {
            when (val r = service.groupMonitor(window)) {
                is ApiResult.Ok -> _state.update { it.copy(monitor = r.data) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    private class Aggregated(val days: List<DayPoint>, val models: List<ModelShare>)

    private fun aggregate(items: List<QuotaDataItem>, rangeStart: Long, rangeDays: Int): Aggregated {
        val byDay = LinkedHashMap<Long, DayPoint>()
        for (i in 0 until rangeDays) {
            val d = rangeStart + i * 86400L
            byDay[d] = DayPoint(d, 0, 0, 0)
        }
        val byModel = HashMap<String, ModelShare>()
        items.forEach { item ->
            val day = startOfDay(item.created_at)
            val p = byDay[day] ?: DayPoint(day, 0, 0, 0)
            byDay[day] = p.copy(quota = p.quota + item.quota, count = p.count + item.count, tokens = p.tokens + item.token_used)
            val m = byModel[item.model_name] ?: ModelShare(item.model_name, 0, 0, 0)
            byModel[item.model_name] = m.copy(quota = m.quota + item.quota, count = m.count + item.count, tokens = m.tokens + item.token_used)
        }
        return Aggregated(
            byDay.values.sortedBy { it.dayStart },
            byModel.values.sortedByDescending { it.quota }.take(12),
        )
    }

    private companion object {
        /** The running clock hour plus the one before: recent enough to act on, long enough to have samples. */
        const val PERF_HOURS = 2
        const val UPSTREAM_DAYS = 7
        const val STALE_SECONDS = 45
    }

    private fun startOfDay(epoch: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = epoch * 1000
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis / 1000
    }
}
