@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.channels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.theme.StatusColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.ops.ChannelFocus
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.FilterStrip
import com.newapi.admin.ui.common.FormSheet
import com.newapi.admin.ui.common.MenuChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PickerChip
import com.newapi.admin.ui.common.PickerOption
import com.newapi.admin.ui.common.PickerSheet
import com.newapi.admin.ui.common.ScrollToTopOnChange
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.StepperField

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
    var pickFocus by remember { mutableStateOf(false) }
    val focus = filter.focus

    // An alert tapped on the overview arrives here as a ready-made filter.
    LaunchedEffect(Unit) {
        ChannelFilterRequest.pending.collect { request ->
            if (request != null) { ChannelFilterRequest.pending.value = null; vm.apply(request) }
        }
    }

    val card: @Composable (Channel) -> Unit = { c ->
        ChannelRow(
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
                    // First in the strip: it decides which channels are listed at all, and in what order.
                    // The number is what the alert counts: for pauses the ones paused now, not the ones listed after them as just back.
                    val counted = if (focus == ChannelFocus.EJECTED) state.items.count { attention.traffic[it.id]?.ejected == true } else state.total
                    PickerChip(
                        if (focus == null) "告警" else focus.label + if (state.loading || state.refreshing) "" else " · $counted",
                        active = focus != null, onClick = { pickFocus = true }, onClear = { vm.setFocus(null) },
                    )
                    listOf("enabled" to "已启用", "disabled" to "已禁用").forEach { (value, label) ->
                        FilterChip(selected = filter.status == value, onClick = { vm.setStatus(if (filter.status == value) "" else value) }, label = { Text(label) })
                    }
                    PickerChip(filter.group.ifEmpty { "分组" }, active = filter.group.isNotEmpty(), onClick = { pickGroup = true }, onClear = { vm.setGroup("") })
                    PickerChip(filter.type?.let(ChannelTypes::name) ?: "类型", active = filter.type != null, onClick = { pickType = true }, onClear = { vm.setType(null) })
                    // An alert brings its own order, worst first, so there is nothing to choose while one is shown.
                    if (focus == null) MenuChip(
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
            contentPadding = PaddingValues(bottom = 96.dp),
            listState = listState,
            emptyText = focus?.none ?: "没有符合条件的渠道",
            // Opening the tab answers "which channels need me" before anything is filtered or sorted.
            header = if (focus != null) ({
                item(key = "focus") { FocusNote(focus, filter, onClear = { vm.setFocus(null) }) }
            }) else if (!pinned) null else ({
                item(key = "attention") { SectionTitle("需要关注 · ${attention.autoDisabled.size + troubled.size} 个", Modifier.padding(horizontal = 8.dp)) }
                items(attention.autoDisabled, key = { "pinned-${it.id}" }) { c ->
                    card(c)
                }
                items(troubled, key = { "troubled-${it.channelId}" }) { t ->
                    TroubledChannelRow(t, onClick = { onOpenLogs(t.channelId, true) })
                }
                item(key = "everything") { SectionTitle("全部渠道", Modifier.padding(horizontal = 8.dp)) }
            }),
        ) {
            if (focus == ChannelFocus.EJECTED) {
                // A pause lasts minutes, so by the time the alert is tapped the channel may be back: those stay listed, apart.
                val (paused, back) = state.items.partition { attention.traffic[it.id]?.ejected == true }
                if (paused.isNotEmpty()) item(key = "paused") { SectionTitle("暂停中 · ${paused.size} 个", Modifier.padding(horizontal = 8.dp)) }
                items(paused, key = { it.id }) { c -> card(c) }
                if (back.isNotEmpty()) item(key = "back") { SectionTitle("刚恢复 · ${back.size} 个", Modifier.padding(horizontal = 8.dp)) }
                items(back, key = { it.id }) { c -> card(c) }
            } else {
                items(state.items, key = { it.id }) { c ->
                    card(c)
                }
            }
        }
    }

    if (pickFocus) {
        // A group fault needs the groups it is about, which only the alert itself can bring along.
        val offered = ChannelFocus.entries.filter { it != ChannelFocus.GROUP_FAULT || it == focus }
        PickerSheet(
            title = "只看有这类告警的渠道", options = offered.map { PickerOption(it, it.label, it.order) }, selected = focus,
            onPick = { if (it != focus) vm.setFocus(it); pickFocus = false }, onDismiss = { pickFocus = false },
            onClear = if (focus != null) ({ vm.setFocus(null); pickFocus = false }) else null,
        )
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

/** Says which alert the list is showing and how it is ordered, with the way back to every channel. */
@Composable
private fun FocusNote(focus: ChannelFocus, filter: ChannelFilter, onClear: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                if (focus == ChannelFocus.GROUP_FAULT) "只看分组 ${filter.focusGroups.joinToString("、")} 的渠道 · ${focus.order}" else "只看${focus.label}的渠道 · ${focus.order}",
                style = MaterialTheme.typography.bodySmall, color = muted,
            )
            if (filter.focusNote.isNotBlank()) Text(filter.focusNote, style = MaterialTheme.typography.bodySmall, color = legible(StatusColors.bad), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onClear) { Text("看全部渠道") }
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
