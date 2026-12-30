package com.newapi.admin.ui.logs

import com.newapi.admin.data.model.LogEntry
import java.util.Locale
import kotlin.math.roundToLong

/**
 * How long the whole request took, in seconds. The log's own column is the difference of two whole-second timestamps
 * and reads up to a second short, so the precise value wins where the server stored one, and a stream is never shorter
 * than the wait for its first token.
 */
internal fun LogEntry.totalSeconds(extra: LogExtra): Double = when {
    extra.useTimeMs > 0 -> extra.useTimeMs / 1000.0
    !is_stream -> use_time.toDouble()
    else -> maxOf(use_time.toDouble(), extra.frtMs / 1000.0)
}

/**
 * Output tokens per second of generating: the whole time less the wait for the first token, which a request without
 * streaming does not have. Null where the generating time is unknown.
 */
internal fun LogEntry.tokensPerSecond(extra: LogExtra): Double? {
    if (completion_tokens <= 0) return null
    val precise = extra.useTimeMs > 0
    val totalMs = if (precise) extra.useTimeMs else use_time * 1000.0
    val frtMs = if (is_stream) maxOf(extra.frtMs, 0.0) else 0.0
    val generationMs = totalMs - frtMs
    if (generationMs <= 0) return null
    // Whole seconds are off by up to one, so less than a second left over says nothing.
    if (!precise && frtMs > 0 && generationMs < 1000) return null
    return completion_tokens / (generationMs / 1000.0)
}

/** 3.9s below a minute, 2m 4s from there on. */
internal fun fmtDuration(seconds: Double): String {
    val tenths = (seconds * 10).roundToLong()
    if (tenths < 600) return String.format(Locale.US, "%.1fs", tenths / 10.0)
    val whole = seconds.roundToLong()
    return "${whole / 60}m ${whole % 60}s"
}

/** Without the precise value, a total of zero only says that the request took less than a second. */
internal fun LogEntry.totalTimeText(extra: LogExtra): String = totalSeconds(extra).let { if (it > 0) fmtDuration(it) else "<1s" }

internal fun fmtTokensPerSecond(rate: Double?): String = if (rate == null) "—" else "${rate.roundToLong()} t/s"
