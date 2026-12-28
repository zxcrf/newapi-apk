@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.follows

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.DenseChips
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.dashboard.BarChart
import com.newapi.admin.ui.theme.StatusColors
import com.newapi.admin.ui.users.QuotaDialog
import java.util.Locale

@Composable
fun FollowsScreen(onBack: () -> Unit, onAddUsers: () -> Unit, vm: FollowsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var quotaTarget by remember { mutableStateOf<AdminUser?>(null) }
    var unfollowTarget by remember { mutableStateOf<FollowCard?>(null) }
    var agreementTarget by remember { mutableStateOf<FollowCard?>(null) }
    var topUpTarget by remember { mutableStateOf<FollowCard?>(null) }

    // The overview's alert about agreements asks for just the users it counted.
    LaunchedEffect(Unit) {
        FollowsRequest.dueOnly.collect { wanted -> if (wanted) { FollowsRequest.dueOnly.value = false; vm.setDueOnly(true) } }
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text(if (state.cards.isEmpty()) "我关注的用户" else "我关注的用户 (${state.cards.size})") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
                actions = {
                    IconButton(onClick = onAddUsers) { Icon(Icons.Default.PersonAdd, contentDescription = "去用户列表添加关注") }
                    IconButton(onClick = vm::refresh) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                },
            )
        },
    ) { padding ->
        if (state.cards.isEmpty()) {
            EmptyFollows(onAddUsers, Modifier.padding(padding))
        } else {
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh, modifier = Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                    item { Summary(state.cards, Modifier.padding(horizontal = 12.dp)) }
                    item {
                        val due = state.due.size
                        if (state.dueOnly) DueNote(due, loading = state.cards.any { it.loading }, onClear = { vm.setDueOnly(false) })
                        else SortBar(state.sort, vm::setSort)
                    }
                    stickyHeader { TableHeader() }
                    items(state.sorted, key = { it.followed.id }) { card ->
                        FollowedUserRow(
                            card,
                            onQuota = { quotaTarget = card.user },
                            onUnfollow = { unfollowTarget = card },
                            onAgreement = { agreementTarget = card },
                            onTopUp = { topUpTarget = card },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }

    quotaTarget?.let { u -> QuotaDialog(u, onDismiss = { quotaTarget = null }, onConfirm = { mode, v -> vm.adjustQuota(u, mode, v); quotaTarget = null }) }
    agreementTarget?.let { c ->
        AgreementSheet(c, onDismiss = { agreementTarget = null }, onSave = { vm.setAgreement(c, it); agreementTarget = null })
    }
    topUpTarget?.let { c -> TopUpConfirm(c, onConfirm = { vm.topUpAgreed(c); topUpTarget = null }, onDismiss = { topUpTarget = null }) }
    unfollowTarget?.let { c ->
        ConfirmDialog("取消关注", "不再关注「${c.name}」？", onConfirm = { vm.unfollow(c); unfollowTarget = null }, onDismiss = { unfollowTarget = null }, confirmText = "取消关注")
    }
}

/** Stands in for the sort bar while only the users below their agreement are listed. */
@Composable
private fun DueNote(count: Int, loading: Boolean, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = true, onClick = onClear, label = { Text("低于约定 · $count") },
            trailingIcon = { Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(18.dp)) },
        )
        Text(
            if (count == 0) (if (loading) "正在读取余额…" else "现在没有人低于约定余额") else "差得多的在前",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        TextButton(onClick = onClear) { Text("看全部") }
    }
}

@Composable
private fun EmptyFollows(onAddUsers: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("还没有关注任何用户", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "在用户列表里点一下星标，就能在这里集中看到对方的余额和使用情况。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAddUsers) { Text("去用户列表添加") }
    }
}

