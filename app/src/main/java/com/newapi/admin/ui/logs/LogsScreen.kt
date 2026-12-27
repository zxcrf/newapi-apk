@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.logs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.DenseChips
import com.newapi.admin.ui.common.FilterStrip
import com.newapi.admin.ui.common.FormSheet
import com.newapi.admin.ui.common.MenuChip
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PickerChip
import com.newapi.admin.ui.common.PickerField
import com.newapi.admin.ui.common.PickerOption
import com.newapi.admin.ui.common.PickerSheet
import com.newapi.admin.ui.common.ScrollToTopOnChange
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.theme.StatusColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Composable
fun LogsScreen(vm: LogsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val stat by vm.stat.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val pickerData by vm.pickerData.collectAsStateWithLifecycle()
    val pickerLoading by vm.pickerLoading.collectAsStateWithLifecycle()
    val hidden by Graph.logPrivacy.hidden.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<LogField?>(null) }
    val openSheet = { vm.openDraft(); showSheet = true }

    LaunchedEffect(Unit) {
        LogFilterRequest.pending.collect { request ->
            if (request != null) { LogFilterRequest.pending.value = null; vm.edit { request } }
        }
    }

    val errors by vm.errors.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    ScrollToTopOnChange(listState, filter.toString())
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column {
                CompactTopBar(
                    scrollBehavior = scrollBehavior,
                    title = {
                        // Two short lines instead of one long one, so no figure is ever cut off next to the buttons.
                        Column {
                            val total = if (state.total > 0) "日志 ${state.total}" else "日志"
                            Text(
                                stat?.let { "$total · ${if (hidden) MASK else Format.quota(it.quota)}" } ?: total,
                                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            stat?.let {
                                Text(
                                    "${it.rpm} RPM · ${Format.number(it.tpm)} TPM",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = Graph.logPrivacy::toggle, modifier = Modifier.size(40.dp)) {
                            Icon(if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (hidden) "显示敏感信息" else "隐藏敏感信息")
                        }
                        IconButton(onClick = openSheet, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Tune, contentDescription = "全部筛选条件") }
                        IconButton(onClick = { vm.refresh(silent = true) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                    },
                )
                FilterStrip {
                    if (filter != LogFilter()) {
                        IconButton(onClick = { vm.edit { LogFilter() } }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.FilterListOff, contentDescription = "清除全部筛选", modifier = Modifier.size(20.dp)) }
                    }
                    MenuChip(
                        TimeRange.entries.map { it to it.label }, filter.range,
                        onSelect = { r ->
                            if (r == TimeRange.CUSTOM) { openSheet(); vm.editDraft { it.copy(range = r) } } else vm.edit { it.copy(range = r) }
                        },
                        active = filter.range != TimeRange.TODAY, label = filter.rangeLabel(),
                    )
                    MenuChip(LogType.filterOptions, filter.type, { t -> vm.edit { it.copy(type = t) } }, active = filter.type != 0, label = if (filter.type == 0) "类型" else null)
                    // Conditions in use move to the front so they are visible without scrolling the strip.
                    filter.fields.sortedBy { filter[it].isBlank() }.forEach { field ->
                        val value = filter[field]
                        PickerChip(
                            if (value.isBlank()) field.label else if (field == LogField.CHANNEL) "渠道 #$value" else field.shown(value, hidden).let { if (it == MASK) "${field.label} $it" else it },
                            active = value.isNotBlank(), onClick = { picking = field }, onClear = { vm.edit { it.with(field, "") } },
                        )
                    }
                    if (filter.requestId.isNotBlank()) {
                        PickerChip("请求 ${filter.requestId.take(8)}…", active = true, onClick = openSheet, onClear = { vm.edit { it.copy(requestId = "") } })
                    }
                }
            }
        },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            listState = listState,
            emptyText = "该条件下没有日志",
            header = errors?.let { digest -> { item(key = "errors") { ErrorDigestStrip(digest, filter, hidden, onFilter = vm::edit) } } },
        ) {
            items(state.items, key = { it.id }) { log ->
                LogCard(log, hidden, onFilter = vm::edit)
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    val fieldPicker: @Composable (LogField, LogFilter, (String) -> Unit, () -> Unit) -> Unit = { field, conditions, onPick, onDismiss ->
        if (field == LogField.MODEL) {
            val choices by vm.modelChoices.collectAsStateWithLifecycle()
            LaunchedEffect(conditions) { vm.loadModelChoices(conditions) }
            LogModelPicker(conditions.modelName, choices, onPick, onDismiss)
        } else {
            LogFieldPicker(field, conditions[field], state.items, pickerData, pickerLoading, onLoad = vm::loadPickerData, onPick = onPick, onDismiss = onDismiss)
        }
    }
    picking?.let { field ->
        fieldPicker(field, filter, { v -> picking = null; vm.edit { it.with(field, v) } }, { picking = null })
    }
    if (showSheet) {
        LogFilterSheet(
            draft = draft,
            hidden = hidden,
            onEdit = vm::editDraft,
            onReset = vm::resetDraft,
            onApply = { vm.applyDraft(); showSheet = false },
            onDismiss = { showSheet = false },
            fieldPicker = fieldPicker,
        )
    }
}

/** Offers only models that can lead somewhere: those in the matching logs, or those the site serves. */
@Composable
private fun LogModelPicker(current: String, choices: ModelChoices?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val options = remember(choices, current) {
        choices?.let { (listOf(current).filter { c -> c.isNotBlank() && c !in it.models } + it.models).map { m -> PickerOption(m, m) } }.orEmpty()
    }
    PickerSheet(
        title = "按模型筛选",
        options = options,
        selected = current,
        onPick = onPick,
        onDismiss = onDismiss,
        onClear = if (current.isNotBlank()) ({ onPick("") }) else null,
        onCustom = onPick,
        loading = choices == null,
        note = choices?.note.orEmpty(),
    )
}

/** Offers values seen in the rows on screen first, then everything known to the server. Picking "" clears the field. */
@Composable
private fun LogFieldPicker(
    field: LogField,
    current: String,
    rows: List<LogEntry>,
    data: LogPickerData,
    loading: Boolean,
    onLoad: () -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(Unit) { onLoad() }
    val options = remember(field, rows, data) {
        val recent = rows.map {
            when (field) {
                LogField.USER -> it.username
                LogField.MODEL -> it.model_name
                LogField.CHANNEL -> if (it.channel > 0) it.channel.toString() else ""
                LogField.TOKEN -> it.token_name
                LogField.GROUP -> it.group
            }
        }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val known = when (field) {
            LogField.USER -> data.users
            LogField.MODEL -> emptyList()
            LogField.CHANNEL -> data.channels.map { it.first.toString() }
            LogField.TOKEN -> emptyList()
            LogField.GROUP -> data.groups
        }
        val names = if (field != LogField.CHANNEL) emptyMap() else
            rows.filter { it.channel > 0 }.associate { it.channel.toString() to it.channel_name.orEmpty() } + data.channels.associate { it.first.toString() to it.second }
        (recent + known).distinct().map { v ->
            if (field == LogField.CHANNEL) PickerOption(v, names[v].orEmpty().ifBlank { "渠道" }, "#$v") else PickerOption(v, v)
        }
    }
    PickerSheet(
        title = "按${field.label}筛选",
        options = options,
        selected = current,
        onPick = onPick,
        onDismiss = onDismiss,
        onClear = if (current.isNotBlank()) ({ onPick("") }) else null,
        // Channels are matched by id, so free text only helps when it is a number.
        onCustom = { typed -> if (field != LogField.CHANNEL || typed.any { it.isDigit() }) onPick(typed) },
        loading = loading && field != LogField.TOKEN,
    )
}

@Composable
private fun LogFilterSheet(
    draft: LogFilter,
    hidden: Boolean,
    onEdit: ((LogFilter) -> LogFilter) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    fieldPicker: @Composable (LogField, LogFilter, (String) -> Unit, () -> Unit) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    var startDate by remember { mutableStateOf(if (draft.customStart > 0) Instant.ofEpochSecond(draft.customStart).atZone(zone).toLocalDate() else LocalDate.now()) }
    var endDate by remember { mutableStateOf(if (draft.customEnd > 0) Instant.ofEpochSecond(draft.customEnd).atZone(zone).toLocalDate() else LocalDate.now()) }
    var startTime by remember { mutableStateOf(if (draft.customStart > 0) Instant.ofEpochSecond(draft.customStart).atZone(zone).toLocalTime() else LocalTime.MIN) }
    var endTime by remember { mutableStateOf(if (draft.customEnd > 0) Instant.ofEpochSecond(draft.customEnd).atZone(zone).toLocalTime() else LocalTime.of(23, 59)) }
    var showDates by remember { mutableStateOf(false) }
    var editingStart by remember { mutableStateOf<Boolean?>(null) }
    var picking by remember { mutableStateOf<LogField?>(null) }

    fun commitCustom() {
        val s = startDate.atTime(startTime).atZone(zone).toEpochSecond()
        // The end minute is included in full.
        val e = endDate.atTime(endTime.withSecond(59)).atZone(zone).toEpochSecond()
        onEdit { it.copy(customStart = minOf(s, e), customEnd = maxOf(s, e)) }
    }

    FormSheet(
        title = "筛选日志",
        onDismiss = onDismiss,
        confirmText = "应用",
        onConfirm = { if (draft.range == TimeRange.CUSTOM) commitCustom(); onApply() },
    ) {
        SectionTitle("时间范围")
        ChipRow(options = TimeRange.entries.map { it to it.label }, selected = draft.range, onSelect = { r -> onEdit { it.copy(range = r) }; if (r == TimeRange.CUSTOM) commitCustom() })
        if (draft.range == TimeRange.CUSTOM) {
            OutlinedButton(onClick = { showDates = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${startDate.format(ymd)}  ~  ${endDate.format(ymd)}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editingStart = true }, modifier = Modifier.weight(1f)) { Text("从 ${startTime.format(hhmm)}") }
                OutlinedButton(onClick = { editingStart = false }, modifier = Modifier.weight(1f)) { Text("到 ${endTime.format(hhmm)}") }
            }
        }
        SectionTitle("类型")
        ChipRow(options = LogType.filterOptions, selected = draft.type, onSelect = { t -> onEdit { it.copy(type = t) } })
        SectionTitle("条件")
        // The request id takes the free cell next to the last (odd) field.
        draft.fields.chunked(2).forEach { pair ->
            Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { field -> PickerField(field.label, field.shown(draft[field], hidden), onClick = { picking = field }, modifier = Modifier.weight(1f)) }
                if (pair.size == 1) {
                    OutlinedTextField(draft.requestId, { v -> onEdit { it.copy(requestId = v) } }, label = { Text("请求 ID") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        }
        TextButton(onClick = onReset, modifier = Modifier.align(Alignment.End)) { Text("全部重置") }
    }

    picking?.let { field ->
        fieldPicker(field, draft, { v -> picking = null; onEdit { it.with(field, v) } }, { picking = null })
    }
    editingStart?.let { isStart ->
        val initial = if (isStart) startTime else endTime
        val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editingStart = null },
            title = { Text(if (isStart) "开始时间" else "结束时间", style = MaterialTheme.typography.titleMedium) },
            text = { TimePicker(timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val picked = LocalTime.of(timeState.hour, timeState.minute)
                    if (isStart) startTime = picked else endTime = picked
                    commitCustom()
                    editingStart = null
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { editingStart = null }) { Text("取消") } },
        )
    }

    if (showDates) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            initialSelectedEndDateMillis = endDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDates = false },
            confirmButton = {
                TextButton(onClick = {
                    val s = pickerState.selectedStartDateMillis
                    val e = pickerState.selectedEndDateMillis ?: s
                    if (s != null && e != null) {
                        startDate = Instant.ofEpochMilli(s).atZone(ZoneOffset.UTC).toLocalDate()
                        endDate = Instant.ofEpochMilli(e).atZone(ZoneOffset.UTC).toLocalDate()
                        commitCustom()
                    }
                    showDates = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showDates = false }) { Text("取消") } },
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.weight(1f), showModeToggle = false)
        }
    }
}

