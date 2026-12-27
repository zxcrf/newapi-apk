package com.newapi.admin.ui.logs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.legible
import com.newapi.admin.ui.theme.StatusColors

// Widths of the figures at the right edge, for the default font size. They never depend on the content, so every
// figure stands exactly below the one of the row above, and E2E lines up with the cache share.
private const val TTFT_WIDTH = 64
private const val LAST_WIDTH = 58
private const val TOKEN_WIDTH = 44

/**
 * One log in three lines: what (status, model, cost, time), where (group, channel) with the timing, and who (user)
 * with the tokens. Errors add their reason. Everything else is in [LogDetailSheet].
 */
@Composable
fun LogRow(entry: LogEntry, hidden: Boolean, onClick: () -> Unit) {
    val log = remember(entry, hidden) { if (hidden) entry.masked() else entry }
    val extra = remember(log) { LogExtra.from(log) }
    val isError = log.type == LogType.ERROR
    val modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
        .background(if (isError) StatusColors.bad.copy(alpha = 0.06f) else Color.Transparent)
        .padding(horizontal = 12.dp, vertical = 5.dp)
    if (log.isRequest()) RequestRow(log, extra, modifier) else EventRow(log, modifier)
}

internal fun LogEntry.isRequest(): Boolean = type == LogType.CONSUME || type == LogType.ERROR

@Composable
private fun RequestRow(log: LogEntry, extra: LogExtra, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)
    val config = LocalConfiguration.current
    // With little room or large fonts the tokens get a line of their own rather than cutting off names.
    val roomy = config.screenWidthDp - (TTFT_WIDTH + LAST_WIDTH) * config.fontScale >= 220
    val place = listOf(log.group, if (log.channel > 0) "#${log.channel} ${log.channel_name.orEmpty()}".trim() else "").filter { it.isNotBlank() }.joinToString(" · ")
    val hasTokens = extra.totalInput > 0 || log.completion_tokens > 0

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RequestStatusIcon(log, extra, Modifier.padding(end = 6.dp).size(14.dp))
            Text(
                log.model_name.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Text(
                Format.quota(log.quota), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                color = if (log.quota > 0) MaterialTheme.colorScheme.primary else muted, modifier = Modifier.padding(start = 8.dp),
            )
            TimeText(log, Modifier.padding(start = 8.dp))
        }
        Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(place, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            if (roomy) Timing(log, extra, small)
        }
        Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(log.username, style = small, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            if (!roomy) Timing(log, extra, small) else if (hasTokens) Tokens(log, extra, small)
        }
        if (!roomy && hasTokens) Row(Modifier.padding(top = 1.dp)) { Tokens(log, extra, small) }
        val problem = if (log.type == LogType.ERROR) log.content else if (extra.streamFailed) extra.streamFailure() else ""
        if (problem.isNotBlank()) {
            Text(
                problem.replace(Regex("\\s+"), " "), style = small, fontWeight = FontWeight.Normal,
                color = legible(if (log.type == LogType.ERROR) StatusColors.bad else StatusColors.warn),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/** Time to the first token next to the time of the whole request; requests without streaming only have the latter. */
@Composable
private fun RowScope.Timing(log: LogEntry, extra: LogExtra, style: TextStyle) {
    if (!log.is_stream) Text("非流", style = style, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.figure(TTFT_WIDTH))
    else Figure("TTFT ", if (extra.frtSeconds > 0) fmtSeconds(extra.frtSeconds) else "—", TTFT_WIDTH, style, frtColor(extra.frtSeconds))
    Figure("E2E ", log.totalTime(), LAST_WIDTH, style)
}

@Composable
private fun RowScope.Tokens(log: LogEntry, extra: LogExtra, style: TextStyle) {
    Figure("入", compactTokens(extra.totalInput), TOKEN_WIDTH, style)
    Figure("出", compactTokens(log.completion_tokens), TOKEN_WIDTH, style)
    extra.cacheHit?.let { Figure("缓存", "${it.toInt()}%", LAST_WIDTH, style) } ?: Spacer(Modifier.figure(LAST_WIDTH))
}

@Composable
private fun Modifier.figure(width: Int): Modifier = width((width * LocalConfiguration.current.fontScale).dp)

@Composable
private fun Figure(label: String, value: String, width: Int, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurface) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal, fontSize = 11.sp)) { append(label) }
            append(value)
        },
        style = style, color = color, maxLines = 1, softWrap = false, modifier = Modifier.figure(width),
    )
}

/** Top-ups and audit events are all about whom they concern and what their text says. */
@Composable
private fun EventRow(log: LogEntry, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        EventChip(log, Modifier.padding(end = 6.dp))
        Text(
            buildAnnotatedString {
                if (log.username.isNotBlank()) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(log.username); append("  ") }
                append(log.content.ifBlank { log.model_name.ifBlank { "—" } })
            },
            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        TimeText(log, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun TimeText(log: LogEntry, modifier: Modifier) = Text(
    Format.logTime(log.created_at), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal,
    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = modifier,
)

/** The three outcomes differ in shape as well as in colour. */
@Composable
internal fun RequestStatusIcon(log: LogEntry, extra: LogExtra, modifier: Modifier) = when {
    log.type == LogType.ERROR -> Icon(Icons.Default.Error, contentDescription = "错误", tint = legible(StatusColors.bad), modifier = modifier)
    extra.streamFailed -> Icon(Icons.Default.Warning, contentDescription = extra.streamFailure(), tint = legible(StatusColors.warn), modifier = modifier)
    else -> Icon(Icons.Default.CheckCircle, contentDescription = "成功", tint = legible(StatusColors.ok), modifier = modifier)
}

@Composable
internal fun EventChip(log: LogEntry, modifier: Modifier = Modifier) = when (log.type) {
    LogType.TOPUP, LogType.REFUND -> OkChip(LogType.label(log.type), modifier)
    LogType.MANAGE -> WarnChip("管理", modifier)
    else -> StatusChip(LogType.label(log.type), modifier = modifier)
}

@Composable
internal fun frtColor(seconds: Double): Color = when (FirstTokenPace.of(seconds)) {
    FirstTokenPace.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    FirstTokenPace.FINE -> legible(StatusColors.ok)
    FirstTokenPace.SLOW -> legible(Color(0xFFCA8A04))
    FirstTokenPace.BAD -> legible(StatusColors.bad)
}

/** The server only keeps whole seconds and cuts off the rest. */
internal fun LogEntry.totalTime(): String = if (use_time > 0) "${use_time}s" else "<1s"

/** 451 · 6.3K · 188K · 1.2M: at most four characters and a unit. */
private fun compactTokens(n: Long): String = when {
    n < 1_000 -> n.toString()
    n < 100_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1000.0)
    n < 1_000_000 -> String.format(java.util.Locale.US, "%.0fK", n / 1000.0)
    else -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
}

/** Whole seconds are rounded up, so a figure never reads "10s" or "30s" while its colour says it is over the limit. */
private fun fmtSeconds(seconds: Double): String =
    if (seconds <= 0) "—" else if (seconds < 10) String.format(java.util.Locale.US, "%.1fs", seconds) else "${kotlin.math.ceil(seconds).toLong()}s"
