package com.newapi.admin.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.AnalyticsSummary
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.QuotaDataItem
import com.newapi.admin.data.model.SelfUser
import com.newapi.admin.data.model.SystemStatus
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

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = it.status != null, loading = it.status == null, error = null) }
            val now = System.currentTimeMillis() / 1000
            val todayStart = startOfDay(now)
            val rangeStart = todayStart - (_state.value.rangeDays - 1) * 86400L

            val statusD = async { service.status() }
            val selfD = async { service.self() }
            val todayD = async { service.logStat(NewApiService.LogQuery(startTimestamp = todayStart, endTimestamp = now + 60)) }
            val dataD = async { service.quotaData(rangeStart, now + 60) }
            val enabledD = async { service.channels(1, 1, status = "enabled") }
            val disabledD = async { service.channels(1, 1, status = "disabled") }

            launch {
                if (Graph.store.current.user?.isRoot != true) return@launch
                (service.upstreamOverview(1) as? ApiResult.Ok)?.let { r -> _state.update { it.copy(upstream = r.data) } }
            }

            val status = statusD.await().getOrNull()
            if (status != null) Format.applyStatus(status)
            val analyticsD = async { if (status?.usage_stats_enabled == true) service.analyticsSummary(rangeStart, now + 60, "day").getOrNull() else null }
            val monitorD = async { if (status?.group_monitor_enabled == true) service.groupMonitor(_state.value.monitorWindow).getOrNull() else null }
            val self = selfD.await().getOrNull()
            val today = todayD.await().getOrNull()
            val data = dataD.await()
            val enabled = enabledD.await().getOrNull()?.total ?: -1
            val disabled = disabledD.await().getOrNull()?.total ?: -1
            val analytics = analyticsD.await()
            val monitor = monitorD.await()
            _state.update { it.copy(analytics = analytics, monitor = monitor) }

            when (data) {
                is ApiResult.Ok -> {
                    val agg = aggregate(data.data, rangeStart, _state.value.rangeDays)
                    _state.update {
                        it.copy(
                            loading = false, refreshing = false, status = status ?: it.status, self = self ?: it.self, todayStat = today ?: it.todayStat,
                            days = agg.days, models = agg.models, users = agg.users,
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

    fun setMonitorWindow(window: String) {
        _state.update { it.copy(monitorWindow = window) }
        viewModelScope.launch {
            when (val r = service.groupMonitor(window)) {
                is ApiResult.Ok -> _state.update { it.copy(monitor = r.data) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    private class Aggregated(val days: List<DayPoint>, val models: List<ModelShare>, val users: List<UserShare>)

    private fun aggregate(items: List<QuotaDataItem>, rangeStart: Long, rangeDays: Int): Aggregated {
        val byDay = LinkedHashMap<Long, DayPoint>()
        for (i in 0 until rangeDays) {
            val d = rangeStart + i * 86400L
            byDay[d] = DayPoint(d, 0, 0, 0)
        }
        val byModel = HashMap<String, ModelShare>()
        val byUser = HashMap<String, UserShare>()
        items.forEach { item ->
            val day = startOfDay(item.created_at)
            val p = byDay[day] ?: DayPoint(day, 0, 0, 0)
            byDay[day] = p.copy(quota = p.quota + item.quota, count = p.count + item.count, tokens = p.tokens + item.token_used)
            val m = byModel[item.model_name] ?: ModelShare(item.model_name, 0, 0, 0)
            byModel[item.model_name] = m.copy(quota = m.quota + item.quota, count = m.count + item.count, tokens = m.tokens + item.token_used)
            if (item.username.isNotBlank()) {
                val u = byUser[item.username] ?: UserShare(item.username, 0, 0)
                byUser[item.username] = u.copy(quota = u.quota + item.quota, count = u.count + item.count)
            }
        }
        return Aggregated(
            byDay.values.sortedBy { it.dayStart },
            byModel.values.sortedByDescending { it.quota }.take(12),
            byUser.values.sortedByDescending { it.quota }.take(10),
        )
    }

    private fun startOfDay(epoch: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = epoch * 1000
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis / 1000
    }
}
