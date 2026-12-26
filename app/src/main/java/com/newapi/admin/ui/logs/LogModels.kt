package com.newapi.admin.ui.logs

import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.model.FlowUsage
import com.newapi.admin.data.model.LogType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** What the model picker offers for one set of conditions, and where that list comes from. */
data class ModelChoices(val models: List<String> = emptyList(), val note: String = "", val failed: Boolean = false)

/**
 * Finds the models worth filtering by. The server has no "distinct models" query, so with conditions set the names
 * come from the matching log rows while those are few, and otherwise from the hourly usage plus the newest rows.
 */
class LogModels(private val service: NewApiService) {

    /** Models the enabled channels of this site serve, which is what the model square is built from too. */
    suspend fun supplied(): ModelChoices {
        val models = service.enabledModelNames().getOrNull()
            ?: service.pricing().getOrNull()?.models?.map { it.model_name }?.filter { it.isNotBlank() }?.distinct()?.sorted()
            ?: return FAILED
        return ModelChoices(models, "本站启用中的渠道所供应的模型")
    }

    /** Models that occur in the logs matching [query]; its own model condition is ignored. Most used first. */
    suspend fun matching(query: NewApiService.LogQuery): ModelChoices = coroutineScope {
        val q = query.copy(modelName = "")
        val first = service.logs(q, 1, PAGE).getOrNull() ?: return@coroutineScope FAILED
        val counts = HashMap<String, Long>()
        fun add(model: String, count: Long) { if (model.isNotBlank()) counts[model] = (counts[model] ?: 0) + count }

        // Too many rows to read: the usage totals cover every successful request, the newest errors are added to them.
        val usage = if (first.total > PAGE * PAGES) usage(q) else null
        var complete = true
        if (usage != null) {
            usage.forEach { add(it.model_name, it.count.coerceAtLeast(1)) }
            // Totals reach the server's database with a few minutes delay, so the newest rows may know more models.
            first.items.forEach { if (it.model_name !in counts) add(it.model_name, 1) }
            if (q.type == LogType.ALL) {
                service.logs(q.copy(type = LogType.ERROR), 1, PAGE).getOrNull()?.items?.forEach { if (it.model_name !in counts) add(it.model_name, 1) }
            }
        } else {
            val last = ((first.total + PAGE - 1) / PAGE).coerceIn(1, PAGES)
            val rest = (2..last).map { page -> async { service.logs(q, page, PAGE).getOrNull() } }.awaitAll()
            (first.items + rest.flatMap { it?.items.orEmpty() }).forEach { add(it.model_name, 1) }
            complete = first.total <= PAGE * PAGES && rest.none { it == null }
        }
        ModelChoices(
            counts.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key }).map { it.key },
            if (complete) "当前筛选条件下出现过的模型" else "日志太多，只统计了最新 ${PAGE * PAGES} 条；没列出的可以直接输入",
        )
    }

    /** Null when the usage totals cannot answer [q]: other log types, a single request, name patterns, or no such data. */
    private suspend fun usage(q: NewApiService.LogQuery): List<FlowUsage>? {
        if (q.type != LogType.ALL && q.type != LogType.CONSUME) return null
        if (q.requestId.isNotBlank() || '%' in q.username) return null
        val end = if (q.endTimestamp > 0) q.endTimestamp else System.currentTimeMillis() / 1000 + 60
        // Rows are stamped with the start of their hour.
        val start = (q.startTimestamp - q.startTimestamp % 3600).coerceAtLeast(1)
        val rows = (service.flowUsage(start, end, q.username) as? ApiResult.Ok)?.data ?: return null
        return rows.matching(q).ifEmpty { null }
    }

    private companion object {
        const val PAGE = 100
        const val PAGES = 5
        val FAILED = ModelChoices(note = "模型列表加载失败，可以直接输入模型名称", failed = true)
    }
}

/** The user condition is already applied by the server. Only the root account gets to see token names. */
internal fun List<FlowUsage>.matching(q: NewApiService.LogQuery): List<FlowUsage> = filter {
    (q.channel == 0 || it.channel_id == q.channel) &&
        (q.group.isBlank() || it.use_group == q.group) &&
        (q.tokenName.isBlank() || it.token_name == q.tokenName)
}
