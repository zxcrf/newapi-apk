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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.newapi.admin.data.ops.ChannelTraffic
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.FilterStrip
import com.newapi.admin.ui.common.FormSheet
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.MenuChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PickerChip
import com.newapi.admin.ui.common.PickerOption
import com.newapi.admin.ui.common.PickerSheet
import com.newapi.admin.ui.common.ScrollToTopOnChange
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.StepperField
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.trimNumber
import com.newapi.admin.ui.theme.StatusColors

private val sortOptions = listOf(
    "priority:desc" to "优先级 ↓", "id:desc" to "最新创建", "id:asc" to "最早创建", "name:asc" to "名称",
    "balance:desc" to "余额 ↓", "response_time:asc" to "响应最快", "test_time:desc" to "最近测试",
)

/** [onOpenLogs] takes a channel id and whether only its errors are wanted. */
@Composable
fun ChannelsScreen(onEdit: (Int) -> Unit, vm: ChannelsViewModel = viewModel(), onOpenLogs: (Int, Boolean) -> Unit = { _, _ -> }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val tests by vm.tests.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val costs by vm.costs.collectAsStateWithLifecycle()
    val attention by vm.attention.collectAsStateWithLifecycle()
    val troubled = attention.troubled
    val pinned = filter.isUnfiltered && state.items.isNotEmpty() && (attention.autoDisabled.isNotEmpty() || troubled.isNotEmpty())
    var pendingDelete by remember { mutableStateOf<Channel?>(null) }
    var confirmDeleteDisabled by remember { mutableStateOf(false) }
    var testTarget by remember { mutableStateOf<Channel?>(null) }
    var routingTarget by remember { mutableStateOf<Channel?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var pickType by remember { mutableStateOf(false) }
    var pickGroup by remember { mutableStateOf(false) }

    val card: @Composable (Channel) -> Unit = { c ->
        ChannelCard(
            channel = c,
            cost = costs[c.id],
            test = tests[c.id],
            traffic = attention.traffic[c.id],
            onClick = { onEdit(c.id) },
            onToggle = { vm.toggleStatus(c) },
            onTest = { testTarget = c },
            onQuickTest = { vm.test(c) },
            onRouting = { routingTarget = c },
            onLogs = { onOpenLogs(c.id, false) },
            onBalance = { vm.updateBalance(c) },
            onCopy = { vm.copy(c) },
            onDelete = { pendingDelete = c },
        )
    }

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
                        SearchField(
                            value = filter.keyword, onValueChange = vm::setKeyword, onSearch = vm::search,
                            placeholder = if (state.total > 0) "搜索 ${state.total} 个渠道：名称 / 密钥 / 模型" else "搜索名称 / 密钥 / 模型",
                        )
                    },
                    actions = {
                        IconButton(onClick = { onEdit(0) }) { Icon(Icons.Default.Add, contentDescription = "新建渠道") }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "更多") }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text("刷新") }, onClick = { menuOpen = false; vm.refresh() })
                                DropdownMenuItem(text = { Text("删除所有禁用渠道", color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; confirmDeleteDisabled = true })
                            }
                        }
                    },
                )
                FilterStrip {
                    listOf("enabled" to "已启用", "disabled" to "已禁用").forEach { (value, label) ->
                        FilterChip(selected = filter.status == value, onClick = { vm.setStatus(if (filter.status == value) "" else value) }, label = { Text(label) })
                    }
                    PickerChip(filter.group.ifEmpty { "分组" }, active = filter.group.isNotEmpty(), onClick = { pickGroup = true }, onClear = { vm.setGroup("") })
                    PickerChip(filter.type?.let(ChannelTypes::name) ?: "类型", active = filter.type != null, onClick = { pickType = true }, onClear = { vm.setType(null) })
                    MenuChip(
                        sortOptions, "${filter.sortBy}:${filter.sortOrder}",
                        onSelect = { v -> val (by, order) = v.split(':'); vm.setSort(by, order) },
                        active = filter.sortBy != "priority",
                    )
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
            emptyText = "没有符合条件的渠道",
            // Opening the tab answers "which channels need me" before anything is filtered or sorted.
            header = if (!pinned) null else ({
                item(key = "attention") { SectionTitle("需要关注 · ${attention.autoDisabled.size + troubled.size} 个") }
                items(attention.autoDisabled, key = { "pinned-${it.id}" }) { c ->
                    card(c)
                    Spacer(Modifier.height(6.dp))
                }
                items(troubled, key = { "troubled-${it.channelId}" }) { t ->
                    TroubledChannelCard(t, onClick = { onOpenLogs(t.channelId, true) })
                    Spacer(Modifier.height(6.dp))
                }
                item(key = "everything") { SectionTitle("全部渠道") }
            }),
        ) {
            items(state.items, key = { it.id }) { c ->
                card(c)
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (pickGroup) {
        PickerSheet(
            title = "按分组筛选", options = groups.map { PickerOption(it, it) }, selected = filter.group,
            onPick = { vm.setGroup(it); pickGroup = false }, onDismiss = { pickGroup = false },
            onClear = if (filter.group.isNotEmpty()) ({ vm.setGroup(""); pickGroup = false }) else null,
        )
    }
    if (pickType) {
        // Types present in the loaded list come first, then the popular ones, then the rest.
        val ids = remember { (state.items.map { it.type } + ChannelTypes.popular + ChannelTypes.names.keys).distinct() }
        PickerSheet(
            title = "按类型筛选", options = ids.map { PickerOption(it, ChannelTypes.name(it)) }, selected = filter.type,
            onPick = { vm.setType(it); pickType = false }, onDismiss = { pickType = false },
            onClear = if (filter.type != null) ({ vm.setType(null); pickType = false }) else null,
        )
    }
    routingTarget?.let { c ->
        RoutingSheet(c, onDismiss = { routingTarget = null }) { p, w -> vm.updateRouting(c, p, w); routingTarget = null }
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
        PickerSheet(
            title = "选择模型测试 ${c.name}",
            options = c.modelList.map { PickerOption(it, it, if (it == c.test_model) "默认" else "") },
            selected = c.test_model,
            onPick = { vm.test(c, it); testTarget = null },
            onDismiss = { testTarget = null },
            onCustom = { vm.test(c, it); testTarget = null },
        )
    }
}

@Composable
private fun RoutingSheet(channel: Channel, onDismiss: () -> Unit, onConfirm: (Long, Int) -> Unit) {
    var priority by remember { mutableStateOf((channel.priority ?: 0).toString()) }
    var weight by remember { mutableStateOf((channel.weight ?: 0).toString()) }
    val p = priority.toLongOrNull()
    val w = weight.toIntOrNull()
    FormSheet(
        title = channel.name,
        subtitle = "优先级高的先用，同优先级按权重分流",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = p != null && w != null && (p != (channel.priority ?: 0L) || w != (channel.weight ?: 0)),
        onConfirm = { if (p != null && w != null) onConfirm(p, w) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepperField("优先级", priority, { priority = it }, Modifier.weight(1f))
            StepperField("权重", weight, { weight = it }, Modifier.weight(1f), min = 0)
        }
    }
}

@Composable
fun ChannelCard(
    channel: Channel,
    cost: UpstreamRateSummary?,
    test: ChannelTestState?,
    traffic: ChannelTraffic? = null,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onQuickTest: () -> Unit,
    onRouting: () -> Unit,
    onLogs: () -> Unit,
    onBalance: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val enabled = channel.status == ChannelStatus.ENABLED
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${channel.id}", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, softWrap = false)
                Text(
                    channel.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else muted, modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                Switch(checked = enabled, onCheckedChange = { onToggle() }, modifier = Modifier.height(40.dp).scale(0.7f))
                IconButton(onClick = onQuickTest, enabled = test?.running != true, modifier = Modifier.size(40.dp)) {
                    if (test?.running == true) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.PlayArrow, contentDescription = "测试", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.MoreVert, contentDescription = "操作", modifier = Modifier.size(20.dp)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("选择模型测试") }, onClick = { menu = false; onTest() })
                        DropdownMenuItem(text = { Text("调整优先级 / 权重") }, onClick = { menu = false; onRouting() })
                        DropdownMenuItem(text = { Text("查看日志") }, onClick = { menu = false; onLogs() })
                        DropdownMenuItem(text = { Text("更新余额") }, onClick = { menu = false; onBalance() })
                        DropdownMenuItem(text = { Text("复制渠道") }, onClick = { menu = false; onCopy() })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            FlowRow(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InfoChip(ChannelTypes.name(channel.type))
                // The switch already tells on from off; only an automatic shutdown needs words.
                if (channel.status == ChannelStatus.AUTO_DISABLED) BadChip("自动禁用")
                channel.groupList.forEach { StatusChip(it) }
                if (!channel.tag.isNullOrBlank()) StatusChip(channel.tag, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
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
                else if (cost != null && cost.basis.known) StatusChip("成本×${trimNumber(cost.basis.ratio)}" + if (cost.basis.stale) "（过期）" else "")
            }
            if (channel.status == ChannelStatus.AUTO_DISABLED && (channel.statusReason.isNotBlank() || channel.statusTime > 0)) {
                Text(
                    listOfNotNull(channel.statusTime.takeIf { it > 0 }?.let { "${Format.relative(it)}被自动禁用" }, channel.statusReason.ifBlank { null }).joinToString("："),
                    style = MaterialTheme.typography.bodySmall, color = legible(StatusColors.bad), maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp, top = 4.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                KeyValue("优先级/权重", "${channel.priority ?: 0} / ${channel.weight ?: 0}", Modifier.weight(1.15f).clickable(onClick = onRouting).padding(vertical = 6.dp), valueColor = MaterialTheme.colorScheme.primary)
                KeyValue("余额", if (channel.balance == 0.0) "—" else Format.usd(channel.balance), Modifier.weight(1f))
                KeyValue("已用", Format.quota(channel.used_quota), Modifier.weight(1f))
                KeyValue(
                    "响应", if (channel.response_time <= 0) "未测试" else Format.millis(channel.response_time), Modifier.weight(1f),
                    valueColor = when {
                        channel.response_time <= 0 -> muted
                        channel.response_time > 5000 -> StatusColors.bad
                        channel.response_time > 2000 -> StatusColors.warn
                        else -> StatusColors.ok
                    },
                )
            }
            val models = channel.modelList
            Text(
                "${models.size} 个模型" + if (models.isEmpty()) "" else "：" + models.take(6).joinToString(", "),
                style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 12.dp),
            )
            if (traffic != null && (traffic.total > 0 || traffic.ejected)) {
                Text(
                    trafficLine(traffic), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (traffic.troubled) legible(StatusColors.bad) else muted, modifier = Modifier.padding(end = 12.dp),
                )
            }
            if (test != null && !test.running && test.ok != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (test.ok) "✓ 测试通过 ${String.format(java.util.Locale.US, "%.2f", test.seconds)}s" else "✗ ${test.message.ifBlank { "测试失败" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (test.ok) StatusColors.ok else StatusColors.bad,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }
    }
}

/** Real requests, not the manual test: how many failed lately, and whether health routing has paused the channel. */
private fun trafficLine(t: ChannelTraffic): String = listOfNotNull(
    (if (t.windowMinutes > 0) "近 ${t.windowMinutes} 分钟真实流量" else "真实流量") + "：失败 ${t.failures}/${t.total}" + if (t.total > 0) "（${String.format(java.util.Locale.US, "%.1f%%", t.failurePct)}）" else "",
    if (t.rateLimited > 0) "限流 ${t.rateLimited}" else null,
    if (t.ttftP90Ms > 0) "首字 P90 ${Format.millis(t.ttftP90Ms)}" else null,
    if (t.ejected) "已被路由暂停" + (if (t.ejectedUntil > System.currentTimeMillis() / 1000) "至 ${Format.logTime(t.ejectedUntil)}" else "") else null,
).joinToString(" · ")

/** An enabled channel that is failing on real traffic; a tap shows its errors. */
@Composable
private fun TroubledChannelCard(t: ChannelTraffic, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${t.channelId}", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, softWrap = false)
                Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
                if (t.ejected) WarnChip("路由暂停") else BadChip("失败率高")
            }
            Text(trafficLine(t), style = MaterialTheme.typography.bodySmall, color = legible(StatusColors.bad))
            Text(
                listOfNotNull(t.groups.takeIf { it.isNotEmpty() }?.joinToString("、", prefix = "分组 "), t.reason.ifBlank { null }, "点开看这个渠道的错误日志").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
