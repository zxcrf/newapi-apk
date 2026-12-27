@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.logs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.theme.StatusColors
import java.util.Locale

/**
 * Everything about one log, the answer first: outcome and reason, then cost and timing, who and where, what the tokens
 * were and how they were priced. Raw fields stay folded.
 */
@Composable
fun LogDetailSheet(entry: LogEntry, hidden: Boolean, onFilter: ((LogFilter) -> LogFilter) -> Unit, onDismiss: () -> Unit) {
    val log = remember(entry, hidden) { if (hidden) entry.masked() else entry }
    val extra = remember(log) { LogExtra.from(log) }
    // Filters use the real value even while names are hidden. Audit events can only be filtered by user.
    fun only(field: LogField, value: String): (() -> Unit)? =
        if (value.isBlank() || (field != LogField.USER && LogType.auditCategory(log.type) != null)) null else ({ onFilter { it.with(field, value) } })

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (log.isRequest()) {
                RequestHeader(log, extra, only(LogField.MODEL, entry.model_name))
                if (log.type == LogType.ERROR) Reason(log.content.ifBlank { "服务器没有记录错误原因" }, StatusColors.bad)
                else if (extra.streamFailed) Reason(listOf(extra.streamFailure(), extra.streamEnd).filter { it.isNotBlank() }.joinToString("：").masking(entry, hidden), StatusColors.warn)
                KeyFigures(log, extra)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventChip(log)
                    Text(Format.time(log.created_at), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (log.content.isNotBlank()) SelectionContainer { Text(log.content, style = MaterialTheme.typography.bodyLarge) }
            }

            Block("归属（点漏斗只看同一项）") {
                Line("用户", withId(log.username, log.user_id), onOnly = only(LogField.USER, entry.username))
                Line("分组", log.group, onOnly = only(LogField.GROUP, entry.group))
                Line("渠道", if (log.channel > 0) "#${log.channel} ${log.channel_name.orEmpty()}".trim() else "", onOnly = only(LogField.CHANNEL, if (entry.channel > 0) entry.channel.toString() else ""))
                Line("令牌", withId(log.token_name, log.token_id), onOnly = only(LogField.TOKEN, entry.token_name))
                Line("来源 IP", log.ip)
            }

            if (log.isRequest()) {
                if (extra.totalInput > 0 || log.completion_tokens > 0) TokenBlock(log, extra)
                PriceBlock(log, extra)
                if (log.type != LogType.ERROR && log.content.isNotBlank()) Block("说明") { SelectionContainer { Text(log.content, style = MaterialTheme.typography.bodySmall) } }
            }

            Block("编号") {
                Line("请求 ID", log.request_id, mono = true, copy = true)
                Line("上游请求 ID", log.upstream_request_id, mono = true, copy = true)
                Line("日志 ID", if (log.id > 0) log.id.toString() else "", mono = true, copy = true)
            }
            // Free-form metadata can name anyone, so it is left out as a whole while names are hidden.
            if (!hidden) RawFields(log)
        }
    }
}

/** The stream's own error text may repeat names just like the content does. */
private fun String.masking(entry: LogEntry, hidden: Boolean): String = if (hidden) entry.copy(content = this).masked().content else this

private fun withId(name: String, id: Int): String = if (id > 0 && name.isNotBlank()) "$name  (ID $id)" else name

@Composable
private fun RequestHeader(log: LogEntry, extra: LogExtra, onOnlyModel: (() -> Unit)?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SelectionContainer { Text(log.model_name.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (extra.isMapped && extra.upstreamModel.isNotBlank()) Text("上游模型 ${extra.upstreamModel}", style = MaterialTheme.typography.bodySmall, color = muted)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                RequestStatusIcon(log, extra, Modifier.padding(end = 4.dp).size(14.dp))
                val outcome = if (log.type == LogType.ERROR) "错误" else if (extra.streamFailed) extra.streamFailure() else "成功"
                Text("$outcome · ${if (log.is_stream) "流式" else "非流"} · ${Format.time(log.created_at)}", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        if (onOnlyModel != null) OnlyButton("模型", onOnlyModel)
    }
}

@Composable
private fun Reason(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.12f), shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f).padding(vertical = 10.dp)) { Text(text, style = MaterialTheme.typography.bodyMedium, color = legible(color)) }
            CopyButton("原因", text)
        }
    }
}

private class Figure(val label: String, val value: String, val color: Color)

/** The figures looked up most often, large and side by side; in pairs where four would not fit. */
@Composable
private fun KeyFigures(log: LogEntry, extra: LogExtra) {
    val scheme = MaterialTheme.colorScheme
    val figures = listOfNotNull(
        Figure("费用", Format.quota(log.quota), scheme.primary),
        if (log.is_stream) Figure("TTFT 首字", if (extra.frtSeconds > 0) String.format(Locale.US, "%.2fs", extra.frtSeconds) else "—", frtColor(extra.frtSeconds))
        else Figure("TTFT 首字", "非流", scheme.onSurfaceVariant),
        Figure("E2E 总耗时", log.totalTime(), scheme.onSurface),
        extra.tokensPerSecond(log)?.let { Figure("速度 token/s", String.format(Locale.US, "%.1f", it), scheme.onSurface) },
    )
    val config = LocalConfiguration.current
    val perRow = if (figures.size == 4 && config.screenWidthDp / config.fontScale < 340) 2 else figures.size
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        figures.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { KeyFigure(it.label, it.value, Modifier.weight(1f), it.color) }
            }
        }
    }
}

