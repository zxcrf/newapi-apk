@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.upstream

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Close
import com.newapi.admin.data.ops.UpstreamAlerts
import com.newapi.admin.data.ops.UpstreamFocus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.DayCell
import com.newapi.admin.data.model.VerdictReason
import com.newapi.admin.data.model.VerdictStatus
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.FilterStrip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.MenuChip
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.common.listPadding
import com.newapi.admin.ui.theme.StatusColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun UpstreamScreen(onBack: () -> Unit, vm: UpstreamViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val alerts by Graph.alerts.site.collectAsStateWithLifecycle(initialValue = Graph.alerts.current)
    val auth by Graph.store.state.collectAsStateWithLifecycle()
    // The server takes these writes from a signed-in session only, never from an access token.
    val canWrite = auth.mode == AuthMode.SESSION
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var openAccount by rememberSaveable { mutableStateOf<Int?>(null) }
    // Only the wallets the low-balance alert counted: the ones below their line that are not silenced.
    var lowOnly by rememberSaveable { mutableStateOf(false) }
    // An alert tapped on the overview says which half of this screen it is about.
    LaunchedEffect(Unit) {
        UpstreamRequest.pending.collect { focus ->
            if (focus != null) {
                UpstreamRequest.pending.value = null
                tab = if (focus == UpstreamFocus.ABNORMAL) 1 else 0
                lowOnly = focus == UpstreamFocus.LOW
                if (focus == UpstreamFocus.ABNORMAL) vm.setFilter(KeyFilter.ABNORMAL)
            }
        }
    }
    val permission = rememberNotificationPermission()
    val data = state.data
    val ready = data != null && data.accounts.isNotEmpty()

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column {
                CompactTopBar(
                    scrollBehavior = scrollBehavior,
                    title = {
                        Column {
                            Text("上游对账")
                            if (data != null && data.last_sync_at > 0) Text(
                                if (data.syncing) "正在同步…" else "同步于 ${Format.relative(data.last_sync_at)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
                    actions = {
                        if (canWrite && data?.setting?.enabled == true) {
                            IconButton(onClick = vm::sync, enabled = !data.syncing && !state.saving) {
                                if (data.syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Sync, contentDescription = "立即同步")
                            }
                        }
                        IconButton(onClick = { settingsOpen = true }, enabled = data != null) { Icon(Icons.Default.Tune, contentDescription = "预警与对账设置") }
                    },
                )
                if (ready) {
                    // The same counts as the overview's alerts, so the number tapped there is the number found here.
                    val low = UpstreamAlerts.low(data!!, alerts.config).size
                    val abnormal = UpstreamAlerts.abnormalDays(data)
                    TabRow(selectedTabIndex = tab) {
                        Tab(tab == 0, onClick = { tab = 0 }, modifier = Modifier.padding(vertical = 10.dp)) { TabLabel("余额", low, "不足") }
                        Tab(tab == 1, onClick = { tab = 1 }, modifier = Modifier.padding(vertical = 10.dp)) { TabLabel("对账", abnormal, "异常") }
                    }
                }
            }
        },
    ) { padding ->
        val body = Modifier.padding(padding)
        when {
            data == null && state.loading -> LoadingBox(body)
            data == null -> ErrorBox(state.error.orEmpty(), body, onRetry = vm::refresh)
            else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh, modifier = body.fillMaxSize()) {
                LazyColumn(contentPadding = listPadding(24), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                    if (data.sync_error.isNotBlank()) item { Text("上次同步出错：${data.sync_error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    when {
                        !data.setting.enabled && data.accounts.isEmpty() -> item { TurnOn(state.saving) { vm.saveSetting(mapOf("enabled" to true)) } }
                        data.accounts.isEmpty() -> item { Notice("等待首次同步", "站点正在读取各个上游的余额和账单。只有 new-api 和 sub2api 类型的上游能读到。") }
                        tab == 0 -> {
                            if (!data.setting.enabled) item { TurnOn(state.saving) { vm.saveSetting(mapOf("enabled" to true)) } }
                            else if (alerts.config.enabled && !permission.granted) item { PermissionBanner(permission.request) }
                            balances(data, alerts.config, lowOnly, onLowOnly = { lowOnly = it }) { openAccount = it.id }
                        }
                        else -> reconciliation(data, state, vm)
                    }
                }
            }
        }
    }

    if (settingsOpen && data != null) {
        SettingsSheet(data.setting, alerts, permission, onSaveSite = vm::saveSetting, onDismiss = { settingsOpen = false })
    }
    data?.accounts?.firstOrNull { it.id == openAccount }?.let { account ->
        WalletSheet(
            account, data.keys.filter { it.account_id == account.id }, data.setting, alerts.config.rule(account.id), alerts.config.enabled,
            onRule = { Graph.alerts.setRule(account.id, it) },
            onRename = if (canWrite) ({ vm.rename(account, it) }) else null,
            onDismiss = { openAccount = null },
        )
    }
    state.detail?.let { DayDetailSheet(it, canWrite, onRetry = vm::loadDetail, onAccept = vm::accept, onAdopt = vm::adoptPrice, onDismiss = vm::closeDay) }
}

@Composable
private fun TabLabel(text: String, count: Int, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        if (count > 0) BadChip("$count $what", Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun Notice(title: String, text: String, action: @Composable () -> Unit = {}) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            action()
        }
    }
}

