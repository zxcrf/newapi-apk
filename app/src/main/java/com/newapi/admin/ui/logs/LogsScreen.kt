@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.logs

import androidx.compose.animation.AnimatedVisibility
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
import com.newapi.admin.ui.common.DetailRow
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
    var showFilters by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text(if (state.total > 0) "日志 (${state.total})" else "日志") },
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) {
                        Icon(Icons.Default.FilterList, contentDescription = "筛选", tint = if (filter.hasTextFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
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
                        ChipRow(options = LogType.filterOptions, selected = filter.type, onSelect = vm::setType)
                        Spacer(Modifier.height(4.dp))
                        ChipRow(options = TimeRange.entries.map { it to it.label }, selected = filter.range, onSelect = vm::setRange)
                        AnimatedVisibility(visible = showFilters) {
                            Column(Modifier.padding(top = 6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(filter.username, { v -> vm.update { it.copy(username = v) } }, label = { Text("用户名") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(filter.tokenName, { v -> vm.update { it.copy(tokenName = v) } }, label = { Text("令牌名") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(filter.modelName, { v -> vm.update { it.copy(modelName = v) } }, label = { Text("模型") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(filter.channel, { v -> vm.update { it.copy(channel = v.filter { c -> c.isDigit() }) } }, label = { Text("渠道 ID") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(filter.group, { v -> vm.update { it.copy(group = v) } }, label = { Text("分组") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(filter.requestId, { v -> vm.update { it.copy(requestId = v) } }, label = { Text("请求 ID") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = vm::clearText) { Text("清除") }
                                    Spacer(Modifier.width(8.dp))
                                    Button(onClick = { vm.apply(); showFilters = false }) { Text("应用筛选") }
                                }
                            }
                        }
                        stat?.let { st ->
                            Spacer(Modifier.height(6.dp))
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    StatCell("消费", Format.quota(st.quota), Modifier.weight(1f))
                                    StatCell("RPM", st.rpm.toString(), Modifier.weight(1f))
                                    StatCell("TPM", Format.number(st.tpm), Modifier.weight(1f))
                                }
                            }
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
    Card(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (log.username.isNotBlank()) Meta("用户", log.username)
                if (log.token_name.isNotBlank()) Meta("令牌", log.token_name)
                if (log.channel > 0) Meta("渠道", "#${log.channel}" + (log.channel_name?.let { " $it" } ?: ""))
                if (log.type == LogType.CONSUME || log.type == LogType.ERROR) {
                    Meta("额度", Format.quota(log.quota), highlight = true)
                    Meta("Tokens", "${Format.number(log.prompt_tokens)} → ${Format.number(log.completion_tokens)}")
                    if (log.use_time > 0) Meta("耗时", "${log.use_time}s" + if (log.is_stream) " 流式" else "")
                }
                if (log.group.isNotBlank()) Meta("分组", log.group)
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                if (log.content.isNotBlank()) {
                    Text(log.content, style = MaterialTheme.typography.bodySmall, fontFamily = if (log.type == LogType.ERROR) FontFamily.Monospace else FontFamily.Default)
                    Spacer(Modifier.height(6.dp))
                }
                DetailRow("时间", Format.time(log.created_at))
                DetailRow("日志 ID", log.id.toString())
                DetailRow("请求 ID", log.request_id)
                DetailRow("上游请求 ID", log.upstream_request_id)
                DetailRow("IP", log.ip)
                DetailRow("令牌 ID", if (log.token_id > 0) log.token_id.toString() else "")
                DetailRow("用户 ID", if (log.user_id > 0) log.user_id.toString() else "")
                if (log.other.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("附加信息", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(prettyOther(log.other), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun Meta(label: String, value: String, highlight: Boolean = false) {
    Row {
        Text("$label ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Renders the `other` JSON blob as `key: value` lines, skipping noisy nested objects. */
private fun prettyOther(other: String): String = try {
    val obj = com.newapi.admin.data.AppJson.parseToJsonElement(other) as? kotlinx.serialization.json.JsonObject
    obj?.entries?.joinToString("\n") { (k, v) ->
        val text = when (v) {
            is kotlinx.serialization.json.JsonPrimitive -> v.content
            else -> v.toString().take(200)
        }
        "$k: $text"
    } ?: other
} catch (e: Exception) {
    other
}
