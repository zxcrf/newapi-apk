@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.users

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.ops.Attention
import com.newapi.admin.data.ops.RiskFocus
import com.newapi.admin.data.ops.RiskKind
import com.newapi.admin.data.ops.UserRisk
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.TextButton
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.UserRole
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.DenseChips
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
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.theme.StatusColors
import java.security.SecureRandom

@Composable
fun UsersScreen(vm: UsersViewModel = viewModel(), onOpenLogs: (String) -> Unit = {}, onOpenFollows: () -> Unit = {}) {
    val followed by Graph.follows.followed.collectAsStateWithLifecycle(initialValue = Graph.follows.current)
    val followedIds = remember(followed) { followed.map { it.id }.toSet() }
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val risks by vm.risks.collectAsStateWithLifecycle()
    var allRisks by remember { mutableStateOf(false) }
    val me = Graph.store.current.user
    var quotaTarget by remember { mutableStateOf<AdminUser?>(null) }
    var editTarget by remember { mutableStateOf<AdminUser?>(null) }
    var deleteTarget by remember { mutableStateOf<AdminUser?>(null) }
    var overridesTarget by remember { mutableStateOf<AdminUser?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showReserved by remember { mutableStateOf(false) }
    // Disabled accounts the server seeds to hold names like "admin"; folded away so real users stay on top.
    val (reserved, regular) = state.items.partition { it.isReservedPlaceholder }
    var pickGroup by remember { mutableStateOf(false) }
    var pickRisk by remember { mutableStateOf(false) }
    val focus = filter.risk
    val riskById = remember(risks) { risks.associateBy { it.user.id } }

    // An alert tapped on the overview arrives here as a ready-made filter.
    LaunchedEffect(Unit) {
        UserFilterRequest.pending.collect { request ->
            if (request != null) { UserFilterRequest.pending.value = null; vm.apply(request) }
        }
    }

    val listState = rememberLazyListState()
    ScrollToTopOnChange(listState, filter.toString())
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column {
                CompactTopBar(
                    title = {
                        SearchField(
                            value = filter.keyword, onValueChange = vm::setKeyword, onSearch = vm::search,
                            placeholder = if (state.total > 0) "搜索 ${state.total} 个用户：备注 / 名称 / 邮箱 / ID" else "搜索备注 / 名称 / 邮箱 / ID",
                        )
                    },
                    actions = {
                        IconButton(onClick = onOpenFollows) { Icon(Icons.Default.Star, contentDescription = "我关注的用户", tint = StatusColors.warn) }
                        IconButton(onClick = { showCreate = true }) { Icon(Icons.Default.PersonAdd, contentDescription = "新建用户") }
                    },
                    scrollBehavior = scrollBehavior,
                )
                FilterStrip {
                    // First in the strip: it decides which users are listed at all, and in what order.
                    PickerChip(
                        if (focus == null) "告警" else focus.label + if (state.loading || state.refreshing) "" else " · ${state.total}",
                        active = focus != null, onClick = { pickRisk = true }, onClear = { vm.setRisk(null) },
                    )
                    // An alert brings its own order, worst first, so there is nothing to choose while one is shown.
                    if (focus == null) MenuChip(UserSort.entries.map { it to it.label }, filter.sort, vm::setSort, active = filter.sort != UserSort.TODAY)
                    PickerChip(
                        filter.group.ifEmpty { "分组" }, active = filter.group.isNotEmpty(),
                        onClick = { pickGroup = true }, onClear = { vm.setGroup("") },
                    )
                    UserScope.entries.filter { it != UserScope.ALL }.forEach { s ->
                        FilterChip(selected = filter.scope == s, onClick = { vm.setScope(if (filter.scope == s) UserScope.ALL else s) }, label = { Text(s.label) })
                    }
                }
            }
        },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = vm::reload,
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            listState = listState,
            emptyText = if (focus != null) "现在没有${focus.label}的用户" else "没有找到用户",
            // Opening the tab shows who needs attention today before any search or filter.
            header = if (focus != null) ({
                item(key = "focus") { FocusNote(focus, onClear = { vm.setRisk(null) }) }
            }) else if (!filter.isDefault || risks.isEmpty() || state.items.isEmpty()) null else ({
                item(key = "attention") { SectionTitle("需要关注 · ${risks.size} 位") }
                items(if (allRisks) risks else risks.take(RISKS_SHOWN), key = { "risk-${it.user.id}" }) { r ->
                    RiskCard(r, onClick = { editTarget = r.user }, onQuota = { quotaTarget = r.user }, onLogs = { onOpenLogs(r.user.username) })
                    Spacer(Modifier.height(6.dp))
                }
                if (risks.size > RISKS_SHOWN) item(key = "attention-more") {
                    TextButton(onClick = { allRisks = !allRisks }) { Text(if (allRisks) "收起" else "展开其余 ${risks.size - RISKS_SHOWN} 位") }
                }
                item(key = "everyone") { SectionTitle(if (usage != null) "全部用户 · 今日消费多的在前" else "全部用户") }
            }),
        ) {
            if (reserved.isNotEmpty()) {
                item(key = "reserved") {
                    ReservedUsersCard(reserved, expanded = showReserved, onToggle = { showReserved = !showReserved })
                    Spacer(Modifier.height(6.dp))
                }
            }
            items(regular, key = { it.id }) { u ->
                // Under an alert each row leads with the figures that set it off. A user no longer at risk, topped up a moment ago, falls back to the plain card.
                val risk = if (focus != null) riskById[u.id] else null
                if (risk != null) RiskCard(risk, onClick = { editTarget = u }, onQuota = { quotaTarget = u }, onLogs = { onOpenLogs(u.username) })
                else UserCard(
                    user = u,
                    today = usage?.let { it[u.username]?.today ?: 0 },
                    isSelf = me?.id == u.id,
                    canManage = (me?.role ?: 0) > u.role || (me?.isRoot == true && u.role < UserRole.ROOT),
                    isRoot = me?.isRoot == true,
                    followed = u.id in followedIds,
                    onFollow = { if (u.id in followedIds) Graph.follows.unfollow(u.id) else Graph.follows.follow(u) },
                    onQuota = { quotaTarget = u },
                    onEdit = { editTarget = u },
                    onLogs = { onOpenLogs(u.username) },
                    onOverrides = { overridesTarget = u },
                    onToggle = { vm.toggleEnabled(u) },
                    onPromote = { vm.promote(u) },
                    onDemote = { vm.demote(u) },
                    onDelete = { deleteTarget = u },
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (pickRisk) {
        PickerSheet(
            title = "只看有这类告警的用户", options = RiskFocus.entries.map { PickerOption(it, it.label, it.order) }, selected = focus,
            onPick = { if (it != focus) vm.setRisk(it); pickRisk = false }, onDismiss = { pickRisk = false },
            onClear = if (focus != null) ({ vm.setRisk(null); pickRisk = false }) else null,
        )
    }
    if (pickGroup) {
        PickerSheet(
            title = "按分组筛选",
            options = groups.map { PickerOption(it, it) },
            selected = filter.group,
            onPick = { vm.setGroup(it); pickGroup = false },
            onDismiss = { pickGroup = false },
            onClear = if (filter.group.isNotEmpty()) ({ vm.setGroup(""); pickGroup = false }) else null,
        )
    }
    editTarget?.let { u ->
        EditUserSheet(
            user = u, groups = groups,
            onDismiss = { editTarget = null },
            onQuota = { editTarget = null; quotaTarget = u },
            onLogs = { editTarget = null; onOpenLogs(u.username) },
            onOverrides = { editTarget = null; overridesTarget = u },
        ) { dn, g, r, p -> vm.updateUser(u, dn, g, r, p); editTarget = null }
    }
    quotaTarget?.let { u -> QuotaDialog(u, onDismiss = { quotaTarget = null }, onConfirm = { mode, v -> vm.adjustQuota(u, mode, v); quotaTarget = null }) }
    deleteTarget?.let { u ->
        ConfirmDialog("删除用户", "确定删除用户「${u.username}」？其令牌与日志将一并失效。", onConfirm = { vm.delete(u); deleteTarget = null }, onDismiss = { deleteTarget = null }, confirmText = "删除", destructive = true)
    }
    if (showCreate) CreateUserSheet(canCreateAdmin = me?.isRoot == true, onDismiss = { showCreate = false }) { un, dn, pw, role -> vm.createUser(un, dn, pw, role); showCreate = false }
    overridesTarget?.let { u -> UserGroupOverridesSheet(u, onDismiss = { overridesTarget = null }) }
}

@Composable
private fun ReservedUsersCard(users: List<AdminUser>, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("保留用户名占位账号 · ${users.size} 个" + if (expanded) "" else "，点击展开", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (expanded) {
                Text(
                    "服务端为 admin、test、openai 等名字建的禁用账号，用于防止被注册（不区分大小写）。请勿启用或删除。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    users.forEach { u -> StatusChip("${u.username} #${u.id}", StatusColors.neutral, StatusColors.neutralContainer) }
                }
            }
        }
    }
}

@Composable
private fun UserCard(
    user: AdminUser,
    /** Spent today in raw quota; null where the site keeps no usage per user. */
    today: Long?,
    isSelf: Boolean,
    canManage: Boolean,
    isRoot: Boolean,
    followed: Boolean,
    onFollow: () -> Unit,
    onQuota: () -> Unit,
    onEdit: () -> Unit,
    onLogs: () -> Unit,
    onOverrides: () -> Unit,
    onToggle: () -> Unit,
    onPromote: () -> Unit,
    onDemote: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(user.username, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("#${user.id}", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
                }
                IconButton(onClick = onFollow, modifier = Modifier.size(40.dp)) {
                    if (followed) Icon(Icons.Default.Star, contentDescription = "取消关注", tint = StatusColors.warn, modifier = Modifier.size(20.dp))
                    else Icon(Icons.Default.StarBorder, contentDescription = "关注", tint = muted, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onQuota, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.AddCard, contentDescription = "充值", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.MoreVert, contentDescription = "操作", modifier = Modifier.size(20.dp)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("查看日志") }, onClick = { menu = false; onLogs() })
                        DropdownMenuItem(text = { Text("分组可见性 / 专属倍率") }, onClick = { menu = false; onOverrides() })
                        if (canManage && !isSelf) {
                            DropdownMenuItem(text = { Text(if (user.isEnabled) "禁用" else "启用") }, onClick = { menu = false; onToggle() })
                            if (isRoot && user.role < UserRole.ADMIN) DropdownMenuItem(text = { Text("提升为管理员") }, onClick = { menu = false; onPromote() })
                            if (isRoot && user.role == UserRole.ADMIN) DropdownMenuItem(text = { Text("降为普通用户") }, onClick = { menu = false; onDemote() })
                            DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                        }
                    }
                }
            }
            // Ordinary, enabled accounts are the norm, so only deviations from it get a chip.
            FlowRow(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!user.isEnabled) BadChip("已禁用")
                if (user.role >= UserRole.ADMIN) InfoChip(user.roleLabel)
                if (isSelf) WarnChip("当前账号")
                StatusChip(user.group.ifBlank { "default" })
                if (!user.remark.isNullOrBlank()) StatusChip(user.remark, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                listOfNotNull(user.display_name, user.email).filter { it.isNotBlank() && it != user.username }.distinct().forEach {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyValue("余额", Format.quota(user.quota), Modifier.weight(1f), valueColor = if (user.quota <= 0) StatusColors.bad else MaterialTheme.colorScheme.onSurface)
                if (today != null) KeyValue("今日", Format.quota(today), Modifier.weight(1f), valueColor = if (today > 0) MaterialTheme.colorScheme.primary else muted)
                else KeyValue("请求", Format.number(user.request_count), Modifier.weight(1f))
                KeyValue("已用", Format.quota(user.used_quota), Modifier.weight(1f))
                KeyValue("最近登录", Format.relative(user.last_login_at ?: 0), Modifier.weight(1f))
            }
        }
    }
}