/** A condition's value as shown on the page; models and channel ids are not sensitive. */
private fun LogField.shown(value: String, hidden: Boolean): String =
    if (hidden && value.isNotBlank() && this != LogField.MODEL && this != LogField.CHANNEL) MASK else value

private val hhmm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val ymd: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

@Composable
fun LogCard(entry: LogEntry, hidden: Boolean, onFilter: ((LogFilter) -> LogFilter) -> Unit) {
    val log = remember(entry, hidden) { if (hidden) entry.masked() else entry }
    var expanded by remember(log.id) { mutableStateOf(false) }
    val isUsage = log.type == LogType.CONSUME || log.type == LogType.ERROR
    val isError = log.type == LogType.ERROR
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val extra = remember(log) { LogExtra.from(log) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (isError) BorderStroke(1.dp, StatusColors.bad.copy(alpha = 0.35f)) else null,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
            // Colour is kept for what needs judging (status, first-token time) and the price. What a row is about
            // stands out by weight; who asked and how long it took stay in the background.
            // ── header: status · model · cost · time ─
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (log.type) {
                    LogType.CONSUME ->
                        if (extra.streamFailed) WarnChip(extra.streamFailure(), Modifier.padding(end = 6.dp))
                        else Icon(Icons.Default.CheckCircle, contentDescription = "成功", tint = legible(StatusColors.ok), modifier = Modifier.padding(end = 6.dp).size(14.dp))
                    LogType.ERROR -> BadChip("错误", Modifier.padding(end = 6.dp))
                    LogType.TOPUP, LogType.REFUND -> OkChip(LogType.label(log.type), Modifier.padding(end = 6.dp))
                    LogType.MANAGE -> WarnChip("管理", Modifier.padding(end = 6.dp))
                    else -> StatusChip(LogType.label(log.type), modifier = Modifier.padding(end = 6.dp))
                }
                // Rows without a model (top-ups, audit events) are all about their text, so it gets the title and a second line.
                val hasModel = log.model_name.isNotBlank()
                Text(
                    log.model_name.ifBlank { log.content.ifBlank { "—" } },
                    style = if (hasModel) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (hasModel) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    maxLines = if (hasModel) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isUsage) {
                    if (!log.is_stream) StatusChip("非流", modifier = Modifier.padding(start = 6.dp))
                    Text(
                        Format.quota(log.quota), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                        color = if (log.quota > 0) MaterialTheme.colorScheme.primary else muted, modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(Format.logTime(log.created_at), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 8.dp))
            }

            // ── where: a fixed two-column grid, so the same field is always in the same place ─
            if (log.channel > 0 || log.group.isNotBlank()) {
                Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldText(Icons.Default.Group, "分组", log.group, Modifier.weight(1f))
                    FieldText(Icons.Default.Dns, "渠道", if (log.channel > 0) "#${log.channel} ${log.channel_name.orEmpty()}".trim() else "", Modifier.weight(1f))
                }
            }

            // ── tokens: weighted columns keep the row from ever wrapping ──
            if (isUsage) {
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Metric("入", compactTokens(extra.totalInput), Modifier.weight(1f))
                    Metric("出", compactTokens(log.completion_tokens), Modifier.weight(1f))
                    val wrote = extra.cacheWrite > 0
                    Metric("缓存", extra.cacheHit?.let { "${compactTokens(extra.cacheRead)} ${it.toInt()}%" } ?: "—", Modifier.weight(if (wrote) 1.7f else 2.7f))
                    if (wrote) Metric("写", compactTokens(extra.cacheWrite), Modifier.weight(1f))
                }
            }

            // ── background: who, and how fast ──
            if (log.username.isNotBlank() || isUsage) {
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(log.username, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (isUsage) {
                        if (log.is_stream && extra.frtSeconds > 0) QuietMetric("首字", fmtSeconds(extra.frtSeconds), frtColor(extra.frtSeconds))
                        if (log.use_time > 0) QuietMetric("耗时", "${log.use_time}s", muted)
                    }
                }
            }
            if (!isUsage && log.content.isNotBlank() && log.model_name.isNotBlank() && !expanded) {
                Text(log.content, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }

            // ── expanded details ───────────────────────────────────────────────────────
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                OnlyThisRow(entry, onFilter)
                if (log.content.isNotBlank()) {
                    Surface(
                        color = if (isError) StatusColors.badContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            log.content,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) StatusColors.bad else MaterialTheme.colorScheme.onSurface,
                            fontFamily = if (isError) FontFamily.Monospace else FontFamily.Default,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                DetailSection("请求") {
                    DetailLine("时间", Format.time(log.created_at))
                    DetailLine("模型", log.model_name)
                    DetailLine("用户", if (log.user_id > 0) "${log.username}  (ID ${log.user_id})" else log.username)
                    DetailLine("令牌", if (log.token_id > 0) "${log.token_name}  (ID ${log.token_id})" else log.token_name)
                    DetailLine("渠道", if (log.channel > 0) "#${log.channel} ${log.channel_name.orEmpty()}" else "")
                    DetailLine("分组", log.group)
                    DetailLine("来源 IP", log.ip, mono = true)
                    DetailLine("请求 ID", log.request_id, mono = true)
                    DetailLine("上游请求 ID", log.upstream_request_id, mono = true)
                    DetailLine("日志 ID", log.id.toString(), mono = true)
                }
                if (isUsage) {
                    DetailSection("计费与性能") {
                        DetailLine("额度", Format.quota(log.quota) + "  (${log.quota} 原始额度)", MaterialTheme.colorScheme.primary)
                        DetailLine("计费方式", extra.billingSummary())
                        if (extra.modelPrice > 0) DetailLine("按次价格", Format.usd(extra.modelPrice, 4))
                        else {
                            DetailLine("模型倍率", if (extra.modelRatio > 0) "${trim(extra.modelRatio)}（输入 ${extra.pricePerM(extra.modelRatio)}/M）" else "")
                            DetailLine("补全倍率", if (extra.completionRatio > 0) "${trim(extra.completionRatio)}（输出 ${extra.pricePerM(extra.modelRatio * extra.completionRatio)}/M）" else "")
                            DetailLine("分组倍率", if (extra.groupRatio > 0) trim(extra.groupRatio) + extra.ratioSourceSuffix() else "")
                            DetailLine("缓存倍率", if (extra.cacheRatio > 0) trim(extra.cacheRatio) else "")
                        }
                        DetailLine("输入 tokens", groupDigits(extra.totalInput) + if (extra.cacheRead + extra.cacheWrite > 0) "（未命中缓存 ${groupDigits(extra.uncachedInput)}）" else "")
                        DetailLine("输出 tokens", groupDigits(log.completion_tokens))
                        DetailLine("缓存读取", if (extra.cacheRead > 0) groupDigits(extra.cacheRead) else "")
                        DetailLine("缓存创建", if (extra.cacheWrite > 0) groupDigits(extra.cacheWrite) + (if (extra.cacheWrite5m > 0 || extra.cacheWrite1h > 0) "（5m ${groupDigits(extra.cacheWrite5m)} · 1h ${groupDigits(extra.cacheWrite1h)}）" else "") else "")
                        DetailLine("首字延迟", if (extra.frtSeconds > 0) String.format(java.util.Locale.US, "%.2f s", extra.frtSeconds) else "", frtColor(extra.frtSeconds))
                        DetailLine("总耗时", if (log.use_time > 0) "${log.use_time} s" + (if (log.is_stream) "（流式）" else "") else "")
                        DetailLine("缓存命中率", extra.cacheHit?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "")
                        DetailLine("生成速度", extra.tokensPerSecond(log)?.let { String.format(java.util.Locale.US, "%.1f tokens/s", it) } ?: "")
                        DetailLine("上游模型", if (extra.isMapped) extra.upstreamModel else "")
                        DetailLine("流结束", extra.streamEnd)
                    }
                }
                // Free-form metadata can name anyone, so it is left out as a whole while names are hidden.
                val others = if (hidden) emptyList() else parseOther(log.other)
                if (others.isNotEmpty()) {
                    DetailSection("附加信息") {
                        others.forEach { (k, v) -> DetailLine(otherLabel(k), v, mono = k !in prettyKeys) }
                    }
                }
            }
        }
    }
}

