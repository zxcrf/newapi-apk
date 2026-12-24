package com.newapi.admin.ui.channels

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.ops.ChannelTraffic
import com.newapi.admin.data.ops.byChannel
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChannelFilter(
    val keyword: String = "",
    /** "" all, "enabled", "disabled" */
    val status: String = "",
    val type: Int? = null,
    val group: String = "",
    val sortBy: String = "priority",
    val sortOrder: String = "desc",
) {
    /** Nothing narrows the list, so the channels that need attention can be pinned above it. */
    val isUnfiltered: Boolean get() = keyword.isBlank() && status.isEmpty() && type == null && group.isEmpty()
}

/** Channels that need the operator: switched off by the server, or doing badly on real traffic. */
data class ChannelAttention(val autoDisabled: List<Channel> = emptyList(), val traffic: Map<Int, ChannelTraffic> = emptyMap()) {
    val troubled: List<ChannelTraffic>
        get() = autoDisabled.map { it.id }.toSet().let { off -> traffic.values.filter { it.troubled && it.channelId !in off }.sortedByDescending { it.failurePct } }
}

data class ChannelTestState(val channelId: Int, val running: Boolean, val ok: Boolean? = null, val message: String = "", val seconds: Double = 0.0)

class ChannelsViewModel : PagedViewModel<Channel>(pageSize = 30) {
    private val service = Graph.service
    private val _filter = MutableStateFlow(ChannelFilter())
    val filter: StateFlow<ChannelFilter> = _filter
    private val _tests = MutableStateFlow<Map<Int, ChannelTestState>>(emptyMap())
    val tests: StateFlow<Map<Int, ChannelTestState>> = _tests
    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups
    /** Fork profit control: cost basis and failing groups per channel id (empty when unavailable). */
    private val _costs = MutableStateFlow<Map<Int, UpstreamRateSummary>>(emptyMap())
    val costs: StateFlow<Map<Int, UpstreamRateSummary>> = _costs
    private val _attention = MutableStateFlow(ChannelAttention())
    val attention: StateFlow<ChannelAttention> = _attention

    init {
        refresh()
        viewModelScope.launch { service.groups().getOrNull()?.let { g -> _groups.value = g } }
    }

    override fun keyOf(item: Channel): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<Channel>> {
        if (page == 1) {
            viewModelScope.launch { service.upstreamRateSummaries().getOrNull()?.let { list -> _costs.value = list.associateBy { it.channel_id } } }
            viewModelScope.launch {
                service.channels(1, 100, status = "disabled").getOrNull()?.let { r ->
                    val auto = r.items.filter { it.status == ChannelStatus.AUTO_DISABLED }.sortedByDescending { it.statusTime }
                    _attention.update { it.copy(autoDisabled = auto) }
                }
            }
            // Fork, root only: how each channel does on real requests, where a group has health routing on.
            if (Graph.store.current.user?.isRoot == true) viewModelScope.launch {
                service.channelHealth().getOrNull()?.let { h -> _attention.update { it.copy(traffic = if (h.enabled) h.byChannel() else emptyMap()) } }
            }
        }
        val f = _filter.value
        return if (f.keyword.isBlank()) {
            service.channels(page, pageSize, status = f.status.ifBlank { null }, type = f.type, group = f.group.ifBlank { null }, sortBy = f.sortBy, sortOrder = f.sortOrder)
        } else {
            service.searchChannels(f.keyword.trim(), page, pageSize, status = f.status.ifBlank { null }, type = f.type, group = f.group.ifBlank { null }, sortBy = f.sortBy, sortOrder = f.sortOrder)
        }
    }

    private var searchJob: Job? = null