private const val RISKS_SHOWN = 5

/** Says which alert the list is showing and how it is ordered, with the way back to every user. */
@Composable
private fun FocusNote(focus: RiskFocus, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("只看${focus.label}的用户 · ${focus.order}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onClear) { Text("看全部用户") }
    }
}

/** One user that needs attention, with the numbers behind the verdict and the top-up one tap away. */
@Composable
private fun RiskCard(risk: UserRisk, onClick: () -> Unit, onQuota: () -> Unit, onLogs: () -> Unit) {
    val user = risk.user
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(user.username, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    risk.kinds.forEach { kind ->
                        when (kind) {
                            RiskKind.NEGATIVE, RiskKind.EMPTY -> BadChip(kind.label)
                            RiskKind.RUNNING_OUT -> WarnChip(Attention.daysLeft(risk.daysLeft))
                            RiskKind.SPIKE -> InfoChip(risk.spikeFactor?.let { "今日是平时的 ${String.format(java.util.Locale.US, "%.0f", it)} 倍" } ?: "此前一周没有消费")
                        }
                    }
                    if (!user.remark.isNullOrBlank()) StatusChip(user.remark, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                }
                Text(
                    "余额 ${Format.quota(user.quota)} · 今日 ${Format.quota(risk.usage.today)} · 近一周日均 ${Format.quota(risk.dailyBurn.toLong())}",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
            }
            IconButton(onClick = onLogs, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.ReceiptLong, contentDescription = "查看日志", tint = muted, modifier = Modifier.size(20.dp)) }
            IconButton(onClick = onQuota, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.AddCard, contentDescription = "充值", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
        }
    }
}

