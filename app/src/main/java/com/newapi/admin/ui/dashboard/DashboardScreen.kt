@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.dashboard

import androidx.compose.foundation.Canvas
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
fun DashboardScreen(onOpenChannels: () -> Unit, onOpenLogs: () -> Unit, onOpenFollows: () -> Unit, onOpenUpstream: () -> Unit, vm: DashboardViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val followed by Graph.follows.followed.collectAsStateWithLifecycle(initialValue = Graph.follows.current)
    val alerts by Graph.alerts.site.collectAsStateWithLifecycle(initialValue = Graph.alerts.current)
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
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
                actions = { IconButton(onClick = vm::refresh) { Icon(Icons.Default.Refresh, contentDescription = "刷新") } },
            )
        },
    ) { padding ->
        when {
            s.loading -> LoadingBox(Modifier.padding(padding))
            s.error != null && s.status == null -> ErrorBox(s.error ?: "", Modifier.padding(padding), onRetry = vm::refresh)
            else -> PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(contentPadding = listPadding(24), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("今日消费", Format.quota(s.todayStat?.quota ?: 0), Modifier.weight(1f), hint = "自 00:00 起")
                            StatTile("RPM / TPM", "${s.todayStat?.rpm ?: 0} / ${Format.number(s.todayStat?.tpm ?: 0)}", Modifier.weight(1f), hint = "最近一分钟", accent = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile(
                                "渠道", if (s.enabledChannels < 0) "—" else "${s.enabledChannels} 启用",
                                Modifier.weight(1f).clickable(onClick = onOpenChannels),
                                hint = if (s.disabledChannels > 0) "${s.disabledChannels} 个已禁用" else "全部正常",
                                accent = if (s.disabledChannels > 0) StatusColors.warn else StatusColors.ok,
                            )
                            StatTile(
                                "我的余额", Format.quota(s.self?.quota ?: 0), Modifier.weight(1f),
                                hint = "已用 ${Format.quota(s.self?.used_quota ?: 0)} · ${s.self?.request_count ?: 0} 次",
                                accent = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                    s.upstream?.takeIf { it.setting.enabled && it.accounts.isNotEmpty() }?.let { u ->
                        item { UpstreamCard(u, alerts.config, onOpenUpstream) }
                    }
                    if (followed.isNotEmpty()) {
                        item {
                            Card(Modifier.fillMaxWidth().clickable(onClick = onOpenFollows), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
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
                            SectionTitle("消费趋势", Modifier.weight(1f))
                            listOf(7, 14, 30).forEach { d ->
                                FilterChip(selected = s.rangeDays == d, onClick = { vm.setRange(d) }, label = { Text("${d}天") }, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(14.dp)) {
                                Row(Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f)) {
                                        Text("消费", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        item { SectionTitle("模型消费排行") }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    val max = s.models.maxOf { it.quota }.coerceAtLeast(1)
                                    s.models.forEach { m ->
                                        Column(Modifier.fillMaxWidth().clickable(onClick = onOpenLogs).padding(horizontal = 14.dp, vertical = 6.dp)) {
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
                        item { SectionTitle("用户消费排行") }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    s.users.forEachIndexed { i, u ->
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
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

/** Supplier balances in one line: the total, and whichever wallets need a top-up. */
@Composable
private fun UpstreamCard(data: BillingOverview, config: AlertConfig, onClick: () -> Unit) {
    val low = data.accounts.filter { config.line(it.id, data.setting).isLow(it) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = if (low.isEmpty()) MaterialTheme.colorScheme.primary else legible(StatusColors.bad))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("上游余额", style = MaterialTheme.typography.bodyLarge)
                if (low.isNotEmpty()) Text("余额不足：${low.joinToString("、") { it.name }}", style = MaterialTheme.typography.bodySmall, color = legible(StatusColors.bad), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(Format.credit(data.accounts.mapNotNull { it.balance }.takeIf { it.isNotEmpty() }?.sum()), style = MaterialTheme.typography.bodyMedium, color = muted)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
    }
}
