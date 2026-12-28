package com.newapi.admin.ui.follows

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.FollowedUser
import com.newapi.admin.data.TopUpAgreement
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.LogType
import com.newapi.admin.data.model.QuotaDataItem
import com.newapi.admin.ui.dashboard.DayPoint
import com.newapi.admin.ui.dashboard.ModelShare
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

const val USAGE_DAYS = 7

/** Usage of the last [USAGE_DAYS] calendar days, today included. */
data class Usage(
    val days: List<DayPoint>,
    val models: List<ModelShare>,
    /** Average spend per 24h over the elapsed part of the window. */
    val dailyQuota: Double,
    /** Start of the last hour with traffic (the server aggregates per hour), 0 when idle. */
    val lastActiveHour: Long,
) {
    val quota: Long = days.sumOf { it.quota }
    val count: Long = days.sumOf { it.count }
    val tokens: Long = days.sumOf { it.tokens }
}

data class FollowCard(
    val followed: FollowedUser,
    val user: AdminUser? = null,
    val todayQuota: Long? = null,
    val rpm: Long? = null,
    val usage: Usage? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val agreement: TopUpAgreement? = null,
    val toppingUp: Boolean = false,
) {
    /** The agreement, when the balance has dropped below its line and the agreed top-up is owed. */
    val due: TopUpAgreement? get() = agreement?.takeIf { a -> user != null && a.isDue(user.quota) }

    /** No daily data although there was spend today: the data dashboard is off or has not caught up, so 7-day figures are unknown, not 0. */
    val usageMissing: Boolean get() = usage?.count == 0L && (todayQuota ?: 0) > 0
    val weekQuota: Long? get() = usage?.quota?.takeUnless { usageMissing }

    val name: String get() = user?.username ?: followed.username

    /** How long the balance lasts at the recent pace; null when unknown or when there was no spend. */
    val daysLeft: Double? get() {
        val quota = user?.quota ?: return null
        val daily = usage?.dailyQuota ?: return null
        return if (daily > 0) quota.coerceAtLeast(0) / daily else null
    }
    val isOut: Boolean get() = user != null && user.quota <= 0
    val isLow: Boolean get() = !isOut && (daysLeft ?: Double.MAX_VALUE) < LOW_DAYS

    companion object { const val LOW_DAYS = 3.0 }
}

enum class FollowSort(val label: String) {
    URGENT("快用完"), BALANCE("余额少"), TODAY("今日"), WEEK("7天"), ADDED("关注顺序");

    fun apply(cards: List<FollowCard>): List<FollowCard> = when (this) {
        URGENT -> cards.sortedWith(compareBy({ it.due == null }, { if (it.isOut) 0.0 else it.daysLeft ?: Double.MAX_VALUE }, { it.user?.quota ?: Long.MAX_VALUE }))
        BALANCE -> cards.sortedBy { it.user?.quota ?: Long.MAX_VALUE }
        TODAY -> cards.sortedByDescending { it.todayQuota ?: -1 }
        WEEK -> cards.sortedByDescending { it.weekQuota ?: -1 }
        ADDED -> cards
    }
}

data class FollowsUiState(
    val cards: List<FollowCard> = emptyList(),
    val refreshing: Boolean = false,
    val sort: FollowSort = FollowSort.URGENT,
    /** Set by a tap on the alert: only the users below their top-up agreement, the biggest shortfall first instead of by [sort]. */
    val dueOnly: Boolean = false,
) {
    val due: List<FollowCard> get() = dueFirst(cards)
    val sorted: List<FollowCard> get() = if (dueOnly) due else sort.apply(cards)
}

/** The followed users that are owed their agreed top-up, whoever is furthest below the agreed balance first. */
fun dueFirst(cards: List<FollowCard>): List<FollowCard> =
    cards.filter { it.due != null }.sortedByDescending { c -> (c.due?.floor ?: 0) - (c.user?.quota ?: 0) }

/** Asks the follow screen to open on the users below their agreement: the alert the operator tapped on the overview. */
object FollowsRequest {
    val dueOnly = MutableStateFlow(false)
}

