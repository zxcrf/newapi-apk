package com.newapi.admin.ui.logs

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.AuditLog
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.LogType
import com.newapi.admin.data.model.Paged
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class TimeRange(val label: String, val seconds: Long) {
    HOUR("1小时", 3600), TODAY("今天", -1), DAYS7("7天", 7 * 86400), DAYS30("30天", 30 * 86400), ALL("全部", 0), CUSTOM("自定义", -2);

    fun start(now: Long): Long = when (this) {
        TODAY -> {
            val c = java.util.Calendar.getInstance()
            c.timeInMillis = now * 1000
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0)
            c.timeInMillis / 1000
        }
        ALL -> 0
        CUSTOM -> 0
        else -> now - seconds
    }
}

data class LogFilter(
    val type: Int = 0,
    val range: TimeRange = TimeRange.TODAY,
    /** Epoch seconds, only used when range == CUSTOM. */
    val customStart: Long = 0,
    val customEnd: Long = 0,
    val username: String = "",
    val tokenName: String = "",
    val modelName: String = "",
    val channel: String = "",
    val group: String = "",
    val requestId: String = "",
) {
    val hasTextFilter: Boolean get() = listOf(username, tokenName, modelName, channel, group, requestId).any { it.isNotBlank() }

    /** One-line description shown under the stats card. */
    fun summary(): String {
        val time = when (range) {
            TimeRange.CUSTOM -> "${com.newapi.admin.data.Format.timeShort(customStart)} ~ ${com.newapi.admin.data.Format.timeShort(customEnd)}"
            else -> range.label
        }
        val parts = mutableListOf(time, com.newapi.admin.data.model.LogType.label(type).let { if (type == 0) "全部类型" else it })
        if (username.isNotBlank()) parts += "用户 $username"
        if (tokenName.isNotBlank()) parts += "令牌 $tokenName"
        if (modelName.isNotBlank()) parts += "模型 $modelName"
        if (channel.isNotBlank()) parts += "渠道 #$channel"
        if (group.isNotBlank()) parts += "分组 $group"
        if (requestId.isNotBlank()) parts += "请求 $requestId"
        return parts.joinToString(" · ")
    }
}

class LogsViewModel : PagedViewModel<LogEntry>(pageSize = 30) {
    private val service = Graph.service
    private val _filter = MutableStateFlow(LogFilter())
    val filter: StateFlow<LogFilter> = _filter
    private val _stat = MutableStateFlow<LogStat?>(null)
    val stat: StateFlow<LogStat?> = _stat

    init { refresh() }

    private fun query(): NewApiService.LogQuery {
        val f = _filter.value
        val now = System.currentTimeMillis() / 1000
        return NewApiService.LogQuery(
            type = f.type,
            username = f.username.trim(),
            tokenName = f.tokenName.trim(),
            modelName = f.modelName.trim(),
            channel = f.channel.trim().toIntOrNull() ?: 0,
            group = f.group.trim(),
            startTimestamp = if (f.range == TimeRange.CUSTOM) f.customStart else f.range.start(now),
            endTimestamp = when (f.range) {
                TimeRange.ALL -> 0
                TimeRange.CUSTOM -> f.customEnd
                else -> now + 60
            },
            requestId = f.requestId.trim(),
        )
    }

    override fun keyOf(item: LogEntry): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<LogEntry>> {
        val q = query()
        val category = LogType.auditCategory(q.type)
        if (category != null) {
            _stat.value = null
            return service.auditLogs(category, q.username, q.startTimestamp, q.endTimestamp, q.requestId, page, pageSize)
                .map { p -> Paged(items = p.items.map { it.toLogEntry(q.type) }, total = p.total, page = p.page, page_size = p.page_size) }
        }
        if (page == 1) viewModelScope.launch { _stat.value = service.logStat(q).getOrNull() }
        return service.logs(q, page, pageSize)
    }

    /** Draft edited inside the filter sheet; committed with [applyDraft]. */
    private val _draft = MutableStateFlow(LogFilter())
    val draft: StateFlow<LogFilter> = _draft

    fun openDraft() { _draft.value = _filter.value }
    fun editDraft(transform: (LogFilter) -> LogFilter) = _draft.update(transform)
    fun applyDraft() {
        val d = _draft.value
        _filter.value = if (d.range == TimeRange.CUSTOM && (d.customStart <= 0 || d.customEnd <= 0)) d.copy(range = TimeRange.TODAY) else d
        refresh()
    }
    fun resetDraft() { _draft.value = LogFilter() }
    fun setType(t: Int) { _filter.update { it.copy(type = t) }; refresh() }
}

/** Shows an audit event with the regular log card; request metadata goes into the `other` details. */
private fun AuditLog.toLogEntry(type: Int): LogEntry {
    val details = buildJsonObject {
        if (action.isNotBlank()) put("action", action)
        if (route.isNotBlank()) put("route", listOf(method, route).filter { it.isNotBlank() }.joinToString(" "))
        if (status > 0) put("status", status)
        put("success", success)
        if (auth_method.isNotBlank()) put("auth_method", auth_method)
        if (user_agent.isNotBlank()) put("user_agent", user_agent)
        (other as? JsonObject)?.forEach { (k, v) -> put(k, v) }
    }
    return LogEntry(
        id = id, user_id = user_id, created_at = created_at, type = type,
        content = content.ifBlank { action } + if (success) "" else "（失败）",
        username = username, ip = ip, request_id = request_id, other = details.toString(),
    )
}
