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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class TimeRange(val label: String, val seconds: Long) {
    HOUR("1小时", 3600), TODAY("今天", -1), YESTERDAY("昨天", -3), DAYS7("7天", 7 * 86400), DAYS30("30天", 30 * 86400), ALL("全部时间", 0), CUSTOM("自定义", -2);

    fun start(now: Long): Long = when (this) {
        TODAY -> startOfDay(0)
        YESTERDAY -> startOfDay(1)
        ALL -> 0
        CUSTOM -> 0
        else -> now - seconds
    }

    fun end(now: Long): Long = when (this) {
        YESTERDAY -> startOfDay(0) - 1
        ALL -> 0
        else -> now + 60
    }

    private fun startOfDay(daysAgo: Long): Long =
        java.time.LocalDate.now().minusDays(daysAgo).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
}

/** Conditions that can be picked from a list instead of typed, in the order the page offers them. */
enum class LogField(val label: String) { GROUP("分组"), USER("用户"), CHANNEL("渠道"), MODEL("模型"), TOKEN("令牌") }

/** Hand-over slot used by other tabs to open the log list with a filter already applied. */
object LogFilterRequest {
    val pending = MutableStateFlow<LogFilter?>(null)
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
    operator fun get(field: LogField): String = when (field) {
        LogField.USER -> username
        LogField.MODEL -> modelName
        LogField.CHANNEL -> channel
        LogField.TOKEN -> tokenName
        LogField.GROUP -> group
    }

    fun with(field: LogField, value: String): LogFilter = when (field) {
        LogField.USER -> copy(username = value)
        LogField.MODEL -> copy(modelName = value)
        LogField.CHANNEL -> copy(channel = value.filter { it.isDigit() })
        LogField.TOKEN -> copy(tokenName = value)
        LogField.GROUP -> copy(group = value)
    }

    /** Audit events can only be narrowed by user, so the other pickers are not offered for them. */
    val fields: List<LogField>
        get() = if (LogType.auditCategory(type) != null) listOf(LogField.USER) else LogField.entries

    /** Nothing narrows the list: the time is the default or unlimited, and no condition is set. */
    fun isUnconditional(): Boolean = this == LogFilter() || this == LogFilter(range = TimeRange.ALL)

    fun rangeLabel(): String =
        if (range == TimeRange.CUSTOM) "${com.newapi.admin.data.Format.timeShort(customStart)} ~ ${com.newapi.admin.data.Format.timeShort(customEnd)}" else range.label
}

/** Everything the pickers can offer besides what the visible log rows already reveal. */
data class LogPickerData(
    val users: List<String> = emptyList(),
    val channels: List<Pair<Int, String>> = emptyList(),
    val groups: List<String> = emptyList(),
)

/**
 * Where the errors of the selected range pile up. [total] counts them all; the rankings come from the newest
 * [sample] rows, which is what matters while something is going wrong.
 */
data class ErrorDigest(val total: Int, val sample: Int, val channels: List<Triple<Int, String, Int>>, val models: List<Pair<String, Int>>)

class LogsViewModel : PagedViewModel<LogEntry>(pageSize = 30) {
    private val service = Graph.service
    private val _filter = MutableStateFlow(LogFilter())
    val filter: StateFlow<LogFilter> = _filter
    private val _stat = MutableStateFlow<LogStat?>(null)
    val stat: StateFlow<LogStat?> = _stat

    private val _errors = MutableStateFlow<ErrorDigest?>(null)
    val errors: StateFlow<ErrorDigest?> = _errors

    private var statJob: Job? = null
    private var errorsJob: Job? = null
    private val _pickerData = MutableStateFlow(LogPickerData())
    val pickerData: StateFlow<LogPickerData> = _pickerData
    private val _pickerLoading = MutableStateFlow(false)
    val pickerLoading: StateFlow<Boolean> = _pickerLoading
    private var pickerLoadedAt = 0L

    init { refresh() }

    /** Fetches the picker contents the first time a picker opens; kept for ten minutes. */
    fun loadPickerData() {
        if (_pickerLoading.value || System.currentTimeMillis() - pickerLoadedAt < 600_000) return
        _pickerLoading.value = true
        viewModelScope.launch {
            val now = System.currentTimeMillis() / 1000
            val groups = async { service.groups().getOrNull() }
            // Users of the last week, biggest spenders first: those are the ones worth filtering by.
            val users = async {
                service.usageByUser(now - 7 * 86400, now + 60).getOrNull()
                    ?.filter { it.username.isNotBlank() }?.groupBy { it.username }
                    ?.entries?.sortedByDescending { (_, rows) -> rows.sumOf { it.quota } }?.map { it.key }
            }
            val channels = async { allChannels() }
            val old = _pickerData.value
            val data = LogPickerData(
                users = users.await() ?: old.users,
                channels = channels.await() ?: old.channels,
                groups = groups.await() ?: old.groups,
            )
            _pickerData.value = data
            if (data.groups.isNotEmpty() && data.channels.isNotEmpty()) pickerLoadedAt = System.currentTimeMillis()
            _pickerLoading.value = false
        }
    }

