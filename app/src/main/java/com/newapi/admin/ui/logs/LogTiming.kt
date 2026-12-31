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
 * Output tokens per second over the whole request, the wait for the first token included: taking that wait off
 * turned a short answer after a long wait into a rate no model reaches. Null without output or without a duration.
 */
internal fun LogEntry.tokensPerSecond(extra: LogExtra): Double? {
    val seconds = totalSeconds(extra)
    return if (completion_tokens > 0 && seconds > 0) completion_tokens / seconds else null
}

/** 3.9s below a minute, 2m 4s from there on. */
internal fun fmtDuration(seconds: Double): String {
    val tenths = (seconds * 10).roundToLong()
    if (tenths < 600) return String.format(Locale.US, "%.1fs", tenths / 10.0)
    val whole = seconds.roundToLong()
    return "${whole / 60}m ${whole % 60}s"
}

internal fun fmtTokensPerSecond(rate: Double?): String = if (rate == null) "—" else "${rate.roundToLong()} t/s"
