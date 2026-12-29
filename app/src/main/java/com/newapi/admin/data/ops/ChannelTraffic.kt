package com.newapi.admin.data.ops

import com.newapi.admin.data.model.ChannelHealthStatus

/** How one channel did on real requests lately, summed over the models it serves. */
data class ChannelTraffic(
    val channelId: Int,
    val name: String,
    val total: Int,
    val failures: Int,
    val rateLimited: Int,
    val ttftP90Ms: Long,
    /** Health routing has taken the channel out of rotation for at least one group and model. */
    val ejected: Boolean,
    val ejectedUntil: Long,
    val reason: String,
    val groups: List<String>,
    val windowMinutes: Int,
    /**
     * The longest run of pauses any group has on this channel. The server keeps it for a while after the channel is back,
     * so above 0 without [ejected] means "was paused a moment ago".
     */
    val ejections: Int = 0,
) {
    val failurePct: Double get() = if (total <= 0) 0.0 else failures * 100.0 / total

    /** Enough requests to judge, and a fifth or more of them failed. */
    val failing: Boolean get() = total >= MIN_SAMPLES && failurePct >= HIGH_FAILURE_PCT
    val troubled: Boolean get() = ejected || failing

    /** Back in rotation after a pause. A pause lasts minutes, so this is what is left to see of most of them. */
    val recovered: Boolean get() = !ejected && ejections > 0

    companion object {
        const val MIN_SAMPLES = 10
        const val HIGH_FAILURE_PCT = 20.0
    }
}

/**
 * The server reports a row per group, channel and model, while the requests behind it are counted per channel and
 * model only. A channel serving two groups would be counted twice, so each model contributes its fullest row.
 */
fun ChannelHealthStatus.byChannel(): Map<Int, ChannelTraffic> =
    rows.groupBy { it.channel_id }.mapValues { (id, rows) ->
        val out = rows.filter { it.ejected }
        val perModel = rows.groupBy { it.model }.values.map { same -> same.maxBy { it.total } }
        ChannelTraffic(
            channelId = id,
            name = rows.first().channel_name,
            total = perModel.sumOf { it.total },
            failures = perModel.sumOf { it.failures },
            rateLimited = perModel.sumOf { it.rate_limited },
            ttftP90Ms = rows.filter { it.ttft_samples > 0 }.maxOfOrNull { it.ttft_p90_ms } ?: 0,
            ejected = out.isNotEmpty(),
            ejectedUntil = out.maxOfOrNull { it.ejected_until } ?: 0,
            reason = (out.firstOrNull { it.reason.isNotBlank() } ?: rows.filter { it.reason.isNotBlank() }.maxByOrNull { it.ejections })?.reason.orEmpty(),
            groups = rows.map { it.group }.distinct(),
            windowMinutes = rows.maxOfOrNull { rules[it.group]?.window_minutes ?: 0 } ?: 0,
            ejections = rows.maxOfOrNull { it.ejections } ?: 0,
        )
    }
