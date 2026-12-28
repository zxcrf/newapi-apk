package com.newapi.admin.data.ops

import com.newapi.admin.data.Format

private val patterns = listOf<Pair<Regex, (List<String>) -> String>>(
    Regex("""(\d+) consecutive failures""") to { "连续失败 ${it[0]} 次" },
    Regex("""error rate (\d+)/(\d+)""") to { "失败 ${it[0]}/${it[1]}" },
    Regex("""ttft p90 (\d+)ms over (\d+) requests""") to { "首字 P90 ${Format.millis(it[0].toLong())}（${it[1]} 次请求）" },
    Regex("""probe ttft p90 (\d+)ms over (\d+) probes""") to { "探测首字 P90 ${Format.millis(it[0].toLong())}（${it[1]} 次探测）" },
)

/** Why health routing paused a channel. The server says so in English; wording it may add later is shown as it came. */
fun ejectReasonText(reason: String): String =
    patterns.firstNotNullOfOrNull { (pattern, say) -> pattern.matchEntire(reason.trim())?.let { say(it.groupValues.drop(1)) } } ?: reason.trim()
