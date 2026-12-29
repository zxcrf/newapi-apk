@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.newapi.admin.data.model.LogType
import com.newapi.admin.data.ops.Attention
import com.newapi.admin.data.ops.AttentionInput
import com.newapi.admin.data.ops.AttentionItem
import com.newapi.admin.data.ops.AttentionLevel
import com.newapi.admin.data.ops.AttentionReport
import com.newapi.admin.data.ops.AttentionTarget
import com.newapi.admin.data.ops.byChannel
import com.newapi.admin.ui.logs.LogFilter
import com.newapi.admin.ui.logs.TimeRange
import com.newapi.admin.ui.upstream.AlertSettingsSheet
import com.newapi.admin.ui.upstream.rememberNotificationPermission
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.newapi.admin.data.ops.ChannelFocus
import com.newapi.admin.data.ops.DueAgreement
import com.newapi.admin.data.ops.UpstreamAlerts
import com.newapi.admin.data.ops.UpstreamFocus
import com.newapi.admin.ui.channels.ChannelFilter
import com.newapi.admin.ui.users.UserFilter
import java.time.LocalDate
import java.time.ZoneId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.AnalyticsSummary
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StatTile
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.common.listPadding
import com.newapi.admin.ui.theme.StatusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    /** Null opens the tab as it was left; a filter opens it on what one alert is about. The same goes for the others. */
    onOpenChannels: (ChannelFilter?) -> Unit,
    onOpenLogs: (LogFilter) -> Unit,
    onOpenUsers: (UserFilter?) -> Unit,
    /** True to list only the users below their top-up agreement. */
    onOpenFollows: (Boolean) -> Unit,
    onOpenUpstream: (UpstreamFocus?) -> Unit,
    /** Opens the site options on the one named. */
    onOpenOption: (String) -> Unit,
    vm: DashboardViewModel = viewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val followed by Graph.follows.followed.collectAsStateWithLifecycle(initialValue = Graph.follows.current)
    val agreements by Graph.follows.agreements.collectAsStateWithLifecycle(initialValue = Graph.follows.currentAgreements)
    val alerts by Graph.alerts.site.collectAsStateWithLifecycle(initialValue = Graph.alerts.current)
    val permission = rememberNotificationPermission()
    var alertSettings by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val upstream = s.upstream?.takeIf { it.setting.enabled && it.accounts.isNotEmpty() }
    // Back from another tab or from the background: figures older than a moment are read again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshIfStale() }
    val report = remember(s, alerts.config, agreements, followed) {
        Attention.build(
            AttentionInput(
                upstream = s.upstream, alertConfig = alerts.config, autoDisabled = s.autoDisabled, health = s.health, costs = s.costs,
                monitor = s.monitor, perf = s.perf, risks = s.risks,
                dueAgreements = if (agreements.isEmpty()) null else s.balances?.let { b ->
                    agreements.mapNotNull { (id, a) ->
                        b[id]?.takeIf(a::isDue)?.let { quota -> DueAgreement(followed.firstOrNull { it.id == id }?.username ?: "#$id", quota, a.floor, a.topUp) }
                    }.sortedByDescending { it.floor - it.quota }
                },
                dataExport = s.status?.enable_data_export, canEditOptions = s.isRoot,
            ),
            System.currentTimeMillis() / 1000,
        )
    }
    val rangeFilter = if (s.rangeDays <= 7) TimeRange.DAYS7 else TimeRange.DAYS30
    /** The errors of the stretch the success rate was measured over; the end of the day keeps a later refresh inside it. */
    fun errorsSince(since: Long): LogFilter =
        if (since <= 0) LogFilter(type = LogType.ERROR)
        else LogFilter(type = LogType.ERROR, range = TimeRange.CUSTOM, customStart = since, customEnd = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toEpochSecond() - 1)
    fun open(target: AttentionTarget) = when (target) {
        is AttentionTarget.Upstream -> onOpenUpstream(target.focus)
        is AttentionTarget.Channels -> onOpenChannels(ChannelFilter(focus = target.focus, focusGroups = target.groups, focusNote = target.note))
        is AttentionTarget.ErrorLogs -> onOpenLogs(errorsSince(target.since))
        is AttentionTarget.Users -> onOpenUsers(UserFilter(risk = target.focus))
        AttentionTarget.DueFollows -> onOpenFollows(true)
        is AttentionTarget.Setting -> onOpenOption(target.key)
        AttentionTarget.None -> Unit
    }
    val openErrors = { onOpenLogs(errorsSince(s.perf?.window_start ?: 0)) }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Column {
                        Text(s.status?.system_name?.ifBlank { null } ?: "概览", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(s.status?.version?.ifBlank { null }, s.self?.username?.let { "@$it" }).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    if (s.isAdmin) IconButton(onClick = { alertSettings = true }) {
                        // Alerts that are switched on but may not notify would fail silently, so the bell says so.
                        if (alerts.config.enabled && !permission.granted) Icon(Icons.Default.NotificationsOff, contentDescription = "预警通知没有权限", tint = legible(StatusColors.warn))
                        else Icon(Icons.Default.NotificationsNone, contentDescription = "预警通知")
                    }
                    IconButton(onClick = vm::reload) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                },
            )
        },
    ) { padding ->
        when {
            s.loading -> LoadingBox(Modifier.padding(padding))
            s.error != null && s.status == null -> ErrorBox(s.error ?: "", Modifier.padding(padding), onRetry = vm::reload)
            else -> PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::reload, modifier = Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(contentPadding = listPadding(24), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.isAdmin) item { AttentionCard(report, loading = s.risksLoading, checkedAt = s.checkedAt, onOpen = ::open) }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            RevenueTile(s, Modifier.weight(1f).clickable { onOpenLogs(LogFilter(type = LogType.CONSUME)) })
                            if (upstream != null) {
                                val spent = upstream.accounts.sumOf { it.spent_today }
                                val revenue = Format.quotaToUsd(s.todayStat?.quota ?: 0)
                                StatTile(
                                    "上游今日花费", Format.credit(spent), Modifier.weight(1f).clickable { onOpenUpstream(null) },
                                    hint = "毛利约", hintEnd = Format.credit(revenue - spent, signed = true),
                                    accent = MaterialTheme.colorScheme.tertiary,
                                )
                            } else SuccessTile(s, Modifier.weight(1f).clickable(onClick = openErrors))
                        }
                    }
                    if (upstream != null) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SuccessTile(s, Modifier.weight(1f).clickable(onClick = openErrors))
                                RunwayTile(upstream, alerts.config, Modifier.weight(1f).clickable { onOpenUpstream(null) })
                            }
                        }
                    }
                    item { TrafficRow(s, onOpenChannels) }
                    upstream?.let { u -> item { UpstreamCard(u, alerts.config) { onOpenUpstream(null) } } }
                    if (followed.isNotEmpty()) {
                        item {
                            Card(Modifier.fillMaxWidth().clickable { onOpenFollows(false) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = StatusColors.warn)
                                    Spacer(Modifier.width(10.dp))
                                    Text("我关注的用户", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    Text("${followed.size} 人", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("收入趋势", Modifier.weight(1f))
                            listOf(7, 14, 30).forEach { d ->
                                FilterChip(selected = s.rangeDays == d, onClick = { vm.setRange(d) }, label = { Text("${d}天") }, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    if (s.status?.enable_data_export == false) item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Text(
                                "站点没有开启数据看板，所以这里没有每日趋势、模型排行和用户用量。在网页端的系统设置里打开“数据看板”后，才会从那时起开始记录。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp),
                            )
                        }
                    } else item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(14.dp)) {
                                Row(Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f)) {
                                        Text("收入", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(Format.quota(s.rangeQuota), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("请求", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(Format.number(s.rangeCount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("Tokens", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(Format.number(s.rangeTokens), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                BarChart(points = s.days, modifier = Modifier.fillMaxWidth().height(150.dp))
                            }
                        }
                    }
                    s.analytics?.let { a ->
                        item { SectionTitle("用量统计（${s.rangeDays} 天）") }
                        item { AnalyticsCard(a) }
                    }
                    s.monitor?.takeIf { it.enabled }?.let { m ->
                        item {
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                SectionTitle("分组监控", Modifier.weight(1f))
                                listOf("90m" to "90分", "24h" to "24时", "7d" to "7天", "30d" to "30天").forEach { (w, label) ->
                                    FilterChip(selected = s.monitorWindow == w, onClick = { vm.setMonitorWindow(w) }, label = { Text(label) }, modifier = Modifier.padding(start = 4.dp))
                                }
                            }
                        }
                        item { GroupMonitorCard(m) }
                    }
                    if (s.models.isNotEmpty()) {
                        item { SectionTitle("模型收入排行（${s.rangeDays} 天）") }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    val max = s.models.maxOf { it.quota }.coerceAtLeast(1)
                                    s.models.forEach { m ->
                                        Column(Modifier.fillMaxWidth().clickable { onOpenLogs(LogFilter(range = rangeFilter, modelName = m.model)) }.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                            Row(Modifier.fillMaxWidth()) {
                                                Text(m.model, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(Format.quota(m.quota), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            LinearProgressIndicator(
                                                progress = { m.quota.toFloat() / max },
                                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                            )
                                            Text("${Format.number(m.count)} 次 · ${Format.number(m.tokens)} tokens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (s.users.isNotEmpty()) {
                        item { SectionTitle("用户消费排行（${s.rangeDays} 天）") }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    s.users.forEachIndexed { i, u ->
                                        Row(Modifier.fillMaxWidth().clickable { onOpenLogs(LogFilter(range = rangeFilter, username = u.username)) }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                                            Text(u.username, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${Format.number(u.count)} 次", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.width(12.dp))
                                            Text(Format.quota(u.quota), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (alertSettings) AlertSettingsSheet(alerts, permission, upstream = s.isRoot, onDismiss = { alertSettings = false })
}

/** What needs the operator now, worst first; each line leads to the screen where it can be dealt with. */
@Composable
private fun AttentionCard(report: AttentionReport, loading: Boolean, checkedAt: Long, onOpen: (AttentionTarget) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("需要关注", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                // The time says how old the lines are; the lists they lead to are read afresh.
                else if (report.items.isNotEmpty()) Text("${report.items.size} 项 · ${Format.hourMinute(checkedAt)} 检查", style = MaterialTheme.typography.labelMedium, color = muted)
            }
            if (report.items.isEmpty()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = legible(StatusColors.ok))
                    Spacer(Modifier.width(10.dp))
                    Text(if (loading) "正在检查…" else "现在没有需要处理的事", style = MaterialTheme.typography.bodyMedium)
                }
            } else report.items.forEach { item -> AttentionLine(item, onOpen) }
            if (report.checked.isNotEmpty()) {
                Text("已检查：${report.checked.joinToString("、")}", style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun AttentionLine(item: AttentionItem, onOpen: (AttentionTarget) -> Unit) {
    val color = when (item.level) {
        AttentionLevel.BAD -> StatusColors.bad
        AttentionLevel.WARN -> StatusColors.warn
        AttentionLevel.INFO -> StatusColors.info
    }
    val linked = item.target != AttentionTarget.None
    Row(Modifier.fillMaxWidth().clickable(enabled = linked) { onOpen(item.target) }.padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(legible(color)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (item.detail.isNotBlank()) Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (linked) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What users spent today is what the site earned; yesterday up to the same time of day tells ahead from behind. */
@Composable
private fun RevenueTile(s: DashboardUiState, modifier: Modifier) {
    val today = s.todayStat?.quota ?: 0
    val before = s.yesterdayStat?.quota
    // The change sits beside the label so that neither it nor yesterday's figure has to be cut to fit the other.
    val change = before?.takeIf { it > 0 }?.let { (today - it) * 100.0 / it }
    StatTile(
        "今日收入", Format.quota(today), modifier,
        hint = if (before == null) "自 00:00 起" else "昨日此时", hintEnd = before?.let { Format.quota(it) },
        badge = change?.let { String.format(Locale.US, "%+.0f%%", it) },
        badgeColor = legible(if ((change ?: 0.0) < 0) StatusColors.bad else StatusColors.ok),
    )
}

/** Share of real requests that succeeded over the last two clock hours. */
@Composable
private fun SuccessTile(s: DashboardUiState, modifier: Modifier) {
    val summary = s.perf?.summary
    val since = s.perf?.window_start?.takeIf { it > 0 }?.let { "${Format.hourMinute(it)} 起" }
    val hint = when {
        s.perf == null -> "站点未提供"
        summary == null -> "近两小时无请求"
        s.errorLogs > 0 -> "今日错误 ${s.errorLogs} 条"
        s.errorLogs == 0 && summary.success_rate < 100 -> "未记录错误日志"
        else -> "平均 ${Format.millis(summary.avg_latency_ms)}"
    }
    val accent = when {
        summary == null -> MaterialTheme.colorScheme.onSurfaceVariant
        summary.success_rate < Attention.SUCCESS_BAD_PCT -> legible(StatusColors.bad)
        summary.success_rate < Attention.SUCCESS_WARN_PCT -> legible(StatusColors.warn)
        else -> legible(StatusColors.ok)
    }
    StatTile("成功率", summary?.let { Attention.pct(it.success_rate) } ?: "—", modifier, hint = hint, accent = accent, badge = since.takeIf { summary != null })
}

/** The supplier wallet that runs dry first: that one decides how long the site keeps serving. */
@Composable
private fun RunwayTile(data: BillingOverview, config: AlertConfig, modifier: Modifier) {
    val tightest = data.accounts.filter { it.active && it.runway_hours != null }.minByOrNull { it.runway_hours ?: Double.MAX_VALUE }
    if (tightest == null) {
        StatTile("上游最短可用", "—", modifier, hint = "近期无花费", accent = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val low = config.line(tightest.id, data.setting).isLow(tightest)
    StatTile(
        "上游最短可用", Format.span(((tightest.runway_hours ?: 0.0) * 3600).toLong()), modifier,
        // The name gives way first: the balance is the number that says how urgent it is.
        hint = tightest.name, hintEnd = "余额 ${Format.credit(tightest.balance)}",
        accent = legible(if (low) StatusColors.bad else StatusColors.ok),
    )
}

/** Load and channel counts in one thin row: worth a glance, not a tile each. */
@Composable
private fun TrafficRow(s: DashboardUiState, onOpenChannels: (ChannelFilter?) -> Unit) {
    val auto = s.autoDisabled?.size
    val manual = if (s.disabledChannels >= 0 && auto != null) (s.disabledChannels - auto).coerceAtLeast(0) else null
    val ejected = s.health?.takeIf { it.enabled }?.byChannel()?.values?.count { it.ejected }
    // A count above zero leads to the channels it counts; everything else to the whole tab.
    fun Modifier.leadsTo(focus: ChannelFocus, count: Int?) = if ((count ?: 0) > 0) clickable { onOpenChannels(ChannelFilter(focus = focus)) } else this
    Card(Modifier.fillMaxWidth().clickable { onOpenChannels(null) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            MiniStat("RPM / TPM", "${s.todayStat?.rpm ?: 0} / ${Format.number(s.todayStat?.tpm ?: 0)}", Modifier.weight(1.4f))
            MiniStat("启用渠道", if (s.enabledChannels < 0) "—" else s.enabledChannels.toString(), Modifier.weight(1f))
            MiniStat("自动禁用", auto?.toString() ?: "—", Modifier.weight(1f).leadsTo(ChannelFocus.AUTO_DISABLED, auto), color = if ((auto ?: 0) > 0) legible(StatusColors.bad) else MaterialTheme.colorScheme.onSurface)
            if (ejected != null) MiniStat("路由暂停", ejected.toString(), Modifier.weight(1f).leadsTo(ChannelFocus.EJECTED, ejected), color = if (ejected > 0) legible(StatusColors.warn) else MaterialTheme.colorScheme.onSurface)
            else MiniStat("手动禁用", manual?.toString() ?: "—", Modifier.weight(1f))
        }
    }
}

/** Minimal dependency-free bar chart: one bar per day, labelled with the day of month. */
@Composable
internal fun BarChart(points: List<DayPoint>, modifier: Modifier = Modifier) {
    val barColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val fmt = SimpleDateFormat("d", Locale.getDefault())
    val labels = points.map { fmt.format(Date(it.dayStart * 1000)) }
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    Canvas(modifier) {
        if (points.isEmpty()) return@Canvas
        val max = points.maxOf { it.quota }.coerceAtLeast(1).toFloat()
        val labelHeight = 16.dp.toPx()
        val chartHeight = size.height - labelHeight
        val slot = size.width / points.size
        val barWidth = (slot * 0.6f).coerceAtMost(28.dp.toPx())
        // horizontal guide lines
        for (i in 1..3) {
            val y = chartHeight * i / 4f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        points.forEachIndexed { i, p ->
            val h = (p.quota / max) * (chartHeight - 4.dp.toPx())
            val x = slot * i + (slot - barWidth) / 2
            drawRoundRect(
                color = if (p.quota == 0L) gridColor else barColor,
                topLeft = Offset(x, chartHeight - h.coerceAtLeast(2.dp.toPx())),
                size = Size(barWidth, h.coerceAtLeast(2.dp.toPx())),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
            )
            val every = if (points.size > 16) 3 else if (points.size > 9) 2 else 1
            if (i % every == 0) {
                val layout = textMeasurer.measure(labels[i], labelStyle)
                drawText(layout, topLeft = Offset(slot * i + (slot - layout.size.width) / 2, chartHeight + 2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Fork usage analytics: token mix, cache hit rate and the per-group ranking quota_data cannot provide. */
@Composable
private fun AnalyticsCard(a: AnalyticsSummary) {
    val t = a.totals
    val cacheRate = if (t.prompt_tokens > 0) t.cache_read_tokens * 100.0 / t.prompt_tokens else 0.0
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth()) {
                MiniStat("请求", Format.number(t.request_count), Modifier.weight(1f))
                MiniStat("输入", Format.number(t.prompt_tokens), Modifier.weight(1f))
                MiniStat("输出", Format.number(t.completion_tokens), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth()) {
                MiniStat("缓存读", Format.number(t.cache_read_tokens), Modifier.weight(1f), color = StatusColors.ok)
                MiniStat("缓存写", Format.number(t.cache_write_tokens), Modifier.weight(1f))
                MiniStat("缓存命中率", String.format(Locale.US, "%.1f%%", cacheRate), Modifier.weight(1f), color = if (cacheRate > 0) StatusColors.ok else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (a.by_group.isNotEmpty()) {
                Text("分组消费", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val max = a.by_group.maxOf { it.quota }.coerceAtLeast(1)
                a.by_group.sortedByDescending { it.quota }.take(8).forEach { g ->
                    Column {
                        Row(Modifier.fillMaxWidth()) {
                            Text(g.name.ifBlank { "(无分组)" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${Format.number(g.request_count)} 次 · ${Format.quota(g.quota)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                        LinearProgressIndicator(progress = { g.quota.toFloat() / max }, modifier = Modifier.fillMaxWidth().height(4.dp))
                    }
                }
            }
        }
    }
}

/** Fork group monitor: availability and first-token latency of the synthetic probe per group. */
@Composable
private fun GroupMonitorCard(m: GroupMonitorStatus) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(vertical = 6.dp)) {
            if (m.groups.isEmpty()) Text("没有监控中的分组", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
            m.groups.forEach { g ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.group, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        when (g.status) {
                            "healthy" -> OkChip("正常")
                            "degraded" -> WarnChip("降级")
                            "down" -> BadChip("故障")
                            else -> StatusChip("未知", StatusColors.neutral, StatusColors.neutralContainer)
                        }
                    }
                    Text(
                        listOfNotNull(
                            g.model.ifBlank { null },
                            "×${com.newapi.admin.ui.common.trimNumber(g.group_ratio)}" + (g.base_group_ratio?.let { " (原 ×${com.newapi.admin.ui.common.trimNumber(it)})" } ?: ""),
                            if (g.sample_count > 0) String.format(Locale.US, "可用 %.1f%% (%d/%d)", g.availability_pct, g.success_count, g.sample_count) else "暂无探测",
                            if (g.avg_ttft_ms > 0) "首字 ${Format.millis(g.avg_ttft_ms.toLong())}" else null,
                            g.cache_rate_pct?.let { String.format(Locale.US, "缓存 %.0f%%", it) },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (g.last_error.isNotBlank() && g.status != "healthy") {
                        Text(g.last_error, style = MaterialTheme.typography.bodySmall, color = StatusColors.bad, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    ProbeStrip(g.strip)
                }
            }
        }
    }
}

/** One cell per probe / time bucket: green ok, amber slow, red failed, grey empty. */
@Composable
private fun ProbeStrip(slots: List<com.newapi.admin.data.model.GroupProbeSlot>) {
    if (slots.isEmpty()) return
    val empty = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(8.dp).padding(top = 2.dp)) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (slots.size - 1)) / slots.size
        slots.forEachIndexed { i, slot ->
            val color = when {
                slot.count == 0 -> empty
                slot.ok_count < slot.count -> StatusColors.bad
                slot.slow_count > 0 -> StatusColors.warn
                else -> StatusColors.ok
            }
            drawRect(color, topLeft = Offset(i * (w + gap), 0f), size = Size(w, size.height))
        }
    }
}

/** Supplier balances in one line: the total, and whichever wallets need a top-up, the one that runs dry first leading. */
@Composable
private fun UpstreamCard(data: BillingOverview, config: AlertConfig, onClick: () -> Unit) {
    val low = UpstreamAlerts.low(data, config)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = if (low.isEmpty()) MaterialTheme.colorScheme.primary else legible(StatusColors.bad))
                Spacer(Modifier.width(10.dp))
                Text("上游余额", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(Format.credit(data.accounts.mapNotNull { it.balance }.takeIf { it.isNotEmpty() }?.sum()), style = MaterialTheme.typography.bodyMedium, color = muted)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = muted)
            }
            // The names get the whole width of the card, under the title, instead of the strip left beside the total.
            if (low.isNotEmpty()) Text(
                "${low.size} 个不足：" + low.take(LOW_NAMED).joinToString("、") { it.name } + if (low.size > LOW_NAMED) " 等" else "",
                style = MaterialTheme.typography.bodySmall, color = legible(StatusColors.bad), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 34.dp, top = 2.dp),
            )
        }
    }
}

private const val LOW_NAMED = 4
