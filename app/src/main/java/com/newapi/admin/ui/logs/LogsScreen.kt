@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.logs

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import com.newapi.admin.ui.common.SectionTitle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.theme.StatusColors

@Composable
fun LogsScreen(vm: LogsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val stat by vm.stat.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }
    val isDefaultFilter = filter == LogFilter()
    val openSheet = { vm.openDraft(); showSheet = true }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text(if (state.total > 0) "日志 (${state.total})" else "日志") },
                actions = {
                    IconButton(onClick = openSheet) {
                        Icon(Icons.Default.FilterList, contentDescription = "筛选", tint = if (isDefaultFilter) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { vm.refresh(silent = true) }) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                },
            )
        },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            emptyText = "该条件下没有日志",
            header = {
                item {
                    Column(Modifier.padding(bottom = 6.dp)) {
                        stat?.let { st ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    StatCell("消费", Format.quota(st.quota), Modifier.weight(1f))
                                    StatCell("RPM", st.rpm.toString(), Modifier.weight(1f))
                                    StatCell("TPM", Format.number(st.tpm), Modifier.weight(1f))
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = openSheet).padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                filter.summary(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDefaultFilter) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text("修改", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
        ) {
            items(state.items, key = { it.id }) { log ->
                LogCard(log)
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (showSheet) {
        LogFilterSheet(
            draft = draft,
            onEdit = vm::editDraft,
            onReset = vm::resetDraft,
            onApply = { vm.applyDraft(); showSheet = false },
            onDismiss = { showSheet = false },
        )
    }
}

@Composable
private fun LogFilterSheet(
    draft: LogFilter,
    onEdit: ((LogFilter) -> LogFilter) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zone = ZoneId.systemDefault()
    var startDate by remember { mutableStateOf(if (draft.customStart > 0) Instant.ofEpochSecond(draft.customStart).atZone(zone).toLocalDate() else LocalDate.now()) }
    var endDate by remember { mutableStateOf(if (draft.customEnd > 0) Instant.ofEpochSecond(draft.customEnd).atZone(zone).toLocalDate() else LocalDate.now()) }
    var startTime by remember { mutableStateOf(if (draft.customStart > 0) Instant.ofEpochSecond(draft.customStart).atZone(zone).toLocalTime().format(hhmm) else "00:00") }
    var endTime by remember { mutableStateOf(if (draft.customEnd > 0) Instant.ofEpochSecond(draft.customEnd).atZone(zone).toLocalTime().format(hhmm) else "23:59") }
    var showDates by remember { mutableStateOf(false) }

    fun commitCustom() {
        val s = toEpoch(startDate, startTime, "00:00")
        val e = toEpoch(endDate, endTime, "23:59")
        onEdit { it.copy(customStart = minOf(s, e), customEnd = maxOf(s, e)) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("筛选日志", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onReset) { Text("重置") }
            }
            SectionTitle("类型")
            ChipRow(options = LogType.filterOptions, selected = draft.type, onSelect = { t -> onEdit { it.copy(type = t) } })
            SectionTitle("时间范围")
            ChipRow(options = TimeRange.entries.map { it to it.label }, selected = draft.range, onSelect = { r -> onEdit { it.copy(range = r) }; if (r == TimeRange.CUSTOM) commitCustom() })
            if (draft.range == TimeRange.CUSTOM) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showDates = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${startDate.format(ymd)}  ~  ${endDate.format(ymd)}")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(startTime, { v -> startTime = v.filter { c -> c.isDigit() || c == ':' }.take(5); commitCustom() }, label = { Text("开始时间 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(endTime, { v -> endTime = v.filter { c -> c.isDigit() || c == ':' }.take(5); commitCustom() }, label = { Text("结束时间 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text(
                    "${Format.time(toEpoch(startDate, startTime, "00:00"))}  →  ${Format.time(toEpoch(endDate, endTime, "23:59"))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
            SectionTitle("条件")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.username, { v -> onEdit { it.copy(username = v) } }, label = { Text("用户名") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(draft.tokenName, { v -> onEdit { it.copy(tokenName = v) } }, label = { Text("令牌名") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.modelName, { v -> onEdit { it.copy(modelName = v) } }, label = { Text("模型") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(draft.channel, { v -> onEdit { it.copy(channel = v.filter { c -> c.isDigit() }) } }, label = { Text("渠道 ID") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.group, { v -> onEdit { it.copy(group = v) } }, label = { Text("分组") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(draft.requestId, { v -> onEdit { it.copy(requestId = v) } }, label = { Text("请求 ID") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { if (draft.range == TimeRange.CUSTOM) commitCustom(); onApply() }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("应用筛选") }
        }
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

private val hhmm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val ymd: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun toEpoch(date: LocalDate, time: String, fallback: String): Long {
    val t = runCatching { LocalTime.parse(time, hhmm) }.getOrElse { LocalTime.parse(fallback, hhmm) }
    return date.atTime(t).atZone(ZoneId.systemDefault()).toEpochSecond()
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LogCard(log: LogEntry) {
    var expanded by remember(log.id) { mutableStateOf(false) }
    val isUsage = log.type == LogType.CONSUME || log.type == LogType.ERROR
    val isError = log.type == LogType.ERROR
    Card(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (isError) BorderStroke(1.dp, StatusColors.bad.copy(alpha = 0.35f)) else null,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // ── header: type · model · time ────────────────────────────────────────────
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (log.type) {
                    LogType.CONSUME -> InfoChip("消费")
                    LogType.ERROR -> BadChip("错误")
                    LogType.TOPUP -> OkChip("充值")
                    LogType.REFUND -> OkChip("退款")
                    LogType.MANAGE -> WarnChip("管理")
                    LogType.LOGIN -> StatusChip("登录", StatusColors.neutral, StatusColors.neutralContainer)
                    else -> StatusChip(LogType.label(log.type), StatusColors.neutral, StatusColors.neutralContainer)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    log.model_name.ifBlank { log.content.take(40).ifBlank { "—" } },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(Format.timeShort(log.created_at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // ── who / where: colour-coded tags so the eye can find user, key and channel instantly ─
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (log.username.isNotBlank()) FieldTag(Icons.Default.Person, "用户", log.username, FieldColors.user)
                if (log.token_name.isNotBlank()) FieldTag(Icons.Default.Key, "令牌", log.token_name, FieldColors.token)
                if (log.channel > 0) FieldTag(Icons.Default.Dns, "渠道", "#${log.channel}" + (log.channel_name?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""), FieldColors.channel)
                if (log.group.isNotBlank()) FieldTag(Icons.Default.Group, "分组", log.group, FieldColors.group)
            }

            // ── numbers ────────────────────────────────────────────────────────────────
            if (isUsage) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Metric("额度", Format.quota(log.quota), color = if (log.quota > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, emphasis = true)
                    Spacer(Modifier.width(16.dp))
                    Metric("输入", Format.number(log.prompt_tokens))
                    Spacer(Modifier.width(12.dp))
                    Metric("输出", Format.number(log.completion_tokens))
                    Spacer(Modifier.width(12.dp))
                    Metric("耗时", if (log.use_time > 0) "${log.use_time}s" else "—", color = when {
                        log.use_time <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        log.use_time > 60 -> StatusColors.bad
                        log.use_time > 20 -> StatusColors.warn
                        else -> MaterialTheme.colorScheme.onSurface
                    })
                    Spacer(Modifier.weight(1f))
                    if (log.is_stream) StatusChip("流式", StatusColors.info, StatusColors.infoContainer)
                }
            } else if (log.content.isNotBlank() && !expanded) {
                Spacer(Modifier.height(6.dp))
                Text(log.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            // ── expanded details ───────────────────────────────────────────────────────
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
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
                    DetailLine("模型", log.model_name, FieldColors.model)
                    DetailLine("用户", if (log.user_id > 0) "${log.username}  (ID ${log.user_id})" else log.username, FieldColors.user)
                    DetailLine("令牌", if (log.token_id > 0) "${log.token_name}  (ID ${log.token_id})" else log.token_name, FieldColors.token)
                    DetailLine("渠道", if (log.channel > 0) "#${log.channel} ${log.channel_name.orEmpty()}" else "", FieldColors.channel)
                    DetailLine("分组", log.group, FieldColors.group)
                    DetailLine("来源 IP", log.ip, mono = true)
                    DetailLine("请求 ID", log.request_id, mono = true)
                    DetailLine("上游请求 ID", log.upstream_request_id, mono = true)
                    DetailLine("日志 ID", log.id.toString(), mono = true)
                }
                if (isUsage) {
                    DetailSection("计费") {
                        DetailLine("额度", Format.quota(log.quota) + "  (${log.quota} 原始额度)", MaterialTheme.colorScheme.primary)
                        DetailLine("输入 tokens", log.prompt_tokens.toString())
                        DetailLine("输出 tokens", log.completion_tokens.toString())
                        DetailLine("耗时", if (log.use_time > 0) "${log.use_time} s" + (if (log.is_stream) "（流式）" else "") else "")
                    }
                }
                val extra = parseOther(log.other)
                if (extra.isNotEmpty()) {
                    DetailSection("附加信息") {
                        extra.forEach { (k, v) -> DetailLine(otherLabel(k), v, mono = k !in prettyKeys) }
                    }
                }
            }
        }
    }
}

/** Colours used consistently for the same kind of field across list rows and detail lines. */
private object FieldColors {
    val user = Color(0xFF7C3AED)
    val token = Color(0xFF0F766E)
    val channel = Color(0xFF2563EB)
    val group = Color(0xFF6B7280)
    val model = Color(0xFFB45309)
}

@Composable
private fun FieldTag(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color.copy(alpha = 0.8f))
        Spacer(Modifier.width(4.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Metric(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface, emphasis: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = if (emphasis) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Medium,
            color = color,
        )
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