@Composable
private fun TurnOn(saving: Boolean, onClick: () -> Unit) =
    Notice("站点没有开启上游对账", "开启后，服务器会定时读取各上游的余额和账单，余额查询、对账和预警都依赖它。") {
        Button(onClick = onClick, enabled = !saving) { Text("开启") }
    }

@Composable
private fun PermissionBanner(onRequest: () -> Unit) {
    Surface(color = StatusColors.warnContainer, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = legible(StatusColors.warn), modifier = Modifier.size(20.dp))
            Text("通知没有打开，收不到余额预警", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
            TextButton(onClick = onRequest) { Text("打开通知") }
        }
    }
}

// ------------------------------------------------------------------ balances

private fun LazyListScope.balances(data: BillingOverview, config: AlertConfig, lowOnly: Boolean, onLowOnly: (Boolean) -> Unit, onOpen: (BillingAccount) -> Unit) {
    val low = UpstreamAlerts.low(data, config)
    val silenced = UpstreamAlerts.lowMuted(data, config)
    item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                val readable = data.accounts.mapNotNull { it.balance }
                SummaryCell("余额合计", if (readable.isEmpty()) "—" else Format.credit(readable.sum()), Modifier.weight(1f))
                SummaryCell("今日花费", Format.credit(data.accounts.sumOf { it.spent_today }), Modifier.weight(1f))
                SummaryCell("近 24 小时", Format.credit(data.accounts.sumOf { it.spent_per_day }), Modifier.weight(1f))
            }
        }
    }
    if (low.isNotEmpty() || lowOnly) item {
        FilterStrip(Modifier.padding(bottom = 2.dp)) {
            FilterChip(
                selected = lowOnly, onClick = { onLowOnly(!lowOnly) }, label = { Text("余额不足 · ${low.size}") },
                trailingIcon = if (lowOnly) ({ Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(18.dp)) }) else null,
            )
            if (lowOnly) Text("最先用完的在前", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (lowOnly && low.isEmpty()) item { Notice("现在没有余额不足的钱包", "低于提醒线、且没有设为不提醒的钱包才会列在这里。") }
    items(if (lowOnly) low else sortAccounts(data.accounts), key = { "wallet ${it.id}" }) { account ->
        WalletCard(account, data.keys.filter { it.account_id == account.id }, config.line(account.id, data.setting).isLow(account), config, onClick = { onOpen(account) })
    }
    if (lowOnly && silenced.isNotEmpty()) item {
        Text(
            "另有 ${silenced.size} 个钱包也低于提醒线，但已设为不提醒：${silenced.joinToString("、") { it.name }}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun SummaryCell(label: String, value: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WalletCard(account: BillingAccount, keys: List<BillingKey>, low: Boolean, config: AlertConfig, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bad = legible(StatusColors.bad)
    val failing = keys.count { k -> k.sync_error.isNotEmpty() && k.channels.any { it.enabled } }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = if (account.active) Color.Unspecified else muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    when {
                        !account.active -> StatusChip("渠道已停用")
                        low && (account.balance ?: 0.0) <= 0 -> BadChip("已用完")
                        low -> BadChip("余额不足")
                    }
                    val rule = config.rule(account.id)
                    if (config.enabled && rule.muted) Icon(Icons.Default.NotificationsOff, contentDescription = "不提醒", tint = muted, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                    else if (config.enabled && (rule.lowBalance != null || rule.lowHours != null)) Icon(Icons.Default.NotificationsActive, contentDescription = "单独设置了提醒线", tint = muted, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                }
                Text(
                    if (account.balance == null) "读不到" else Format.credit(account.balance),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    color = when { low -> bad; account.balance == null || !account.active -> muted; else -> MaterialTheme.colorScheme.onSurface },
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyValue("约可用", account.runway_hours?.let { Format.span((it * 3600).toLong()) } ?: "—", Modifier.weight(1f), valueColor = if (low) bad else MaterialTheme.colorScheme.onSurface)
                KeyValue("今日", Format.credit(account.spent_today), Modifier.weight(1f))
                KeyValue("近 24 小时", Format.credit(account.spent_per_day), Modifier.weight(1f))
                KeyValue("账外变动", Format.credit(account.drift, signed = true), Modifier.weight(1f), valueColor = if (account.drift_flagged) bad else muted)
            }
            if (failing > 0) Text("$failing 个密钥读取失败，点开查看", style = MaterialTheme.typography.bodySmall, color = bad)
        }
    }
}

// ------------------------------------------------------------------ reconciliation

private fun LazyListScope.reconciliation(data: BillingOverview, state: UpstreamUiState, vm: UpstreamViewModel) {
    val active = data.keys.filter { it.hasActivity }
    item {
        FilterStrip(Modifier.padding(bottom = 2.dp)) {
            MenuChip(listOf(7, 14, 30).map { it to "近 $it 天" }, state.days, onSelect = vm::setDays, active = state.days != 7)
            KeyFilter.entries.forEach { f -> FilterChip(selected = state.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.label) }) }
        }
    }
    val shown = active.filter(state.filter::matches)
    if (shown.isEmpty()) item { Notice("没有符合条件的账单差异", "上游扣费与本站用量的差在容许误差内时，不算异常。") }
    // Looking for anomalies, the key with the most unexplained money comes first; otherwise wallets keep their usual order.
    val worstFirst = state.filter == KeyFilter.ABNORMAL
    if (worstFirst && shown.isNotEmpty()) item {
        Text("只看有计费异常的密钥 · 对不上的金额大的在前", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
    }
    val accounts = if (worstFirst) data.accounts.sortedByDescending { a -> shown.filter { it.account_id == a.id }.sumOf(::abnormalAmount) } else sortAccounts(data.accounts)
    accounts.forEach { account ->
        val keys = shown.filter { it.account_id == account.id }.let { if (worstFirst) it.sortedByDescending(::abnormalAmount) else it }
        if (keys.isEmpty()) return@forEach
        item(key = "head ${account.id}") { SectionTitle(account.name) }
        items(keys, key = { "key ${it.id}" }) { key -> KeyCard(key, onDay = { vm.openDay(DaySelection(key, it.day)) }) }
    }
}

@Composable
fun verdictColor(status: String): Color = when (status) {
    VerdictStatus.ABNORMAL -> legible(StatusColors.bad)
    VerdictStatus.EXPLAINED -> legible(StatusColors.warn)
    VerdictStatus.OK -> legible(StatusColors.ok)
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private const val DAYS_PER_ROW = 7

@Composable
private fun KeyCard(key: BillingKey, onDay: (DayCell) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(key.channelNames, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), color = if (key.channels.any { it.enabled }) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant)
                if (key.total.status.isNotEmpty()) Text(
                    if (key.total.status == VerdictStatus.UNKNOWN) "无法核对" else "合计 ${Format.credit(key.total.deviation, signed = true)}",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = verdictColor(key.total.status), modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (key.total.reasons.isNotEmpty()) Text(VerdictReason.join(key.total.reasons), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (key.sync_error.isNotEmpty()) Text("读取失败：${key.sync_error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (key.days.any { it.status.isNotEmpty() }) key.days.chunked(DAYS_PER_ROW).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { DayTile(it, Modifier.weight(1f)) { onDay(it) } }
                    repeat(DAYS_PER_ROW - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Fits a seventh of a phone's width: no currency sign, and fewer digits the larger the amount. */
private fun shortAmount(v: Double): String {
    val a = abs(v)
    val digits = when {
        a < 0.05 -> return "0"
        a < 9.95 -> String.format(Locale.US, "%.1f", a)
        a < 999.5 -> String.format(Locale.US, "%.0f", a)
        else -> String.format(Locale.US, "%.1fk", a / 1000)
    }
    return (if (v < 0) "-" else "+") + digits
}

@Composable
private fun DayTile(cell: DayCell, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = verdictColor(cell.status)
    val (container, border) = when (cell.status) {
        VerdictStatus.ABNORMAL -> StatusColors.badContainer to BorderStroke(1.dp, StatusColors.bad)
        VerdictStatus.EXPLAINED -> StatusColors.warnContainer to null
        "" -> Color.Transparent to null
        else -> scheme.surfaceContainerHigh to null
    }
    val spoken = "${cell.day} ${VerdictStatus.label(cell.status).ifEmpty { "没有用量" }} ${if (cell.status.isEmpty()) "" else Format.credit(cell.deviation, signed = true)}"
    Surface(color = container, border = border, shape = RoundedCornerShape(8.dp), modifier = modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
        Column(
            Modifier.clickable(enabled = cell.status.isNotEmpty(), onClick = onClick).padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(cell.day.drop(5), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            Text(
                when (cell.status) { "" -> "·"; VerdictStatus.UNKNOWN -> "?"; else -> shortAmount(cell.deviation) },
                style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, softWrap = false,
                fontWeight = if (cell.status == VerdictStatus.ABNORMAL) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