fun usageWindowStart(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochSecond(now).atZone(zone).toLocalDate().minusDays(USAGE_DAYS - 1L).atStartOfDay(zone).toEpochSecond()

fun summarizeUsage(items: List<QuotaDataItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Usage {
    fun dateOf(epoch: Long): LocalDate = Instant.ofEpochSecond(epoch).atZone(zone).toLocalDate()
    val start = usageWindowStart(now, zone)
    val inWindow = items.filter { it.created_at >= start }
    val byDate = inWindow.groupBy { dateOf(it.created_at) }
    val days = (0 until USAGE_DAYS).map { i ->
        val date = dateOf(start).plusDays(i.toLong())
        val rows = byDate[date].orEmpty()
        DayPoint(date.atStartOfDay(zone).toEpochSecond(), rows.sumOf { it.quota }, rows.sumOf { it.count }, rows.sumOf { it.token_used })
    }
    val models = inWindow.groupBy { it.model_name }
        .map { (model, rows) -> ModelShare(model, rows.sumOf { it.quota }, rows.sumOf { it.count }, rows.sumOf { it.token_used }) }
        .sortedByDescending { it.quota }
    return Usage(
        days = days,
        models = models,
        dailyQuota = inWindow.sumOf { it.quota } * 86400.0 / (now - start).coerceAtLeast(1),
        lastActiveHour = inWindow.maxOfOrNull { it.created_at } ?: 0,
    )
}

class FollowsViewModel : ViewModel() {
    private val service = Graph.service
    private val follows = Graph.follows

    /** Three requests per user; new-api rate-limits per IP, so keep the burst small. */
    private val gate = Semaphore(3)

    private val _state = MutableStateFlow(
        FollowsUiState(sort = FollowSort.entries.firstOrNull { it.name == Graph.store.getPref(SORT_PREF) } ?: FollowSort.URGENT),
    )
    val state: StateFlow<FollowsUiState> = _state

    init {
        viewModelScope.launch {
            follows.followed.collect { list ->
                val known = _state.value.cards.associateBy { it.followed.id }
                _state.update { s -> s.copy(cards = list.map { known[it.id] ?: FollowCard(it, agreement = follows.currentAgreements[it.id]) }) }
                list.filter { it.id !in known }.forEach { launch { load(it.id) } }
            }
        }
        viewModelScope.launch {
            follows.agreements.collect { all ->
                _state.update { s -> s.copy(cards = s.cards.map { it.copy(agreement = all[it.followed.id]) }) }
            }
        }
    }

    fun refresh() {
        if (_state.value.refreshing) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            _state.value.cards.map { launch { load(it.followed.id) } }.joinAll()
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun setDueOnly(v: Boolean) = _state.update { it.copy(dueOnly = v) }

    fun setSort(sort: FollowSort) {
        _state.update { it.copy(sort = sort) }
        Graph.store.putPref(SORT_PREF, sort.name)
    }

    fun unfollow(card: FollowCard) {
        follows.unfollow(card.followed.id)
        Graph.notify("已取消关注 ${card.name}")
    }

    fun setAgreement(card: FollowCard, agreement: TopUpAgreement?) {
        follows.setAgreement(card.followed.id, agreement)
        Graph.notify(if (agreement == null) "已删除 ${card.name} 的充值约定" else "已保存 ${card.name} 的充值约定")
    }

    /**
     * Adds the agreed amount. The balance on screen may be old, so it is read again first: if someone already
     * topped the user up, nothing is added twice.
     */
    fun topUpAgreed(card: FollowCard) {
        val id = card.followed.id
        val agreement = card.agreement ?: return
        if (_state.value.cards.firstOrNull { it.followed.id == id }?.toppingUp != false) return
        edit(id) { it.copy(toppingUp = true) }
        viewModelScope.launch {
            try {
                when (val fresh = service.user(id)) {
                    is ApiResult.Err -> Graph.notify("没有充值，无法确认当前余额：${fresh.message}")
                    is ApiResult.Ok -> if (agreement.isDue(fresh.data.quota)) {
                        when (val r = service.adjustUserQuota(id, "add", agreement.topUp)) {
                            is ApiResult.Ok -> Graph.notify("已给 ${card.name} 充值 ${Format.quota(agreement.topUp)}")
                            // The request may have reached the server even so; the reload below shows the real balance.
                            is ApiResult.Err -> Graph.notify("充值 ${card.name} 出错，请核对余额：${r.message}")
                        }
                        load(id)
                    } else {
                        edit(id) { it.copy(user = fresh.data) }
                        Graph.notify("没有充值：${card.name} 的余额已是 ${Format.quota(fresh.data.quota)}，不低于约定")
                    }
                }
            } finally {
                edit(id) { it.copy(toppingUp = false) }
            }
        }
    }

    fun adjustQuota(user: AdminUser, mode: String, value: Long) {
        viewModelScope.launch {
            when (val r = service.adjustUserQuota(user.id, mode, value)) {
                is ApiResult.Ok -> {
                    load(user.id)
                    val card = _state.value.cards.firstOrNull { it.followed.id == user.id }
                    val balance = card?.takeIf { it.error == null }?.user?.let { "，当前余额 ${Format.quota(it.quota)}" }.orEmpty()
                    Graph.notify("已调整 ${user.username} 的额度$balance")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    private fun edit(id: Int, transform: (FollowCard) -> FollowCard) =
        _state.update { s -> s.copy(cards = s.cards.map { if (it.followed.id == id) transform(it) else it }) }

    /** Loads one user. Whatever fails keeps its previous value, and the card says what failed. */
    private suspend fun load(id: Int) = gate.withPermit {
        edit(id) { it.copy(loading = true) }
        when (val u = service.user(id)) {
            is ApiResult.Err -> edit(id) { it.copy(loading = false, error = u.message) }
            is ApiResult.Ok -> coroutineScope {
                val user = u.data
                val now = System.currentTimeMillis() / 1000
                val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
                // Logs and usage data are keyed by username, hence only after the user is loaded.
                val statD = async { service.logStat(NewApiService.LogQuery(type = LogType.CONSUME, username = user.username, startTimestamp = today, endTimestamp = now + 60)) }
                val dataD = async { service.quotaData(usageWindowStart(now), now + 60, username = user.username) }
                val stat = statD.await()
                val data = dataD.await()
                val failure = (stat as? ApiResult.Err)?.message ?: (data as? ApiResult.Err)?.message
                edit(id) { c ->
                    c.copy(
                        user = user,
                        todayQuota = stat.getOrNull()?.quota ?: c.todayQuota,
                        rpm = stat.getOrNull()?.rpm ?: c.rpm,
                        usage = data.getOrNull()?.let { summarizeUsage(it, now) } ?: c.usage,
                        loading = false,
                        error = failure?.let { "使用情况加载失败：$it" },
                    )
                }
            }
        }
    }

    private companion object { const val SORT_PREF = "follow_sort" }
}