@Composable
private fun Summary(cards: List<FollowCard>, modifier: Modifier = Modifier) {
    val attention = cards.count { it.due != null || it.isOut || it.isLow }
    val due = cards.mapNotNull { it.due }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCell("余额合计", totalOf(cards) { it.user?.quota }, Modifier.weight(1f))
                SummaryCell("今日消费", totalOf(cards) { it.todayQuota }, Modifier.weight(1f))
                SummaryCell("近7天", totalOf(cards) { it.weekQuota }, Modifier.weight(1f))
                SummaryCell("需留意", "$attention 人", Modifier.weight(0.7f))
            }
            if (due.isNotEmpty()) {
                Text(
                    "${due.size} 人低于约定余额，按约定共需充值 ${shortQuota(due.sumOf { it.topUp })}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Sum over the users loaded so far, or a dash when none is. */
private fun totalOf(cards: List<FollowCard>, value: (FollowCard) -> Long?): String =
    cards.mapNotNull(value).takeIf { it.isNotEmpty() }?.let { Format.quota(it.sum()) } ?: "—"

@Composable
private fun SummaryCell(label: String, value: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(value, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Five equal segments, so all orders stay visible on one line whatever the font. */
@Composable
private fun SortBar(selected: FollowSort, onSelect: (FollowSort) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant).selectableGroup(),
    ) {
        FollowSort.entries.forEach { sort ->
            val on = sort == selected
            Box(
                Modifier.weight(1f).height(36.dp).clip(shape)
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(sort) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    sort.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Shared by the header and the rows so that figures line up; in sp so that they grow with the font size. */
private object Columns {
    val balance @Composable get() = with(LocalDensity.current) { 68.sp.toDp() }
    val spend @Composable get() = with(LocalDensity.current) { 68.sp.toDp() }
    val action @Composable get() = with(LocalDensity.current) { 54.sp.toDp() }
}

@Composable
private fun TableHeader() {
    val style = MaterialTheme.typography.labelSmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 12.dp, vertical = 3.dp)) {
        Text("用户", style = style, color = muted, modifier = Modifier.weight(1f))
        Text("余额 / 可用", style = style, color = muted, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(Columns.balance))
        Text("今日 / 7天", style = style, color = muted, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(Columns.spend))
        Text("充值", style = style, color = muted, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(Columns.action))
    }
}

/** Two lines per user; everything that is not needed at a glance opens below on tap. */
@Composable
private fun FollowedUserRow(
    card: FollowCard,
    onQuota: () -> Unit,
    onUnfollow: () -> Unit,
    onAgreement: () -> Unit,
    onTopUp: () -> Unit,
) {
    var expanded by rememberSaveable(card.followed.id) { mutableStateOf(false) }
    val user = card.user
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val main = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val sub = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    val urgency = when {
        card.isOut -> StatusColors.bad
        card.isLow || card.due != null -> StatusColors.warn
        else -> null
    }
    Column(
        Modifier.fillMaxWidth()
            .background(if (card.due != null) StatusColors.warnContainer else Color.Transparent)
            .clickable(onClickLabel = if (expanded) "收起" else "展开详情") { expanded = !expanded }
            .padding(horizontal = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(card.name, style = main, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RowNote(card, sub)
            }
            Column(Modifier.width(Columns.balance), horizontalAlignment = Alignment.End) {
                Text(quotaOrDash(user?.quota), style = main, fontWeight = FontWeight.SemiBold, color = urgency ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text(daysLeftLabel(card), style = sub, color = if (card.isOut || card.isLow) urgency ?: muted else muted, maxLines = 1)
            }
            Column(Modifier.width(Columns.spend), horizontalAlignment = Alignment.End) {
                Text(quotaOrDash(card.todayQuota), style = main, maxLines = 1)
                Text(quotaOrDash(card.weekQuota), style = sub, color = muted, maxLines = 1)
            }
            TopUpSlot(card, onQuota, onTopUp, Modifier.width(Columns.action))
        }
        if (expanded) Details(card, onUnfollow, onAgreement)
    }
}

/** Second line under the name: what is wrong, or who this is and whether they are active right now. */
@Composable
private fun RowNote(card: FollowCard, style: TextStyle) {
    val user = card.user
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val problem = when {
        card.error != null -> "加载失败"
        user != null && !user.isEnabled -> "已禁用"
        else -> null
    }
    val alias = user?.let { u -> u.remark?.ifBlank { null } ?: u.display_name.takeIf { it.isNotBlank() && it != u.username } }
    val rpm = card.rpm ?: 0
    val lastActive = card.usage?.lastActiveHour ?: 0
    val activity = when {
        user == null && card.loading -> "加载中…"
        rpm > 0 -> "$rpm RPM"
        lastActive > 0 -> lastActiveLabel(lastActive)
        else -> null
    }
    Row {
        if (problem != null) Text(problem, style = style, color = MaterialTheme.colorScheme.error, maxLines = 1, modifier = Modifier.padding(end = 6.dp))
        if (alias != null) Text(alias, style = style, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp))
        if (activity != null) Text(activity, style = style, color = if (rpm > 0) StatusColors.ok else muted, maxLines = 1)
        // Keeps the row height when there is nothing to say.
        if (problem == null && alias == null && activity == null) Text(" ", style = style)
    }
}

/** The agreed amount once it is owed, otherwise the plain top-up button. */
@Composable
private fun TopUpSlot(card: FollowCard, onQuota: () -> Unit, onTopUp: () -> Unit, modifier: Modifier = Modifier) {
    val due = card.due
    val enabled = card.user != null && !card.toppingUp
    Box(
        modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClickLabel = "充值", onClick = if (due != null) onTopUp else onQuota),
        contentAlignment = Alignment.Center,
    ) {
        if (due != null) {
            Text(
                if (card.toppingUp) "…" else "+${shortQuota(due.topUp)}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, softWrap = false,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 4.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary).padding(vertical = 6.dp),
            )
        } else {
            Icon(
                Icons.Default.AddCard, contentDescription = "充值", modifier = Modifier.size(20.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun Details(card: FollowCard, onUnfollow: () -> Unit, onAgreement: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val user = card.user
    Column(Modifier.padding(bottom = 10.dp)) {
        if (card.error != null) Text(card.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        DenseChips {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onAgreement, modifier = Modifier.weight(1f, fill = false),
                    label = { Text(card.agreement?.let { "约定：${describe(it)}" } ?: "设置充值约定", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                AssistChip(onClick = onUnfollow, label = { Text("取消关注", maxLines = 1) })
            }
        }
        if (user == null) return@Column
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyValue("分组", user.group, Modifier.weight(1.2f))
            KeyValue("累计消费", Format.quota(user.used_quota), Modifier.weight(1f))
            KeyValue("累计请求", Format.number(user.request_count), Modifier.weight(0.8f))
            KeyValue("最近登录", Format.relative(user.last_login_at ?: 0), Modifier.weight(1f))
        }
        val usage = card.usage ?: return@Column
        Spacer(Modifier.height(10.dp))
        if (usage.count == 0L) {
            Text(
                if (card.usageMissing) "暂无按天统计：站点可能未开启数据看板，或数据还没汇总。" else "近 7 天没有使用记录。",
                style = MaterialTheme.typography.bodySmall, color = muted,
            )
            return@Column
        }
        Text("近 7 天每日消费 · ${Format.number(usage.count)} 次 · ${Format.number(usage.tokens)} tokens", style = MaterialTheme.typography.labelMedium, color = muted)
        Spacer(Modifier.height(6.dp))
        BarChart(points = usage.days, modifier = Modifier.fillMaxWidth().height(80.dp))
        Spacer(Modifier.height(10.dp))
        Text("常用模型", style = MaterialTheme.typography.labelMedium, color = muted)
        usage.models.take(5).forEach { m ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.model, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${Format.number(m.count)} 次", style = MaterialTheme.typography.bodySmall, color = muted)
                Spacer(Modifier.width(10.dp))
                Text(Format.quota(m.quota), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** For agreed amounts, which are nearly always round. */
private fun shortQuota(quota: Long): String = Format.quota(quota).removeSuffix(".00")

private fun quotaOrDash(quota: Long?): String = quota?.let { Format.quota(it) } ?: "—"

private fun daysLeftLabel(card: FollowCard): String {
    if (card.isOut) return "已用完"
    val days = card.daysLeft ?: return "—"
    return when {
        days < 1 -> "不足 1 天"
        days < 10 -> String.format(Locale.US, "%.1f 天", days)
        days <= 365 -> "${days.toInt()} 天"
        else -> "超过 1 年"
    }
}

/** Usage is bucketed per hour, so anything finer than an hour would be invented precision. */
private fun lastActiveLabel(hourStart: Long): String =
    if (System.currentTimeMillis() / 1000 - hourStart < 3600) "1 小时内" else Format.relative(hourStart)