    private val logModels = LogModels(service)
    private val _modelChoices = MutableStateFlow<ModelChoices?>(null)
    /** Null while they are being looked up. */
    val modelChoices: StateFlow<ModelChoices?> = _modelChoices
    private var modelsFor: LogFilter? = null
    private var modelsLoadedAt = 0L
    private var modelsJob: Job? = null

    /** Looks up the models that fit the other conditions of [f]; the answer is kept for a minute. */
    fun loadModelChoices(f: LogFilter) {
        val conditions = f.copy(modelName = "")
        if (modelsFor == conditions && (modelsJob?.isActive == true || System.currentTimeMillis() - modelsLoadedAt < 60_000)) return
        modelsJob?.cancel()
        modelsFor = conditions
        _modelChoices.value = null
        modelsJob = viewModelScope.launch {
            val choices = if (conditions.isUnconditional()) logModels.supplied() else logModels.matching(query(conditions))
            modelsLoadedAt = if (choices.failed) 0 else System.currentTimeMillis()
            _modelChoices.value = choices
        }
    }

    private suspend fun allChannels(): List<Pair<Int, String>>? {
        val out = mutableListOf<Pair<Int, String>>()
        for (page in 1..20) {
            val r = service.channels(page, 100, sortBy = "id", sortOrder = "desc").getOrNull() ?: break
            out += r.items.map { it.id to it.name }
            if (r.items.isEmpty() || out.size >= r.total) break
        }
        return out.distinctBy { it.first }.ifEmpty { null }
    }

    private fun query(f: LogFilter = _filter.value): NewApiService.LogQuery {
        val now = System.currentTimeMillis() / 1000
        return NewApiService.LogQuery(
            type = f.type,
            username = f.username.trim(),
            tokenName = f.tokenName.trim(),
            modelName = f.modelName.trim(),
            channel = f.channel.trim().toIntOrNull() ?: 0,
            group = f.group.trim(),
            startTimestamp = if (f.range == TimeRange.CUSTOM) f.customStart else f.range.start(now),
            endTimestamp = if (f.range == TimeRange.CUSTOM) f.customEnd else f.range.end(now),
            requestId = f.requestId.trim(),
        )
    }

    override fun keyOf(item: LogEntry): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<LogEntry>> {
        val q = query()
        val category = LogType.auditCategory(q.type)
        if (page == 1) {
            statJob?.cancel()
            if (category != null) _stat.value = null
            else statJob = viewModelScope.launch { _stat.value = service.logStat(q).getOrNull() }
            errorsJob?.cancel()
            if (category != null || q.type !in listOf(LogType.ALL, LogType.CONSUME, LogType.ERROR)) _errors.value = null
            else errorsJob = viewModelScope.launch { _errors.value = digest(q) }
        }
        if (category != null) {
            return service.auditLogs(category, q.username, q.startTimestamp, q.endTimestamp, q.requestId, page, pageSize)
                .map { p -> Paged(items = p.items.map { it.toLogEntry(q.type) }, total = p.total, page = p.page, page_size = p.page_size) }
        }
        return service.logs(q, page, pageSize)
    }

    private suspend fun digest(q: NewApiService.LogQuery): ErrorDigest? {
        val page = service.logs(q.copy(type = LogType.ERROR), 1, ERROR_SAMPLE).getOrNull() ?: return null
        if (page.total == 0) return null
        val channels = page.items.filter { it.channel > 0 }.groupBy { it.channel }
            .map { (id, rows) -> Triple(id, rows.firstNotNullOfOrNull { it.channel_name?.ifBlank { null } } ?: "#$id", rows.size) }
            .sortedByDescending { it.third }.take(3)
        val models = page.items.filter { it.model_name.isNotBlank() }.groupingBy { it.model_name }.eachCount().toList().sortedByDescending { it.second }.take(3)
        return ErrorDigest(page.total, page.items.size, channels, models)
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
    fun edit(transform: (LogFilter) -> LogFilter) { _filter.update(transform); refresh() }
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

private const val ERROR_SAMPLE = 100
