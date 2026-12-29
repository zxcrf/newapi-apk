package com.newapi.admin.ui.channels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.ops.ChannelTraffic
import com.newapi.admin.data.ops.ejectReasonText
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.common.trimNumber
import com.newapi.admin.ui.theme.StatusColors

/** Below this, in USD, a known balance is worth a warning. */
private const val LOW_BALANCE = 5.0

/**
 * One channel on a fixed grid: name and controls, groups beside models, then four figures in equal columns, so each
 * stands exactly below the one of the row above. Colour is kept for what calls for a judgement; a channel that is
 * off fades. A further line only appears for what is not true of every channel: balance, cost, traffic, problems.
 */
@Composable
fun ChannelRow(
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
    val enabled = channel.status == ChannelStatus.ENABLED
    val autoDisabled = channel.status == ChannelStatus.AUTO_DISABLED
    val scheme = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)
    val config = LocalConfiguration.current
    val roomy = config.screenWidthDp / config.fontScale >= 340
    val fade = Modifier.alpha(if (enabled || autoDisabled) 1f else 0.55f)
    val kind = listOfNotNull(
        ChannelTypes.name(channel.type), channel.tag?.ifBlank { null },
        channel.channel_info?.takeIf { it.is_multi_key }?.let { "${it.multi_key_size} 密钥" },
    ).joinToString(" · ")

    Column(Modifier.fillMaxWidth().background(if (autoDisabled) StatusColors.bad.copy(alpha = 0.06f) else Color.Transparent).clickable(onClick = onClick)) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(fade.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("#${channel.id}", style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Text(
                    channel.name, style = MaterialTheme.typography.titleSmall, fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp),
                )
                if (roomy) Text(kind, style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 104.dp))
            }
            Switch(checked = enabled, onCheckedChange = { onToggle() }, modifier = Modifier.width(46.dp).height(34.dp).scale(0.65f))
            IconButton(onClick = onQuickTest, enabled = test?.running != true, modifier = Modifier.size(38.dp, 34.dp)) {
                if (test?.running == true) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.PlayArrow, contentDescription = "测试", tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
            ActionMenu(onTest, onRouting, onLogs, onBalance, onCopy, onDelete)
        }
        Column(fade.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
            if (!roomy) Text(kind, style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row {
                Text(counted(channel.groupList, "组"), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                Text(counted(channel.modelList, "模型").ifEmpty { "没有模型" }, style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            val figures = listOf<@Composable (Modifier) -> Unit>(
                { m -> Text(labelled("优先", "${channel.priority ?: 0}/${channel.weight ?: 0}", scheme.onSurface), style = small, maxLines = 1, softWrap = false, modifier = m.clickable(onClickLabel = "调整优先级 / 权重", onClick = onRouting)) },
                { m -> Text(labelled("并发", concurrency(channel), concurrencyColor(channel)), style = small, maxLines = 1, softWrap = false, modifier = m) },
                { m -> Text(labelled("响应", if (channel.response_time <= 0) "未测" else Format.millis(channel.response_time), responseColor(channel.response_time)), style = small, maxLines = 1, softWrap = false, modifier = m) },
                { m -> Text(labelled("已用", Format.quota(channel.used_quota), scheme.onSurface), style = small, maxLines = 1, softWrap = false, modifier = m) },
            )
            figures.chunked(if (roomy) 4 else 2).forEach { line -> Row { line.forEach { it(Modifier.weight(1f).padding(vertical = 2.dp)) } } }

            val extras = extras(channel, cost, traffic)
            if (extras.isNotEmpty()) Text(extras, style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (autoDisabled) Problem(
                listOfNotNull(if (channel.statusTime > 0) "${Format.relative(channel.statusTime)}被自动禁用" else "自动禁用", channel.statusReason.ifBlank { null }).joinToString("："),
            )
            if (test != null && !test.running && test.ok != null) {
                if (test.ok) Problem("测试通过 ${String.format(java.util.Locale.US, "%.2f", test.seconds)}s", StatusColors.ok)
                else Problem("测试失败：${test.message.ifBlank { "没有返回原因" }}")
            }
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
    }
}

/** An enabled channel that does badly on requests; a tap shows its errors. */
@Composable
internal fun TroubledChannelRow(t: ChannelTraffic, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)
    val accent = if (t.ejected) StatusColors.warn else StatusColors.bad
    Column(Modifier.fillMaxWidth().background(accent.copy(alpha = 0.06f)).clickable(onClick = onClick)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${t.channelId}", style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp))
                    if (t.ejected) WarnChip("路由暂停") else BadChip("失败率高")
                }
                Problem(if (t.ejected) pause(t) else recent(t), accent)
                Text(
                    listOf(t.groups.joinToString("、"), if (t.ejected) recent(t) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = small, fontWeight = FontWeight.Normal, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Text("错误日志", style = small, color = scheme.primary, modifier = Modifier.padding(start = 8.dp))
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
    }
}

@Composable
private fun ActionMenu(onTest: () -> Unit, onRouting: () -> Unit, onLogs: () -> Unit, onBalance: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(38.dp, 34.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = "操作", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf("选择模型测试" to onTest, "调整优先级 / 权重" to onRouting, "查看日志" to onLogs, "更新余额" to onBalance, "复制渠道" to onCopy).forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
            DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
private fun Problem(text: String, color: Color = StatusColors.bad) = Text(
    text, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp), color = legible(color), maxLines = 3, overflow = TextOverflow.Ellipsis,
)

/** The number leads once there are several, so it survives when the names are cut off. */
private fun counted(names: List<String>, unit: String): String = if (names.size > 1) "${names.size} $unit：${names.joinToString("、")}" else names.firstOrNull().orEmpty()

@Composable
private fun labelled(label: String, value: String, color: Color): AnnotatedString {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return buildAnnotatedString {
        withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal, fontSize = 11.sp)) { append("$label ") }
        withStyle(SpanStyle(color = color)) { append(value) }
    }
}

private fun concurrency(c: Channel): String = if (c.maxConcurrency > 0) "${c.in_flight}/${c.maxConcurrency}" else c.in_flight.toString()

/** Full is red, four fifths full is a warning, idle steps back. */
@Composable
private fun concurrencyColor(c: Channel): Color = when {
    c.maxConcurrency > 0 && c.in_flight >= c.maxConcurrency -> legible(StatusColors.bad)
    c.maxConcurrency > 0 && c.in_flight * 5 >= c.maxConcurrency * 4 -> legible(StatusColors.warn)
    c.in_flight == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.onSurface
}

@Composable
private fun responseColor(ms: Long): Color = when {
    ms <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
    ms > 5000 -> legible(StatusColors.bad)
    ms > 2000 -> legible(StatusColors.warn)
    else -> legible(StatusColors.ok)
}

/** What only some channels have, with colour on the parts that need a look. */
@Composable
private fun extras(channel: Channel, cost: UpstreamRateSummary?, traffic: ChannelTraffic?): AnnotatedString {
    val bad = legible(StatusColors.bad)
    val warn = legible(StatusColors.warn)
    val failing = cost?.failing_groups.orEmpty()
    val parts = listOfNotNull<Pair<String, Color?>>(
        if (failing.isNotEmpty()) "利润不达标：${failing.joinToString("、")}" to bad else null,
        if (channel.balance != 0.0) "余额 ${Format.usd(channel.balance)}" to (if (channel.balance < 0) bad else if (channel.balance < LOW_BALANCE) warn else null) else null,
        if (cost != null && cost.basis.known) "成本 ×${trimNumber(cost.basis.ratio)}${if (cost.basis.stale) "（过期）" else ""}" to null else null,
        traffic?.takeIf { it.ejected }?.let { "路由暂停：${pause(it)}" to warn },
        // Back in rotation, said plainly and without colour: nothing is wrong now, but the pauses were moments ago.
        traffic?.takeIf { it.recovered }?.let { t -> "刚恢复，近期被暂停 ${t.ejections} 次" + (ejectReasonText(t.reason).ifBlank { null }?.let { "（上次：$it）" } ?: "") to null },
        traffic?.let(::recent)?.ifEmpty { null }?.let { it to (if (traffic.failing) bad else null) },
    )
    return buildAnnotatedString {
        parts.forEachIndexed { i, (text, color) ->
            if (i > 0) append(" · ")
            if (color == null) append(text) else withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(text) }
        }
    }
}

/** The recent window, health probes included. The server starts it over when it pauses a channel. */
private fun recent(t: ChannelTraffic): String {
    if (t.total <= 0) return ""
    val span = if (t.ejected) "暂停后" else if (t.windowMinutes > 0) "近 ${t.windowMinutes} 分钟" else "近期"
    return listOfNotNull(
        "${span}失败 ${t.failures}/${t.total}",
        if (t.rateLimited > 0) "限流 ${t.rateLimited}" else null,
        if (t.ttftP90Ms > 0) "首字 P90 ${Format.millis(t.ttftP90Ms)}" else null,
    ).joinToString(" · ")
}

/** What led to the pause and when it ends, never the counts since, which say nothing about the cause. */
private fun pause(t: ChannelTraffic): String = listOf(
    ejectReasonText(t.reason),
    if (t.ejectedUntil > System.currentTimeMillis() / 1000) "暂停至 ${Format.logTime(t.ejectedUntil)}" else "已暂停",
).filter { it.isNotBlank() }.joinToString("，")