/** Values pulled from the log's `other` JSON that drive the timing / token / billing panels. */
internal class LogExtra(
    val frtMs: Double,
    val promptTokens: Long,
    /** Anthropic counts cached tokens apart from the prompt; everyone else includes them. */
    private val claude: Boolean,
    val cacheRead: Long,
    val cacheWrite5m: Long,
    val cacheWrite1h: Long,
    val cacheWriteRaw: Long,
    val modelRatio: Double,
    val completionRatio: Double,
    val groupRatio: Double,
    /** Fork: "user" = the user's exclusive ratio, "user_group" = the user group's special ratio. */
    val groupRatioSource: String,
    val cacheRatio: Double,
    val modelPrice: Double,
    val billingMode: String,
    val upstreamModel: String,
    val isMapped: Boolean,
    val streamEnd: String,
    val streamFailed: Boolean,
    private val streamEndReason: String,
) {
    val frtSeconds: Double get() = if (frtMs > 0) frtMs / 1000.0 else 0.0

    fun ratioSourceSuffix(): String = when (groupRatioSource) {
        "user" -> "（用户专属）"
        "user_group" -> "（用户分组特殊）"
        else -> ""
    }
    val cacheWrite: Long get() = if (cacheWrite5m > 0 || cacheWrite1h > 0) cacheWrite5m + cacheWrite1h else cacheWriteRaw

    // A prompt smaller than its cached part can only be one that leaves the cache out.
    private val cacheApart: Boolean get() = claude || cacheRead + cacheWrite > promptTokens
    val totalInput: Long get() = if (cacheApart) promptTokens + cacheRead + cacheWrite else promptTokens
    val uncachedInput: Long get() = totalInput - cacheRead - cacheWrite
    /** Share of the input that came from the cache, in percent; null when nothing did. */
    val cacheHit: Double? get() = if (cacheRead > 0) cacheRead * 100.0 / totalInput else null

    fun streamFailure(): String = when (streamEndReason) {
        "client_gone" -> "客户端断开"
        "timeout" -> "超时"
        else -> "流异常"
    }

    fun tokensPerSecond(log: LogEntry): Double? =
        if (log.use_time > 0 && log.completion_tokens > 0) log.completion_tokens.toDouble() / log.use_time else null

    /** Price of one million tokens at the given effective ratio (ratio 1 == quota 1 per token). */
    fun pricePerM(ratio: Double): String = Format.quota((ratio * (if (groupRatio > 0) groupRatio else 1.0) * 1_000_000).toLong())

    fun billingSummary(): String {
        val parts = mutableListOf<String>()
        if (modelPrice > 0) parts += "按次 ${Format.usd(modelPrice, 4)}"
        else if (modelRatio > 0) parts += "${pricePerM(modelRatio)} / ${pricePerM(modelRatio * (if (completionRatio > 0) completionRatio else 1.0))} /M"
        if (billingMode.isNotBlank() && billingMode != "default") parts += billingMode
        if (groupRatio > 0 && (groupRatio != 1.0 || groupRatioSource.isNotBlank())) parts += "分组×${trim(groupRatio)}" + ratioSourceSuffix()
        if (isMapped && upstreamModel.isNotBlank()) parts += "→ $upstreamModel"
        return parts.joinToString(" · ")
    }

    companion object {
        fun from(log: LogEntry): LogExtra {
            val o = try {
                com.newapi.admin.data.AppJson.parseToJsonElement(log.other) as? kotlinx.serialization.json.JsonObject
            } catch (e: Exception) { null }
            fun d(k: String): Double = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
            fun l(k: String): Long = d(k).toLong()
            fun str(k: String): String = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content ?: ""
            fun b(k: String): Boolean = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
            val stream = o?.get("stream_status") as? kotlinx.serialization.json.JsonObject
            val streamEnd = listOfNotNull(
                (stream?.get("end_reason") as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
                (stream?.get("end_error") as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            return LogExtra(
                frtMs = d("frt"),
                promptTokens = log.prompt_tokens,
                claude = b("claude"),
                cacheRead = l("cache_tokens"),
                cacheWrite5m = l("cache_creation_tokens_5m"),
                cacheWrite1h = l("cache_creation_tokens_1h"),
                cacheWriteRaw = l("cache_creation_tokens"),
                modelRatio = d("model_ratio"),
                completionRatio = d("completion_ratio"),
                groupRatio = d("group_ratio"),
                groupRatioSource = str("group_ratio_source"),
                cacheRatio = d("cache_ratio"),
                modelPrice = d("model_price"),
                billingMode = str("billing_mode"),
                upstreamModel = str("upstream_model_name"),
                isMapped = b("is_model_mapped"),
                streamEnd = streamEnd,
                streamFailed = (stream?.get("status") as? kotlinx.serialization.json.JsonPrimitive)?.content == "error",
                streamEndReason = (stream?.get("end_reason") as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
            )
        }
    }
}

private fun trim(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(java.util.Locale.US, "%.4g", v)
private fun groupDigits(n: Long): String = String.format(java.util.Locale.US, "%,d", n)

@Composable
private fun frtColor(seconds: Double): Color = when (FirstTokenPace.of(seconds)) {
    FirstTokenPace.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    FirstTokenPace.FINE -> legible(StatusColors.ok)
    FirstTokenPace.SLOW -> legible(Color(0xFFCA8A04))
    FirstTokenPace.BAD -> legible(StatusColors.bad)
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = labelColor)) { append(label); append(' ') }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(value) }
        },
        modifier = modifier, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** Like [Metric], but for figures that should not compete with the ones above them. */
@Composable
private fun QuietMetric(label: String, value: String, color: Color) = Text(
    buildAnnotatedString { append(label); append(' '); withStyle(SpanStyle(color = color)) { append(value) } },
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
)

/** "Show only this …" shortcuts: narrows the list to a value of the expanded row without typing it. */
@Composable
private fun OnlyThisRow(log: LogEntry, onFilter: ((LogFilter) -> LogFilter) -> Unit) {
    val values = listOf(
        LogField.GROUP to log.group,
        LogField.USER to log.username,
        LogField.CHANNEL to (if (log.channel > 0) log.channel.toString() else ""),
        LogField.MODEL to log.model_name,
        LogField.TOKEN to log.token_name,
    ).filter { (field, value) -> value.isNotBlank() && (field == LogField.USER || LogType.auditCategory(log.type) == null) }
    if (values.isEmpty()) return
    DenseChips {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("只看此", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            values.forEach { (field, value) ->
                AssistChip(onClick = { onFilter { it.with(field, value) } }, label = { Text(field.label) })
            }
        }
    }
}

/** 3,705 · 18.8K · 188K · 1.2M — keeps every token figure at most five characters wide. */
private fun compactTokens(n: Long): String = when {
    n < 10_000 -> String.format(java.util.Locale.US, "%,d", n)
    n < 100_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1000.0)
    n < 1_000_000 -> String.format(java.util.Locale.US, "%.0fK", n / 1000.0)
    else -> String.format(java.util.Locale.US, "%.2fM", n / 1_000_000.0)
}

/** Whole seconds are rounded up, so a figure never reads "10s" or "30s" while its colour says it is over the limit. */
private fun fmtSeconds(seconds: Double): String =
    if (seconds <= 0) "—" else if (seconds < 10) String.format(java.util.Locale.US, "%.1fs", seconds) else "${kotlin.math.ceil(seconds).toLong()}s"

/** Icon + value on one line; renders an empty cell for a blank value so the grid keeps its columns. */
@Composable
private fun FieldText(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (value.isNotBlank()) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
            Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
    content()
}

@Composable
private fun DetailLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface, mono: Boolean = false) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(88.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (color != MaterialTheme.colorScheme.onSurface) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
    }
}

