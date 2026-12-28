package com.newapi.admin.ui.upstream

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingDayDetail
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.VerdictStatus
import com.newapi.admin.data.ops.UpstreamFocus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import kotlin.math.abs

enum class KeyFilter(val label: String, val status: String?) {
    ALL("全部", null), ABNORMAL("计费异常", VerdictStatus.ABNORMAL), EXPLAINED("原因已知", VerdictStatus.EXPLAINED);

    fun matches(key: BillingKey): Boolean = status == null || key.total.status == status || key.days.any { it.status == status }
}

/** What another screen wants shown when the reconciliation screen opens: the alert the operator tapped on the overview. */
object UpstreamRequest {
    val pending = MutableStateFlow<UpstreamFocus?>(null)
}

/** How much of a key's bill is unexplained, for putting the worst key first. */
fun abnormalAmount(key: BillingKey): Double = key.days.filter { it.status == VerdictStatus.ABNORMAL }.sumOf { abs(it.deviation) }

data class DaySelection(val key: BillingKey, val day: String)

data class DetailState(val selection: DaySelection, val detail: BillingDayDetail? = null, val error: String? = null, val saving: Boolean = false)

data class UpstreamUiState(
    val data: BillingOverview? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val days: Int = 7,
    val filter: KeyFilter = KeyFilter.ALL,
    val detail: DetailState? = null,
    val saving: Boolean = false,
)

/** Wallets that run out first come first; unused and unreadable ones last. */
fun sortAccounts(accounts: List<BillingAccount>): List<BillingAccount> =
    accounts.sortedWith(compareBy({ !it.active }, { it.balance == null }, { it.runway_hours ?: Double.MAX_VALUE }, { it.balance ?: 0.0 }))

class UpstreamViewModel : ViewModel() {
    private val service = Graph.service
    private val _state = MutableStateFlow(UpstreamUiState())
    val state: StateFlow<UpstreamUiState> = _state
    private var loadJob: Job? = null
    private var detailJob: Job? = null

    init { load() }

    fun refresh() = load(pulled = true)

    fun setDays(days: Int) {
        _state.update { it.copy(days = days) }
        load(pulled = true)
    }

    fun setFilter(filter: KeyFilter) = _state.update { it.copy(filter = filter) }

    private fun load(pulled: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = it.data == null, refreshing = pulled && it.data != null, error = null) }
            // While the server is syncing, keep reading until the fresh figures are in.
            for (round in 0..MAX_SYNC_ROUNDS) {
                when (val r = service.upstreamOverview(_state.value.days)) {
                    is ApiResult.Ok -> _state.update { it.copy(data = r.data, loading = false, refreshing = false) }
                    is ApiResult.Err -> {
                        val message = if (r.isMissingEndpoint) "站点的版本还没有上游对账功能，请先把 tokengo-custom 的最新代码部署到服务器" else r.message
                        if (_state.value.data != null) Graph.notify(message)
                        _state.update { it.copy(loading = false, refreshing = false, error = message) }
                        return@launch
                    }
                }
                if (_state.value.data?.syncing != true) return@launch
                delay(SYNC_POLL_MS)
            }
        }
    }

    fun sync() {
        if (_state.value.saving) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val r = service.startUpstreamSync()
            _state.update { it.copy(saving = false) }
            if (r is ApiResult.Err) Graph.notify(r.message) else load()
        }
    }

    /** [changes] maps field names of the site's reconciliation setting to their new values. */
    fun saveSetting(changes: Map<String, Any>) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val failed = changes.firstNotNullOfOrNull { (field, value) ->
                val text = if (value is Double) BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else value.toString()
                service.updateOption("upstream_billing_setting.$field", text) as? ApiResult.Err
            }
            // Turning it on starts the first sync, which only session logins may do; others wait for the server's own schedule.
            if (failed == null && changes["enabled"] == true && Graph.store.current.mode == AuthMode.SESSION) service.startUpstreamSync()
            _state.update { it.copy(saving = false) }
            Graph.notify(failed?.message ?: "已保存到站点")
            load()
        }
    }

    fun rename(account: BillingAccount, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == account.name) return
        viewModelScope.launch {
            val r = service.renameUpstreamAccount(account.id, trimmed)
            if (r is ApiResult.Err) Graph.notify(r.message) else load()
        }
    }

    fun openDay(selection: DaySelection) {
        _state.update { it.copy(detail = DetailState(selection)) }
        loadDetail()
    }

    fun closeDay() {
        detailJob?.cancel()
        _state.update { it.copy(detail = null) }
    }

    fun loadDetail() {
        val selection = _state.value.detail?.selection ?: return
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val r = service.upstreamDayDetail(selection.key.id, selection.day)
            editDetail(selection) {
                when (r) {
                    is ApiResult.Ok -> it.copy(detail = r.data, error = null, saving = false)
                    is ApiResult.Err -> it.copy(error = r.message, saving = false)
                }
            }
        }
    }

    fun accept(accepted: Boolean, note: String) = changeDay { service.acceptUpstreamDay(it.key.id, it.day, accepted, note.trim()) }

    fun adoptPrice(model: String) = changeDay { service.adoptUpstreamPrice(it.key.id, it.day, model) }

    private fun changeDay(change: suspend (DaySelection) -> ApiResult<Unit>) {
        val selection = _state.value.detail?.selection ?: return
        editDetail(selection) { it.copy(saving = true) }
        viewModelScope.launch {
            when (val r = change(selection)) {
                is ApiResult.Ok -> { loadDetail(); load() }
                is ApiResult.Err -> { editDetail(selection) { it.copy(saving = false) }; Graph.notify(r.message) }
            }
        }
    }

    /** Does nothing once the sheet shows another day or is closed. */
    private fun editDetail(selection: DaySelection, transform: (DetailState) -> DetailState) =
        _state.update { s -> if (s.detail?.selection == selection) s.copy(detail = transform(s.detail)) else s }

    private companion object {
        const val SYNC_POLL_MS = 3000L
        const val MAX_SYNC_ROUNDS = 60
    }
}
