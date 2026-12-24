@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.follows

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.listPadding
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
                LazyColumn(contentPadding = listPadding(24), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                    item { Summary(state.cards) }
                    val due = state.cards.mapNotNull { it.due }
                    if (due.isNotEmpty()) {
                        item {
                            Text(
                                "${due.size} 人低于约定余额，按约定共需充值 ${Format.quota(due.sumOf { it.topUp })}",
                                style = MaterialTheme.typography.titleSmall, color = StatusColors.warn, modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FollowSort.entries.forEach { s ->
                                FilterChip(selected = s == state.sort, onClick = { vm.setSort(s) }, label = { Text(s.label) })
                            }
                        }
                    }
                    items(state.sorted, key = { it.followed.id }) { card ->
                        FollowedUserCard(
                            card,
                            onQuota = { quotaTarget = card.user },
                            onUnfollow = { unfollowTarget = card },
                            onAgreement = { agreementTarget = card },
                            onTopUp = { topUpTarget = card },
                        )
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
private fun Summary(cards: List<FollowCard>) {
    val attention = cards.count { it.due != null || it.isOut || it.isLow }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            SummaryCell("余额合计", totalOf(cards) { it.user?.quota }, Modifier.weight(1f))
            SummaryCell("今日消费", totalOf(cards) { it.todayQuota }, Modifier.weight(1f))
            SummaryCell("近7天", totalOf(cards) { it.weekQuota }, Modifier.weight(1f))
            SummaryCell("需留意", "$attention 人", Modifier.weight(1f))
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
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FollowedUserCard(
    card: FollowCard,
    onQuota: () -> Unit,
    onUnfollow: () -> Unit,
    onAgreement: () -> Unit,
    onTopUp: () -> Unit,
) {
    var expanded by rememberSaveable(card.followed.id) { mutableStateOf(false) }
    val user = card.user
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(card.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    when {
                        user != null && !user.isEnabled -> BadChip("已禁用")
                        card.isOut -> BadChip("已用完")
                        card.isLow -> WarnChip("快用完")
                    }
                }
                IconButton(onClick = onUnfollow) { Icon(Icons.Default.Star, contentDescription = "取消关注", tint = StatusColors.warn) }
                IconButton(onClick = onQuota, enabled = user != null) {
                    Icon(Icons.Default.AddCard, contentDescription = "充值", tint = if (user != null) MaterialTheme.colorScheme.primary else muted)
                }
            }
            val balanceColor = when {
                card.isOut -> StatusColors.bad
                card.isLow || card.due != null -> StatusColors.warn
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyValue("余额", quotaOrDash(user?.quota), Modifier.weight(1f), valueColor = balanceColor)
                KeyValue("今日消费", quotaOrDash(card.todayQuota), Modifier.weight(1f))
                KeyValue("近7天", quotaOrDash(card.weekQuota), Modifier.weight(1f))
                KeyValue(
                    "预计可用", daysLeftLabel(card), Modifier.weight(1f),
                    valueColor = if (card.isOut) StatusColors.bad else if (card.isLow) StatusColors.warn else MaterialTheme.colorScheme.onSurface,
                )
            }
            val line = listOfNotNull(
                user?.let { u -> u.remark?.ifBlank { null } ?: u.display_name.takeIf { it.isNotBlank() && it != u.username } },
                user?.let { "分组 ${it.group}" },
                card.rpm?.takeIf { it > 0 }?.let { "正在使用 $it RPM" },
                card.usage?.let { u -> if (u.lastActiveHour > 0) "最近使用 ${lastActiveLabel(u.lastActiveHour)}" else null },
            ).joinToString(" · ")
            if (line.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(line, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 10.dp))
            }
            AgreementRow(card, onAgreement, onTopUp)
            when {
                card.error != null -> Notice(card.error, MaterialTheme.colorScheme.error)
                card.loading && user == null -> Notice("加载中…", muted)
            }
            if (expanded && user != null) Details(user, card)
        }
    }
}

@Composable
private fun Details(user: AdminUser, card: FollowCard) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(end = 10.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyValue("累计消费", Format.quota(user.used_quota), Modifier.weight(1f))
            KeyValue("累计请求", Format.number(user.request_count), Modifier.weight(1f))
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
        BarChart(points = usage.days, modifier = Modifier.fillMaxWidth().height(96.dp))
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

@Composable
private fun Notice(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(top = 4.dp, end = 10.dp))
}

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