private val otherLabels = mapOf(
    "model_ratio" to "模型倍率", "completion_ratio" to "补全倍率", "group_ratio" to "分组倍率", "model_price" to "模型单价",
    "cache_ratio" to "缓存倍率", "cache_tokens" to "缓存 tokens", "cache_creation_tokens" to "缓存写入 tokens", "frt" to "首字延迟 (ms)",
    "upstream_model_name" to "上游模型", "is_model_mapped" to "模型重定向", "reasoning_effort" to "推理强度", "billing_mode" to "计费模式",
    "request_path" to "请求路径", "text_input" to "文本输入", "text_output" to "文本输出", "image" to "图片", "audio" to "音频",
    "web_search" to "联网搜索", "user_group_ratio" to "用户分组倍率", "admin_info" to "管理信息", "stream_status" to "流状态",
    "login_method" to "登录方式", "user_agent" to "User-Agent", "op" to "操作", "audit_info" to "审计", "reason" to "原因",
    "group_ratio_source" to "倍率来源", "admin_info.estimate_skipped" to "跳过入口预估", "admin_info.local_count_tokens" to "本地计算 tokens",
    "action" to "动作", "route" to "接口", "status" to "HTTP 状态", "success" to "成功", "auth_method" to "认证方式",
)
private val prettyKeys = otherLabels.keys
private fun otherLabel(key: String): String = otherLabels[key] ?: key