private val quickAmounts = listOf("1", "5", "10", "20", "50", "100", "200", "500")

@Composable
internal fun QuotaDialog(user: AdminUser, onDismiss: () -> Unit, onConfirm: (String, Long) -> Unit) {
    var mode by remember { mutableStateOf("add") }
    var amount by remember { mutableStateOf("") }
    val delta = amount.toDoubleOrNull()?.let(Format::usdToQuota)
    val result = when {
        delta == null -> null
        mode == "add" -> user.quota + delta
        mode == "subtract" -> user.quota - delta
        else -> delta
    }
    val action = when (mode) { "add" -> "充值"; "subtract" -> "扣减"; else -> "设为" }
    FormSheet(
        title = user.username,
        subtitle = if (result == null) "当前余额 ${Format.quota(user.quota)}" else "余额 ${Format.quota(user.quota)}  →  ${Format.quota(result)}",
        onDismiss = onDismiss,
        confirmText = if (delta == null) action else "$action $$amount",
        confirmEnabled = delta != null && (delta > 0 || mode == "override"),
        onConfirm = { if (delta != null) onConfirm(mode, delta) },
    ) {
        ChipRow(options = listOf("add" to "充值", "subtract" to "扣减", "override" to "设为指定余额"), selected = mode, onSelect = { mode = it })
        SectionTitle("金额 (USD)")
        ChipRow(
            options = (if (mode == "override") listOf("0") else emptyList<String>()).plus(quickAmounts).map { it to "$$it" },
            selected = amount, onSelect = { amount = it },
        )
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            amount, { amount = it.filter { c -> c.isDigit() || c == '.' } },
            label = { Text("其他金额") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EditUserSheet(
    user: AdminUser,
    groups: List<String>,
    onDismiss: () -> Unit,
    onQuota: () -> Unit,
    onLogs: () -> Unit,
    onOverrides: () -> Unit,
    onConfirm: (String, String, String, String) -> Unit,
) {
    var displayName by remember { mutableStateOf(user.display_name) }
    var group by remember { mutableStateOf(user.group.ifBlank { "default" }) }
    var remark by remember { mutableStateOf(user.remark.orEmpty()) }
    var password by remember { mutableStateOf("") }
    val changed = displayName != user.display_name || group != user.group.ifBlank { "default" } || remark != user.remark.orEmpty() || password.isNotEmpty()
    // The server accepts 8 to 128 characters.
    val passwordOk = password.isEmpty() || password.length in 8..128
    FormSheet(
        title = user.username,
        subtitle = "#${user.id} · 余额 ${Format.quota(user.quota)} · 已用 ${Format.quota(user.used_quota)}",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = changed && passwordOk,
        onConfirm = { onConfirm(displayName, group, remark, password) },
    ) {
        DenseChips {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onQuota, label = { Text("充值 / 扣减") }, leadingIcon = { Icon(Icons.Default.AddCard, contentDescription = null, modifier = Modifier.size(18.dp)) })
                AssistChip(onClick = onLogs, label = { Text("日志") }, leadingIcon = { Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp)) })
                AssistChip(onClick = onOverrides, label = { Text("专属倍率") }, leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) })
            }
        }
        SectionTitle("分组")
        ChipRow(
            options = (listOf(user.group.ifBlank { "default" }) + groups).distinct().map { it to it },
            selected = group, onSelect = { group = it },
        )
        SectionTitle("资料")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(displayName, { displayName = it }, label = { Text("显示名称") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(remark, { remark = it }, label = { Text("备注") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        PasswordField(password, { password = it }, "重置密码（留空不改，需安全验证）")
    }
}

@Composable
private fun CreateUserSheet(canCreateAdmin: Boolean, onDismiss: () -> Unit, onConfirm: (String, String, String, Int) -> Unit) {
    var role by remember { mutableStateOf(UserRole.COMMON) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    FormSheet(
        title = "新建用户",
        onDismiss = onDismiss,
        confirmText = "创建",
        confirmEnabled = username.isNotBlank() && password.length in 8..128,
        onConfirm = { onConfirm(username, displayName, password, role) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(username, { username = it }, label = { Text("用户名") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(displayName, { displayName = it }, label = { Text("显示名称（可选）") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        PasswordField(password, { password = it }, "密码（8–128 位）")
        if (canCreateAdmin) ChipRow(options = listOf(UserRole.COMMON to "普通用户", UserRole.ADMIN to "管理员（需安全验证）"), selected = role, onSelect = { role = it })
        Text("admin、test、openai 等保留名（不区分大小写）无法注册", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The dice fills in a random password and copies it, so it never has to be typed. */
@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf("") }
    OutlinedTextField(
        value, onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = value.isNotEmpty() && value.length < 8,
        supportingText = {
            Text(
                when {
                    value.isNotEmpty() && value == copied -> "已复制到剪贴板，保存后生效"
                    value.isNotEmpty() && value.length < 8 -> "至少 8 位"
                    else -> "点骰子随机生成并复制"
                },
            )
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = {
                val generated = randomPassword()
                copied = generated
                onValueChange(generated)
                clipboard.setText(AnnotatedString(generated))
            }) { Icon(Icons.Default.Casino, contentDescription = "随机生成并复制") }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 12 characters without look-alikes such as 0/O and 1/l/I. */
private fun randomPassword(): String {
    val alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val random = SecureRandom()
    return buildString { repeat(12) { append(alphabet[random.nextInt(alphabet.length)]) } }
}
