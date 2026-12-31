package com.newapi.admin.ui.logs

import com.newapi.admin.data.AppJson
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.LogEntry
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Values pulled from the log's `other` JSON that drive the timing / token / billing panels. */
internal class LogExtra(
    val frtMs: Double,
    /** The whole request in milliseconds; 0 on logs from before the server stored it, and on errors. */
    val useTimeMs: Double,
    val promptTokens: Long,
    /** Anthropic counts cached tokens apart from the prompt; everyone else includes them. */
    private val claude: Boolean,
    val cacheRead: Long,
    val cacheWrite5m: Long,
    val cacheWrite1h: Long,
    val cacheWriteRaw: Long,
    val modelRatio: Double,
    val completionRatio: Double,
    val groupRatio: Double,
    /** Fork: "user" = the user's exclusive ratio, "user_group" = the user group's special ratio. */
    val groupRatioSource: String,
    val cacheRatio: Double,
    val modelPrice: Double,
    val billingMode: String,
    val upstreamModel: String,
    val isMapped: Boolean,
    val streamEnd: String,
    val streamFailed: Boolean,
    private val streamEndReason: String,
) {
    val frtSeconds: Double get() = if (frtMs > 0) frtMs / 1000.0 else 0.0

    fun ratioSourceSuffix(): String = when (groupRatioSource) {
        "user" -> "（用户专属）"
        "user_group" -> "（用户分组特殊）"
        else -> ""
    }
    val cacheWrite: Long get() = if (cacheWrite5m > 0 || cacheWrite1h > 0) cacheWrite5m + cacheWrite1h else cacheWriteRaw

    // A prompt smaller than its cached part can only be one that leaves the cache out.
    private val cacheApart: Boolean get() = claude || cacheRead + cacheWrite > promptTokens
    val totalInput: Long get() = if (cacheApart) promptTokens + cacheRead + cacheWrite else promptTokens
    val uncachedInput: Long get() = totalInput - cacheRead - cacheWrite
    /** Share of the input that came from the cache, in percent; null when nothing did. */
    val cacheHit: Double? get() = if (cacheRead > 0) cacheRead * 100.0 / totalInput else null

    fun streamFailure(): String = when (streamEndReason) {
        "client_gone" -> "客户端断开"
        "timeout" -> "超时"
        else -> "流异常"
    }

    /** Price of one million tokens at the given effective ratio (ratio 1 == quota 1 per token). */
    fun pricePerM(ratio: Double): String = Format.quota((ratio * (if (groupRatio > 0) groupRatio else 1.0) * 1_000_000).toLong())

    fun billingSummary(): String {
        val parts = mutableListOf<String>()
        if (modelPrice > 0) parts += "按次 ${Format.usd(modelPrice, 4)}"
        else if (modelRatio > 0) parts += "${pricePerM(modelRatio)} / ${pricePerM(modelRatio * (if (completionRatio > 0) completionRatio else 1.0))} /M"
        if (billingMode.isNotBlank() && billingMode != "default") parts += billingMode
        if (groupRatio > 0 && (groupRatio != 1.0 || groupRatioSource.isNotBlank())) parts += "分组×${trimRatio(groupRatio)}" + ratioSourceSuffix()
        if (isMapped && upstreamModel.isNotBlank()) parts += "→ $upstreamModel"
        return parts.joinToString(" · ")
    }

    companion object {
        fun from(log: LogEntry): LogExtra {
            val o = try {
                AppJson.parseToJsonElement(log.other) as? JsonObject
            } catch (e: Exception) { null }
            fun d(k: String): Double = (o?.get(k) as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
            fun l(k: String): Long = d(k).toLong()
            fun str(k: String): String = (o?.get(k) as? JsonPrimitive)?.content ?: ""
            fun b(k: String): Boolean = (o?.get(k) as? JsonPrimitive)?.content == "true"
            val stream = o?.get("stream_status") as? JsonObject
            val streamEnd = listOfNotNull(
                (stream?.get("end_reason") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
                (stream?.get("end_error") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            return LogExtra(
                frtMs = d("frt"),
                useTimeMs = d("use_time_ms"),
                promptTokens = log.prompt_tokens,
                claude = b("claude"),
                cacheRead = l("cache_tokens"),
                cacheWrite5m = l("cache_creation_tokens_5m"),
                cacheWrite1h = l("cache_creation_tokens_1h"),
                cacheWriteRaw = l("cache_creation_tokens"),
                modelRatio = d("model_ratio"),
                completionRatio = d("completion_ratio"),
                groupRatio = d("group_ratio"),
                groupRatioSource = str("group_ratio_source"),
                cacheRatio = d("cache_ratio"),
                modelPrice = d("model_price"),
                billingMode = str("billing_mode"),
                upstreamModel = str("upstream_model_name"),
                isMapped = b("is_model_mapped"),
                streamEnd = streamEnd,
                streamFailed = (stream?.get("status") as? JsonPrimitive)?.content == "error",
                streamEndReason = (stream?.get("end_reason") as? JsonPrimitive)?.content.orEmpty(),
            )
        }
    }
}

internal fun trimRatio(v: Double): String = java.math.BigDecimal(v).round(java.math.MathContext(4)).stripTrailingZeros().toPlainString()
internal fun groupDigits(n: Long): String = String.format(java.util.Locale.US, "%,d", n)

private val otherLabels = mapOf(
    "model_ratio" to "模型倍率", "completion_ratio" to "补全倍率", "group_ratio" to "分组倍率", "model_price" to "模型单价",
    "cache_ratio" to "缓存倍率", "cache_tokens" to "缓存 tokens", "cache_creation_tokens" to "缓存写入 tokens", "frt" to "首字延迟 (ms)", "use_time_ms" to "总耗时 (ms)",
    "upstream_model_name" to "上游模型", "is_model_mapped" to "模型重定向", "reasoning_effort" to "推理强度", "billing_mode" to "计费模式",
    "request_path" to "请求路径", "text_input" to "文本输入", "text_output" to "文本输出", "image" to "图片", "audio" to "音频",
    "web_search" to "联网搜索", "user_group_ratio" to "用户分组倍率", "admin_info" to "管理信息", "stream_status" to "流状态",
    "login_method" to "登录方式", "user_agent" to "User-Agent", "op" to "操作", "audit_info" to "审计", "reason" to "原因",
    "group_ratio_source" to "倍率来源", "admin_info.estimate_skipped" to "跳过入口预估", "admin_info.local_count_tokens" to "本地计算 tokens",
    "action" to "动作", "route" to "接口", "status" to "HTTP 状态", "success" to "成功", "auth_method" to "认证方式",
)
internal fun otherLabel(key: String): String = otherLabels[key] ?: key

/** Flattens the `other` JSON blob into label/value pairs, expanding one level of nested objects. */
internal fun parseOther(other: String): List<Pair<String, String>> = try {
    val obj = AppJson.parseToJsonElement(other) as? JsonObject
    val out = mutableListOf<Pair<String, String>>()
    obj?.entries?.forEach { (k, v) ->
        when (v) {
            is JsonPrimitive -> out += k to v.content
            is JsonObject -> v.entries.forEach { (ck, cv) ->
                out += "$k.$ck" to (if (cv is JsonPrimitive) cv.content else cv.toString())
            }
            else -> out += k to v.toString()
        }
    }
    out
} catch (e: Exception) {
    if (other.isBlank()) emptyList() else listOf("raw" to other)
}
