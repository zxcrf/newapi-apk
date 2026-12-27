@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.logs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.FilterStrip
import com.newapi.admin.ui.common.FormSheet
import com.newapi.admin.ui.common.MenuChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PickerChip
import com.newapi.admin.ui.common.PickerField
import com.newapi.admin.ui.common.PickerOption
import com.newapi.admin.ui.common.PickerSheet
import com.newapi.admin.ui.common.ScrollToTopOnChange
import com.newapi.admin.ui.common.SectionTitle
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
    var opened by remember { mutableStateOf<LogEntry?>(null) }
    val openSheet = { vm.openDraft(); showSheet = true }

    LaunchedEffect(Unit) {
        LogFilterRequest.pending.collect { request ->
            if (request != null) { LogFilterRequest.pending.value = null; vm.edit { request } }
        }
    }

    val errors by vm.errors.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    ScrollToTopOnChange(listState, filter.toString())
    // The error line loads after the rows and would be inserted out of sight above the first one.
    LaunchedEffect(errors != null) {
        if (errors != null && listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset == 0) listState.scrollToItem(0)
    }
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
            // Rows run from edge to edge and bring their own margins.
            contentPadding = PaddingValues(bottom = 96.dp),
            listState = listState,
            emptyText = "该条件下没有日志",
            header = errors?.let { digest -> { item(key = "errors") { ErrorDigestStrip(digest, filter, hidden, onFilter = vm::edit) } } },
        ) {
            items(state.items, key = { it.id }) { log ->
                LogRow(log, hidden, onClick = { opened = log })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
    opened?.let { log ->
        LogDetailSheet(log, hidden, onFilter = { edit -> opened = null; vm.edit(edit) }, onDismiss = { opened = null })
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

/**
 * Errors of the selected range in one scrollable line: how many, then the channels (with an icon) and the models
 * they pile up on.
 */
@Composable
private fun ErrorDigestStrip(digest: ErrorDigest, filter: LogFilter, hidden: Boolean, onFilter: ((LogFilter) -> LogFilter) -> Unit) {
    val bad = legible(StatusColors.bad)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Secondary to the filters above, so its chips are lower too.
    val chip = Modifier.height(26.dp)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 28.dp) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (filter.type == LogType.ERROR) {
                Text("错误 ${digest.total}", style = MaterialTheme.typography.labelLarge, color = bad)
            } else {
                AssistChip(
                    onClick = { onFilter { it.copy(type = LogType.ERROR) } }, label = { Text("错误 ${digest.total}", style = MaterialTheme.typography.labelMedium) }, modifier = chip,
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
                    label = { Text("${if (hidden) "#$id" else name} ×$count", style = MaterialTheme.typography.labelMedium) }, modifier = chip,
                    leadingIcon = { Icon(Icons.Default.Dns, contentDescription = "渠道", tint = muted, modifier = Modifier.size(14.dp)) },
                )
            }
            models.forEach { (model, count) ->
                AssistChip(onClick = { onFilter { it.copy(type = LogType.ERROR, modelName = model) } }, label = { Text("$model ×$count", style = MaterialTheme.typography.labelMedium) }, modifier = chip)
            }
        }
    }
}