@Composable
private fun KeyFigure(label: String, value: String, modifier: Modifier, color: Color) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small, modifier = modifier.fillMaxHeight()) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.Center)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** Input and output, and what the input was made of: a bar for the proportions, the exact counts below. */
@Composable
private fun TokenBlock(log: LogEntry, extra: LogExtra) = Block("Token") {
    Line("输入", groupDigits(extra.totalInput), strong = true)
    if (extra.cacheRead + extra.cacheWrite > 0) {
        val scheme = MaterialTheme.colorScheme
        val split = if (extra.cacheWrite5m > 0 && extra.cacheWrite1h > 0) "（5 分钟 ${groupDigits(extra.cacheWrite5m)}，1 小时 ${groupDigits(extra.cacheWrite1h)}）" else ""
        val parts = listOf(
            Triple("缓存命中", extra.cacheRead, scheme.primary) to "",
            Triple("缓存写入", extra.cacheWrite, scheme.tertiary) to split,
            Triple("未命中", extra.uncachedInput.coerceAtLeast(0), scheme.outline) to "",
        ).filter { it.first.second > 0 }
        Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            // A share too small to see still gets a sliver, so the bar shows every part listed below.
            parts.forEach { (part, _) -> Box(Modifier.weight((part.second.toFloat() / extra.totalInput).coerceAtLeast(0.01f)).fillMaxHeight().background(part.third)) }
        }
        parts.forEach { (part, note) ->
            Line(part.first, "${groupDigits(part.second)} · ${String.format(Locale.US, "%.1f%%", part.second * 100.0 / extra.totalInput)}$note", dot = part.third)
        }
    }
    Line("输出", groupDigits(log.completion_tokens), strong = true)
}

@Composable
private fun PriceBlock(log: LogEntry, extra: LogExtra) = Block("计费") {
    Line("费用", "${Format.quota(log.quota)}（原始额度 ${groupDigits(log.quota)}）", strong = true)
    if (extra.modelPrice > 0) Line("按次价格", Format.usd(extra.modelPrice, 4))
    else if (extra.modelRatio > 0) {
        Line("输入单价", "${extra.pricePerM(extra.modelRatio)} / 百万（倍率 ${trimRatio(extra.modelRatio)}）")
        if (extra.completionRatio > 0) Line("输出单价", "${extra.pricePerM(extra.modelRatio * extra.completionRatio)} / 百万（倍率 ${trimRatio(extra.completionRatio)}）")
        if (extra.cacheRatio > 0) Line("缓存单价", "${extra.pricePerM(extra.modelRatio * extra.cacheRatio)} / 百万（倍率 ${trimRatio(extra.cacheRatio)}）")
    }
    if (extra.billingMode.isNotBlank() && extra.billingMode != "default") Line("计费方式", if (extra.billingMode == "tiered_expr") "阶梯计费" else extra.billingMode)
    if (extra.groupRatio > 0) Line("分组倍率", "×${trimRatio(extra.groupRatio)}" + extra.ratioSourceSuffix())
}

/** Whatever else the server stored. Requests rarely need it; for events it is the substance, so it starts unfolded. */
@Composable
private fun RawFields(log: LogEntry) {
    val fields = remember(log) { parseOther(log.other) }
    if (fields.isEmpty()) return
    var unfolded by remember(log.id) { mutableStateOf(!log.isRequest()) }
    Column {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { unfolded = !unfolded }.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("原始字段（${fields.size}）", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (unfolded) CopyButton("全部原始字段", log.other)
            Icon(if (unfolded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (unfolded) "收起" else "展开", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (unfolded) SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fields.forEach { (key, value) ->
                    Column {
                        Text(otherLabel(key), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
private fun Block(title: String, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
            content()
        }
    }
}

/** Label and value; long values wrap instead of being cut off. Blank ones take no space. */
@Composable
private fun Line(label: String, value: String, strong: Boolean = false, mono: Boolean = false, copy: Boolean = false, dot: Color? = null, onOnly: (() -> Unit)? = null) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width((84 * LocalConfiguration.current.fontScale).dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) Box(Modifier.padding(end = 6.dp).size(8.dp).clip(MaterialTheme.shapes.small).background(dot))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SelectionContainer(Modifier.weight(1f).padding(vertical = 3.dp)) {
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, fontFamily = if (mono) FontFamily.Monospace else null)
        }
        if (copy) CopyButton(label, value)
        if (onOnly != null) OnlyButton(label, onOnly)
    }
}

@Composable
private fun OnlyButton(what: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(36.dp)) {
    Icon(Icons.Default.FilterAlt, contentDescription = "只看此$what", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
}

/** Confirms on the spot: a snackbar would be hidden behind the sheet. */
@Composable
private fun CopyButton(what: String, text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); copied = false } }
    IconButton(onClick = { clipboard.setText(AnnotatedString(text)); copied = true }, Modifier.size(36.dp)) {
        Icon(if (copied) Icons.Default.Check else Icons.Default.ContentCopy, contentDescription = if (copied) "已复制" else "复制$what", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}
