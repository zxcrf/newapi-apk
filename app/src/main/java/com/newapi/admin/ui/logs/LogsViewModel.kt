package com.newapi.admin.ui.logs

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.Paged
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TimeRange(val label: String, val seconds: Long) {
    HOUR("1小时", 3600), TODAY("今天", -1), DAYS7("7天", 7 * 86400), DAYS30("30天", 30 * 86400), ALL("全部", 0);

    fun start(now: Long): Long = when (this) {
        TODAY -> {
            val c = java.util.Calendar.getInstance()
            c.timeInMillis = now * 1000
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0)
            c.timeInMillis / 1000
        }
        ALL -> 0
        else -> now - seconds
    }
}

data class LogFilter(
    val type: Int = 0,
    val range: TimeRange = TimeRange.DAYS7,
    val username: String = "",
    val tokenName: String = "",
    val modelName: String = "",
    val channel: String = "",
    val group: String = "",
    val requestId: String = "",
) {
    val hasTextFilter: Boolean get() = listOf(username, tokenName, modelName, channel, group, requestId).any { it.isNotBlank() }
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
            startTimestamp = f.range.start(now),
            endTimestamp = if (f.range == TimeRange.ALL) 0 else now + 60,
            requestId = f.requestId.trim(),
        )
    }

    override suspend fun fetch(page: Int): ApiResult<Paged<LogEntry>> {
        if (page == 1) viewModelScope.launch { _stat.value = service.logStat(query()).getOrNull() }
        return service.logs(query(), page, pageSize)
    }

    fun update(transform: (LogFilter) -> LogFilter) = _filter.update(transform)
    fun apply() = refresh()
    fun setType(t: Int) { _filter.update { it.copy(type = t) }; refresh() }
    fun setRange(r: TimeRange) { _filter.update { it.copy(range = r) }; refresh() }
    fun clearText() { _filter.update { it.copy(username = "", tokenName = "", modelName = "", channel = "", group = "", requestId = "") }; refresh() }
}
