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
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StatTile
import com.newapi.admin.ui.common.listPadding
import com.newapi.admin.ui.theme.StatusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(onOpenChannels: () -> Unit, onOpenLogs: () -> Unit, onOpenFollows: () -> Unit, vm: DashboardViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val followed by Graph.follows.followed.collectAsStateWithLifecycle(initialValue = Graph.follows.current)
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
