@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.users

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.UserRole
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.theme.StatusColors

@Composable
fun UsersScreen(onOpenFollows: () -> Unit = {}, vm: UsersViewModel = viewModel()) {
    val followed by Graph.follows.followed.collectAsStateWithLifecycle(initialValue = Graph.follows.current)
    val followedIds = remember(followed) { followed.map { it.id }.toSet() }
    val state by vm.state.collectAsStateWithLifecycle()
    val keyword by vm.keyword.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val me = Graph.store.current.user
    var quotaTarget by remember { mutableStateOf<AdminUser?>(null) }
    var editTarget by remember { mutableStateOf<AdminUser?>(null) }
    var deleteTarget by remember { mutableStateOf<AdminUser?>(null) }
    var overridesTarget by remember { mutableStateOf<AdminUser?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showReserved by remember { mutableStateOf(false) }
    // Disabled accounts the server seeds to hold names like "admin"; folded away so real users stay on top.
    val (reserved, regular) = state.items.partition { it.isReservedPlaceholder }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                title = { Text(if (state.total > 0) "用户 (${state.total})" else "用户") },
                scrollBehavior = scrollBehavior,
                actions = { IconButton(onClick = onOpenFollows) { Icon(Icons.Default.Star, contentDescription = "我关注的用户", tint = StatusColors.warn) } },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, contentDescription = "新建用户") } },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            emptyText = "没有找到用户",
            header = {
                item {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        SearchField(
                            value = keyword, onValueChange = vm::setKeyword, onSearch = vm::search,
                            placeholder = if (mode == UserSearchMode.REMARK) "搜索备注 / 昵称 / 用户名" else "搜索用户名 / 昵称 / 邮箱",
                        )
                        Spacer(Modifier.height(6.dp))
                        ChipRow(options = UserSearchMode.entries.map { it to it.label }, selected = mode, onSelect = vm::setMode)
                    }
                }
            },
        ) {
            if (reserved.isNotEmpty()) {
                item(key = "reserved") {
                    ReservedUsersCard(reserved, expanded = showReserved, onToggle = { showReserved = !showReserved })
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(regular, key = { it.id }) { u ->
                UserCard(
                    user = u,
                    isSelf = me?.id == u.id,
                    canManage = (me?.role ?: 0) > u.role || (me?.isRoot == true && u.role < UserRole.ROOT),
                    isRoot = me?.isRoot == true,
                    followed = u.id in followedIds,
                    onFollow = { if (u.id in followedIds) Graph.follows.unfollow(u.id) else Graph.follows.follow(u) },
                    onQuota = { quotaTarget = u },
                    onEdit = { editTarget = u },
                    onOverrides = { overridesTarget = u },
                    onToggle = { vm.toggleEnabled(u) },
                    onPromote = { vm.promote(u) },
                    onDemote = { vm.demote(u) },
                    onDelete = { deleteTarget = u },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    quotaTarget?.let { u -> QuotaDialog(u, onDismiss = { quotaTarget = null }, onConfirm = { mode, v -> vm.adjustQuota(u, mode, v); quotaTarget = null }) }
    editTarget?.let { u -> EditUserDialog(u, groups, onDismiss = { editTarget = null }) { dn, g, q, r, p -> vm.updateUser(u, dn, g, q, r, p); editTarget = null } }
    deleteTarget?.let { u ->
        ConfirmDialog("删除用户", "确定删除用户「${u.username}」？其令牌与日志将一并失效。", onConfirm = { vm.delete(u); deleteTarget = null }, onDismiss = { deleteTarget = null }, confirmText = "删除", destructive = true)
    }
    if (showCreate) CreateUserDialog(canCreateAdmin = me?.isRoot == true, onDismiss = { showCreate = false }) { un, dn, pw, role -> vm.createUser(un, dn, pw, role); showCreate = false }
    overridesTarget?.let { u -> UserGroupOverridesSheet(u, onDismiss = { overridesTarget = null }) }
}

@Composable
private fun ReservedUsersCard(users: List<AdminUser>, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text("保留用户名占位账号 · ${users.size} 个", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "服务端为 admin、test、openai 等名字建的禁用账号，用于防止被注册（不区分大小写）。请勿启用或删除。" + if (expanded) "" else "  点击展开",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) {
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
    isSelf: Boolean,
    canManage: Boolean,
    isRoot: Boolean,
    followed: Boolean,
    onFollow: () -> Unit,
    onQuota: () -> Unit,
    onEdit: () -> Unit,
    onOverrides: () -> Unit,
    onToggle: () -> Unit,
    onPromote: () -> Unit,
    onDemote: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(user.username, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (user.display_name.isNotBlank() && user.display_name != user.username) {
                            Spacer(Modifier.width(6.dp))
                            Text(user.display_name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("  #${user.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when {
                            user.role >= UserRole.ROOT -> StatusChip("超级管理员", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                            user.role >= UserRole.ADMIN -> InfoChip("管理员")
                            else -> StatusChip("普通用户", StatusColors.neutral, StatusColors.neutralContainer)
                        }
                        if (user.isEnabled) OkChip("正常") else BadChip("已禁用")
                        StatusChip("分组 ${user.group}", StatusColors.neutral, StatusColors.neutralContainer)
                        if (isSelf) WarnChip("当前账号")
                        if (!user.remark.isNullOrBlank()) StatusChip("备注 ${user.remark}", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                    }
                }
                IconButton(onClick = onFollow) {
                    if (followed) Icon(Icons.Default.Star, contentDescription = "取消关注", tint = StatusColors.warn)
                    else Icon(Icons.Default.StarBorder, contentDescription = "关注", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onQuota) { Icon(Icons.Default.AddCard, contentDescription = "充值", tint = MaterialTheme.colorScheme.primary) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("充值 / 调整额度") }, onClick = { menu = false; onQuota() })
                        DropdownMenuItem(text = { Text("编辑资料") }, onClick = { menu = false; onEdit() })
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
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyValue("余额", Format.quota(user.quota), Modifier.weight(1f), valueColor = if (user.quota <= 0) StatusColors.bad else MaterialTheme.colorScheme.onSurface)
                KeyValue("已用", Format.quota(user.used_quota), Modifier.weight(1f))
                KeyValue("请求", Format.number(user.request_count), Modifier.weight(1f))
                KeyValue("最近登录", Format.relative(user.last_login_at ?: 0), Modifier.weight(1f))
            }
            if (!user.email.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun QuotaDialog(user: AdminUser, onDismiss: () -> Unit, onConfirm: (String, Long) -> Unit) {
    var mode by remember { mutableStateOf("add") }
    var amount by remember { mutableStateOf("") }
    val usd = amount.toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("调整额度：${user.username}") },
        text = {
            Column {
                Text("当前余额 ${Format.quota(user.quota)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                ChipRow(options = listOf("add" to "充值", "subtract" to "扣减", "override" to "覆盖"), selected = mode, onSelect = { mode = it })
                Spacer(Modifier.height(8.dp))
                ChipRow(options = listOf("5", "10", "20", "50", "100").map { it to "$$it" }, selected = amount, onSelect = { amount = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    amount, { amount = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("金额 (USD)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = { Text(if (usd != null) "= ${Format.number(Format.usdToQuota(usd))} 额度" else "1 USD = ${Format.number(Format.quotaPerUnit.toLong())} 额度") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { if (usd != null) onConfirm(mode, Format.usdToQuota(usd)) }, enabled = usd != null) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun EditUserDialog(user: AdminUser, groups: List<String>, onDismiss: () -> Unit, onConfirm: (String, String, Long, String, String) -> Unit) {
    var displayName by remember { mutableStateOf(user.display_name) }
    var group by remember { mutableStateOf(user.group) }
    var quotaUsd by remember { mutableStateOf(Format.money(Format.quotaToUsd(user.quota), 4).replace(",", "")) }
    var remark by remember { mutableStateOf(user.remark.orEmpty()) }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑用户：${user.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(displayName, { displayName = it }, label = { Text("显示名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it }, label = { Text("分组") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (groups.isNotEmpty()) ChipRow(options = groups.map { it to it }, selected = group, onSelect = { group = it })
                OutlinedTextField(quotaUsd, { quotaUsd = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("余额 (USD)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(remark, { remark = it }, label = { Text("备注") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    password, { password = it }, label = { Text("重置密码（留空不改）") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    supportingText = { Text("重置密码需要安全验证") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(displayName, group, Format.usdToQuota(quotaUsd.toDoubleOrNull() ?: Format.quotaToUsd(user.quota)), remark, password) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun CreateUserDialog(canCreateAdmin: Boolean, onDismiss: () -> Unit, onConfirm: (String, String, String, Int) -> Unit) {
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.COMMON) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建用户") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(username, { username = it }, label = { Text("用户名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(displayName, { displayName = it }, label = { Text("显示名称（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("密码（8–128 位）") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                if (canCreateAdmin) {
                    ChipRow(options = listOf(UserRole.COMMON to "普通用户", UserRole.ADMIN to "管理员"), selected = role, onSelect = { role = it })
                    if (role >= UserRole.ADMIN) Text("创建管理员需要安全验证", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("admin、test、openai 等保留名（不区分大小写）无法注册", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(username, displayName, password, role) }, enabled = username.isNotBlank() && password.length in 8..128) { Text("创建") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