/** Flattens the `other` JSON blob into label/value pairs, expanding one level of nested objects. */
private fun parseOther(other: String): List<Pair<String, String>> = try {
    val obj = com.newapi.admin.data.AppJson.parseToJsonElement(other) as? kotlinx.serialization.json.JsonObject
    val out = mutableListOf<Pair<String, String>>()
    obj?.entries?.forEach { (k, v) ->
        when (v) {
            is kotlinx.serialization.json.JsonPrimitive -> out += k to v.content
            is kotlinx.serialization.json.JsonObject -> v.entries.forEach { (ck, cv) ->
                out += "$k.$ck" to (if (cv is kotlinx.serialization.json.JsonPrimitive) cv.content else cv.toString().take(160))
            }
            else -> out += k to v.toString().take(160)
        }
    }
    out
} catch (e: Exception) {
    if (other.isBlank()) emptyList() else listOf("raw" to other)
}

/**
 * Errors of the selected range in one scrollable line: how many, then the channels (with an icon) and the models
 * they pile up on. It takes the full width of the list so chips scroll off at the screen edge.
 */
@Composable
private fun ErrorDigestStrip(digest: ErrorDigest, filter: LogFilter, hidden: Boolean, onFilter: ((LogFilter) -> LogFilter) -> Unit) {
    val bad = legible(StatusColors.bad)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    DenseChips {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (filter.type == LogType.ERROR) {
                Text("错误 ${digest.total}", style = MaterialTheme.typography.labelLarge, color = bad)
            } else {
                AssistChip(
                    onClick = { onFilter { it.copy(type = LogType.ERROR) } }, label = { Text("错误 ${digest.total}") },
                    colors = AssistChipDefaults.assistChipColors(labelColor = bad), border = BorderStroke(1.dp, bad.copy(alpha = 0.5f)),
                )
            }
            val channels = if (filter.channel.isBlank()) digest.channels else emptyList()
            val models = if (filter.modelName.isBlank()) digest.models else emptyList()
            if (digest.total > digest.sample && channels.size + models.size > 0) {
                Text("最新 ${digest.sample} 条中", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            channels.forEach { (id, name, count) ->
                AssistChip(
                    onClick = { onFilter { it.copy(type = LogType.ERROR, channel = id.toString()) } },
                    label = { Text("${if (hidden) "#$id" else name} ×$count") },
                    leadingIcon = { Icon(Icons.Default.Dns, contentDescription = "渠道", tint = muted, modifier = Modifier.size(14.dp)) },
                )
            }
            models.forEach { (model, count) ->
                AssistChip(onClick = { onFilter { it.copy(type = LogType.ERROR, modelName = model) } }, label = { Text("$model ×$count") })
            }
        }
    }
}
