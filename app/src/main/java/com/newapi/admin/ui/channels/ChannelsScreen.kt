@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.channels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.DropdownField
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.theme.StatusColors

@Composable
fun ChannelsScreen(onEdit: (Int) -> Unit, vm: ChannelsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val tests by vm.tests.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val costs by vm.costs.collectAsStateWithLifecycle()
    var showFilters by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Channel?>(null) }
    var confirmDeleteDisabled by remember { mutableStateOf(false) }
    var testTarget by remember { mutableStateOf<Channel?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text(if (state.total > 0) "渠道 (${state.total})" else "渠道") },
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) { Icon(Icons.Default.FilterList, contentDescription = "筛选") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "更多") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("刷新") }, onClick = { menuOpen = false; vm.refresh() })
                            DropdownMenuItem(text = { Text("删除所有禁用渠道") }, onClick = { menuOpen = false; confirmDeleteDisabled = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEdit(0) }) { Icon(Icons.Default.Add, contentDescription = "新建渠道") }
        },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            emptyText = "没有符合条件的渠道",
            header = {
                item {
                    Column(Modifier.padding(bottom = 6.dp)) {
                        SearchField(value = filter.keyword, onValueChange = vm::setKeyword, onSearch = vm::search, placeholder = "搜索名称 / 密钥 / 模型")
                        Spacer(Modifier.height(6.dp))
                        ChipRow(
                            options = listOf("" to "全部", "enabled" to "已启用", "disabled" to "已禁用"),
                            selected = filter.status,
                            onSelect = vm::setStatus,
                        )
                        if (showFilters) {
                            Spacer(Modifier.height(6.dp))
                            val typeOptions = listOf<Pair<Int?, String>>(null to "所有类型") + ChannelTypes.names.map { (id, name) -> id to name }
                            DropdownField(label = "渠道类型", value = filter.type, options = typeOptions, onSelect = vm::setType)
                            Spacer(Modifier.height(6.dp))
                            DropdownField(label = "分组", value = filter.group, options = listOf("" to "所有分组") + groups.map { it to it }, onSelect = vm::setGroup)
                            Spacer(Modifier.height(6.dp))
                            val sortOptions = listOf("priority:desc" to "优先级 ↓", "id:desc" to "ID ↓", "id:asc" to "ID ↑", "name:asc" to "名称", "balance:desc" to "余额 ↓", "response_time:asc" to "响应时间 ↑", "test_time:desc" to "最近测试")
                            DropdownField(label = "排序", value = "${filter.sortBy}:${filter.sortOrder}", options = sortOptions, onSelect = { v -> val (b, o) = v.split(':'); vm.setSort(b, o) })
                        }
                    }
                }
            },
        ) {
            items(state.items, key = { it.id }) { c ->
                ChannelCard(
                    channel = c,
                    cost = costs[c.id],
                    test = tests[c.id],
                    onClick = { onEdit(c.id) },
                    onToggle = { vm.toggleStatus(c) },
                    onTest = { testTarget = c },
                    onQuickTest = { vm.test(c) },
                    onBalance = { vm.updateBalance(c) },
                    onCopy = { vm.copy(c) },
                    onDelete = { pendingDelete = c },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    pendingDelete?.let { c ->
        ConfirmDialog(
            title = "删除渠道",
            text = "确定删除渠道「${c.name}」(#${c.id})？此操作不可撤销。",
            onConfirm = { vm.delete(c); pendingDelete = null },
            onDismiss = { pendingDelete = null },
            confirmText = "删除",
            destructive = true,
        )
    }
    if (confirmDeleteDisabled) {
        ConfirmDialog(
            title = "删除所有禁用渠道",
            text = "将删除全部处于「手动禁用」或「自动禁用」状态的渠道，确定继续？",
            onConfirm = { vm.deleteDisabled(); confirmDeleteDisabled = false },
            onDismiss = { confirmDeleteDisabled = false },
            confirmText = "删除",
            destructive = true,
        )
    }
    testTarget?.let { c ->
        TestModelDialog(channel = c, onDismiss = { testTarget = null }, onTest = { model -> vm.test(c, model); testTarget = null })
    }
}

@Composable
private fun TestModelDialog(channel: Channel, onDismiss: () -> Unit, onTest: (String?) -> Unit) {
    var custom by remember { mutableStateOf(channel.test_model ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("测试渠道 ${channel.name}") },
        text = {
            Column {
                Text("选择一个模型进行测试，留空使用渠道默认测试模型。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = custom, onValueChange = { custom = it }, label = { Text("模型") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    channel.modelList.take(12).forEach { m ->
                        FilterChip(selected = custom == m, onClick = { custom = m }, label = { Text(m, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onTest(custom.trim().ifBlank { null }) }) { Text("开始测试") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ChannelCard(
    channel: Channel,
    cost: UpstreamRateSummary?,
    test: ChannelTestState?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onQuickTest: () -> Unit,
    onBalance: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val enabled = channel.status == ChannelStatus.ENABLED
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#${channel.id}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(channel.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InfoChip(ChannelTypes.name(channel.type))
                        when (channel.status) {
                            ChannelStatus.ENABLED -> OkChip("已启用")
                            ChannelStatus.MANUAL_DISABLED -> StatusChip("手动禁用", StatusColors.neutral, StatusColors.neutralContainer)
                            else -> BadChip(ChannelStatus.label(channel.status))
                        }
                        if (!channel.tag.isNullOrBlank()) StatusChip("标签 ${channel.tag}", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                        channel.channel_info?.takeIf { it.is_multi_key }?.let { WarnChip("多密钥 ×${it.multi_key_size}") }
                        // Fork: in-flight requests on this node against the channel's concurrency limit.
                        val limit = channel.maxConcurrency
                        if (limit > 0 || channel.in_flight > 0) {
                            val text = if (limit > 0) "并发 ${channel.in_flight}/$limit" else "进行中 ${channel.in_flight}"
                            if (limit > 0 && channel.in_flight >= limit) WarnChip(text) else InfoChip(text)
                        }
                        // Fork profit control: groups for which this channel costs more than the margin floor allows.
                        val failing = cost?.failing_groups.orEmpty()
                        if (failing.isNotEmpty()) BadChip("利润不达标 ${failing.take(2).joinToString("、")}${if (failing.size > 2) " 等${failing.size}个" else ""}")
                        else if (cost != null && cost.basis.known) StatusChip("成本×${com.newapi.admin.ui.common.trimNumber(cost.basis.ratio)}" + if (cost.basis.stale) "（过期）" else "", StatusColors.neutral, StatusColors.neutralContainer)
                    }
                }
                IconButton(onClick = onQuickTest, enabled = test?.running != true) {
                    if (test?.running == true) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.PlayArrow, contentDescription = "测试", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (enabled) "禁用" else "启用") }, onClick = { menu = false; onToggle() })
                        DropdownMenuItem(text = { Text("选择模型测试…") }, onClick = { menu = false; onTest() })
                        DropdownMenuItem(text = { Text("更新余额") }, onClick = { menu = false; onBalance() })
                        DropdownMenuItem(text = { Text("编辑") }, onClick = { menu = false; onClick() })
                        DropdownMenuItem(text = { Text("复制渠道") }, onClick = { menu = false; onCopy() })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyValue("优先级 / 权重", "${channel.priority ?: 0} / ${channel.weight ?: 0}", Modifier.weight(1f))
                KeyValue("余额", if (channel.balance == 0.0) "—" else Format.usd(channel.balance), Modifier.weight(1f))
                KeyValue("已用", Format.quota(channel.used_quota), Modifier.weight(1f))
                KeyValue(
                    "响应", if (channel.response_time <= 0) "未测试" else Format.millis(channel.response_time), Modifier.weight(1f),
                    valueColor = when {
                        channel.response_time <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        channel.response_time > 5000 -> StatusColors.bad
                        channel.response_time > 2000 -> StatusColors.warn
                        else -> StatusColors.ok
                    },
                )
            }
            Spacer(Modifier.height(6.dp))
            val models = channel.modelList
            Text(
                "${models.size} 个模型 · 分组 ${channel.group.ifBlank { "default" }}" + (if (models.isNotEmpty()) " · " + models.take(4).joinToString(", ") + (if (models.size > 4) " …" else "") else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 10.dp),
            )
            if (test != null && !test.running && test.ok != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (test.ok) "✓ 测试通过 ${String.format(java.util.Locale.US, "%.2f", test.seconds)}s" else "✗ ${test.message.ifBlank { "测试失败" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (test.ok) StatusColors.ok else StatusColors.bad,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
        }
    }
}