    /** Searches while typing, once the user pauses for a moment. */
    fun setKeyword(v: String) {
        _filter.update { it.copy(keyword = v) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { delay(350); refresh() }
    }

    fun search() { searchJob?.cancel(); refresh() }
    fun setStatus(v: String) { _filter.update { it.copy(status = v) }; search() }
    fun setType(v: Int?) { _filter.update { it.copy(type = v) }; search() }
    fun setGroup(v: String) { _filter.update { it.copy(group = v) }; search() }
    fun setSort(by: String, order: String) { _filter.update { it.copy(sortBy = by, sortOrder = order) }; search() }

    /** Changes priority and weight from the list, going through the same full update as the edit screen. */
    fun updateRouting(c: Channel, priority: Long, weight: Int) {
        viewModelScope.launch {
            val fresh = when (val r = service.channel(c.id)) {
                is ApiResult.Ok -> r.data
                is ApiResult.Err -> { Graph.notify("保存失败：${r.message}"); return@launch }
            }
            val form = fresh.toForm().copy(priority = priority.toString(), weight = weight.toString())
            when (val r = service.updateChannel(form.toUpdateBody(isNew = false))) {
                is ApiResult.Ok -> {
                    replaceItem({ it.id == c.id }) { it.copy(priority = priority, weight = weight) }
                    Graph.notify("${c.name}：优先级 $priority，权重 $weight")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun toggleStatus(c: Channel) {
        val target = if (c.status == ChannelStatus.ENABLED) ChannelStatus.MANUAL_DISABLED else ChannelStatus.ENABLED
        viewModelScope.launch {
            when (val r = service.updateChannelStatus(c.id, target)) {
                is ApiResult.Ok -> {
                    replaceItem({ it.id == c.id }) { it.copy(status = target) }
                    _attention.update { a -> a.copy(autoDisabled = a.autoDisabled.filterNot { it.id == c.id }) }
                    Graph.notify(if (target == ChannelStatus.ENABLED) "已启用 ${c.name}" else "已禁用 ${c.name}")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun test(c: Channel, model: String? = null) {
        viewModelScope.launch {
            _tests.update { it + (c.id to ChannelTestState(c.id, running = true)) }
            val r = service.testChannel(c.id, model)
            val st = when (r) {
                is ApiResult.Ok -> ChannelTestState(c.id, false, r.data.success, r.data.message, r.data.timeSeconds)
                is ApiResult.Err -> ChannelTestState(c.id, false, false, r.message)
            }
            _tests.update { it + (c.id to st) }
            if (st.ok == true) {
                replaceItem({ it.id == c.id }) { it.copy(response_time = (st.seconds * 1000).toLong(), test_time = System.currentTimeMillis() / 1000) }
                Graph.notify("测试成功：${c.name} ${String.format(java.util.Locale.US, "%.2f", st.seconds)}s")
            } else {
                Graph.notify("测试失败：${st.message.ifBlank { "未知错误" }}")
            }
        }
    }

    fun updateBalance(c: Channel) {
        viewModelScope.launch {
            when (val r = service.updateChannelBalance(c.id)) {
                is ApiResult.Ok -> {
                    replaceItem({ it.id == c.id }) { it.copy(balance = r.data, balance_updated_time = System.currentTimeMillis() / 1000) }
                    Graph.notify("余额已更新：${com.newapi.admin.data.Format.usd(r.data)}")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun delete(c: Channel) {
        viewModelScope.launch {
            when (val r = service.deleteChannel(c.id)) {
                is ApiResult.Ok -> {
                    removeItem { it.id == c.id }
                    _attention.update { a -> a.copy(autoDisabled = a.autoDisabled.filterNot { it.id == c.id }) }
                    Graph.notify("已删除渠道 ${c.name}")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun copy(c: Channel) {
        viewModelScope.launch {
            when (val r = service.copyChannel(c.id)) {
                is ApiResult.Ok -> { Graph.notify("已复制为新渠道 #${r.data}"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun deleteDisabled() {
        viewModelScope.launch {
            when (val r = service.deleteDisabledChannels()) {
                is ApiResult.Ok -> { Graph.notify("已删除 ${r.data} 个禁用渠道"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }
}
