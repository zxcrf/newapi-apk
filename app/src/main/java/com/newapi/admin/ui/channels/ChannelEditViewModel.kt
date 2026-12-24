package com.newapi.admin.ui.channels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.AppJson
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.UpstreamRateDetail
import com.newapi.admin.ui.common.StepUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ChannelForm(
    val id: Int = 0,
    val name: String = "",
    val type: Int = 1,
    val baseUrl: String = "",
    val key: String = "",
    val models: String = "",
    val groups: String = "default",
    val priority: String = "0",
    val weight: String = "0",
    val tag: String = "",
    val testModel: String = "",
    val modelMapping: String = "",
    val statusCodeMapping: String = "",
    val paramOverride: String = "",
    val headerOverride: String = "",
    val setting: String = "",
    val other: String = "",
    val openaiOrganization: String = "",
    val remark: String = "",
    val autoBan: Boolean = true,
    val status: Int = ChannelStatus.ENABLED,
    val multiKeyMode: String? = null,
)

/** Fork profit control: what one unit of this channel's usage costs upstream. */
data class CostForm(
    val upstreamType: String = "other",
    val rateMode: String = "manual",
    val manualRatio: String = "",
    val rechargePrice: String = "",
    val modelPriceRatios: String = "",
)

data class ChannelEditUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null,
    val form: ChannelForm = ChannelForm(),
    val original: Channel? = null,
    val groups: List<String> = emptyList(),
    val knownModels: List<String> = emptyList(),
    val upstreamModels: List<String>? = null,
    val fetchingModels: Boolean = false,
    val revealedKey: String? = null,
    /** Null until loaded, or when the server has no profit control (pre-fork or no permission). */
    val cost: UpstreamRateDetail? = null,
    val costForm: CostForm = CostForm(),
    val costBusy: Boolean = false,
    val saved: Boolean = false,
)

class ChannelEditViewModel(private val channelId: Int) : ViewModel() {
    private val service = Graph.service
    private val _state = MutableStateFlow(ChannelEditUiState(loading = channelId != 0))
    val state: StateFlow<ChannelEditUiState> = _state
    val isNew: Boolean get() = channelId == 0

    init {
        viewModelScope.launch {
            service.groups().getOrNull()?.let { g -> _state.update { it.copy(groups = g) } }
        }
        viewModelScope.launch {
            service.knownModelNames().getOrNull()?.let { m -> _state.update { it.copy(knownModels = m) } }
        }
        if (channelId != 0) load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = service.channel(channelId)) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, original = r.data, form = r.data.toForm()) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
            }
            service.upstreamRate(channelId).getOrNull()?.let { applyCost(it) }
        }
    }

    private fun applyCost(detail: UpstreamRateDetail) {
        val c = detail.config
        _state.update {
            it.copy(
                cost = detail,
                costForm = CostForm(
                    upstreamType = c.upstream_type.ifBlank { detail.suggested_upstream_type.ifBlank { "other" } },
                    rateMode = c.rate_mode.ifBlank { "manual" },
                    manualRatio = if (c.manual_ratio > 0) trimNum(c.manual_ratio) else "",
                    rechargePrice = if (c.recharge_price_cny > 0) trimNum(c.recharge_price_cny) else "",
                    modelPriceRatios = c.model_price_ratios,
                ),
            )
        }
    }

    fun editCost(transform: (CostForm) -> CostForm) = _state.update { it.copy(costForm = transform(it.costForm)) }

    fun saveCost() {
        val f = _state.value.costForm
        val manual = f.manualRatio.trim().toDoubleOrNull() ?: 0.0
        if (f.rateMode == "manual" && manual <= 0) return Graph.notify("手动模式需要填写上游倍率")
        if (f.rateMode == "auto" && f.upstreamType != "sub2api") return Graph.notify("只有 sub2api 上游支持自动查询倍率")
        val body = buildJsonObject {
            put("upstream_type", f.upstreamType)
            put("rate_mode", f.rateMode)
            put("manual_ratio", manual)
            put("recharge_price_cny", f.rechargePrice.trim().toDoubleOrNull() ?: 0.0)
            put("model_price_ratios", f.modelPriceRatios.trim())
        }
        viewModelScope.launch {
            _state.update { it.copy(costBusy = true) }
            when (val r = service.saveUpstreamRate(channelId, body)) {
                is ApiResult.Ok -> { applyCost(r.data); Graph.notify("成本配置已保存") }
                is ApiResult.Err -> Graph.notify(r.message)
            }
            _state.update { it.copy(costBusy = false) }
        }
    }

    fun probeCost() {
        viewModelScope.launch {
            _state.update { it.copy(costBusy = true) }
            when (val r = service.probeUpstreamRate(channelId)) {
                is ApiResult.Ok -> { applyCost(r.data); Graph.notify("已查询上游倍率") }
                is ApiResult.Err -> Graph.notify(r.message)
            }
            _state.update { it.copy(costBusy = false) }
        }
    }

    /** Fork: `setting.max_concurrency` (0 / blank = unlimited) edited without touching the other setting keys. */
    fun setMaxConcurrency(value: String) {
        val current = _state.value.form.setting
        val obj = runCatching { AppJson.parseToJsonElement(current.ifBlank { "{}" }) as? JsonObject }.getOrNull()
            ?: return Graph.notify("「渠道额外设置」不是合法 JSON，请先在高级设置中修正")
        val limit = value.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0
        val next = obj.toMutableMap()
        if (limit > 0) next["max_concurrency"] = JsonPrimitive(limit.coerceAtMost(10000)) else next.remove("max_concurrency")
        edit { it.copy(setting = if (next.isEmpty() && current.isBlank()) "" else JsonObject(next).toString()) }
    }

    fun edit(transform: (ChannelForm) -> ChannelForm) = _state.update { it.copy(form = transform(it.form)) }

    fun setType(type: Int) = edit { f ->
        val defaultUrl = ChannelTypes.defaultBaseUrl[type]
        f.copy(type = type, baseUrl = if (f.baseUrl.isBlank() && defaultUrl != null && f.id == 0) "" else f.baseUrl)
    }

    fun fetchUpstreamModels() {
        val f = _state.value.form
        viewModelScope.launch {
            _state.update { it.copy(fetchingModels = true) }
            val r = if (f.id != 0 && f.key.isBlank()) service.fetchUpstreamModels(f.id)
            else service.fetchModelsForDraft(f.type, f.baseUrl.trim(), f.key.trim())
            when (r) {
                is ApiResult.Ok -> _state.update { it.copy(fetchingModels = false, upstreamModels = r.data.sorted()) }
                is ApiResult.Err -> { Graph.notify(r.message); _state.update { it.copy(fetchingModels = false) } }
            }
        }
    }

    fun addModels(models: List<String>) = edit { f ->
        val current = f.models.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        f.copy(models = (current + models.filter { it !in current }).joinToString(","))
    }

    fun clearModels() = edit { it.copy(models = "") }

    /** Root only. rc.41 binds the `channel.key.read` proof to this channel id; it works once, within a minute. */
    fun revealKey() {
        viewModelScope.launch {
            val context = buildJsonObject { put("channel_id", channelId) }
            when (val r = StepUp.run("channel.key.read", context, "查看渠道 #$channelId 的密钥") { proof -> service.channelKey(channelId, proof) }) {
                is ApiResult.Ok -> _state.update { it.copy(revealedKey = r.data) }
                is ApiResult.Err -> if (r.code != StepUp.CANCELLED) Graph.notify(r.message)
            }
        }
    }

    fun save() {
        val f = _state.value.form
        if (f.name.isBlank()) return Graph.notify("请填写渠道名称")
        if (isNew && f.key.isBlank()) return Graph.notify("新建渠道必须填写密钥")
        if (f.models.isBlank()) return Graph.notify("请至少填写一个模型")
        val channel = buildJsonObject {
            if (!isNew) put("id", f.id)
            put("name", f.name.trim())
            put("type", f.type)
            put("base_url", f.baseUrl.trim())
            if (f.key.isNotBlank()) put("key", f.key.trim())
            put("models", f.models.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","))
            put("group", f.groups.split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("default") }.joinToString(","))
            put("priority", f.priority.trim().toLongOrNull() ?: 0L)
            put("weight", f.weight.trim().toIntOrNull() ?: 0)
            put("tag", f.tag.trim())
            put("test_model", f.testModel.trim())
            put("model_mapping", f.modelMapping.trim())
            put("status_code_mapping", f.statusCodeMapping.trim())
            put("param_override", f.paramOverride.trim())
            put("header_override", f.headerOverride.trim())
            put("setting", f.setting.trim())
            put("other", f.other.trim())
            put("openai_organization", f.openaiOrganization.trim())
            put("remark", f.remark.trim())
            put("auto_ban", if (f.autoBan) 1 else 0)
            // The update endpoint rejects any body that carries `status` ("Invalid parameters"); enabling or
            // disabling goes through the dedicated status endpoint below instead. Creation accepts it.
            if (isNew) put("status", f.status)
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val r = if (isNew) {
                val multi = f.key.contains('\n')
                service.createChannel(channel, mode = if (multi) "batch" else "single")
            } else service.updateChannel(channel)
            when (r) {
                is ApiResult.Ok -> {
                    val original = _state.value.original
                    if (!isNew && original != null && original.status != f.status) {
                        when (val sr = service.updateChannelStatus(f.id, f.status)) {
                            is ApiResult.Ok -> {}
                            is ApiResult.Err -> Graph.notify("渠道已保存，但状态切换失败：${sr.message}")
                        }
                    }
                    Graph.notify(if (isNew) "渠道已创建" else "渠道已保存")
                    _state.update { it.copy(saving = false, saved = true) }
                }
                is ApiResult.Err -> { Graph.notify(r.message); _state.update { it.copy(saving = false) } }
            }
        }
    }

    private fun trimNum(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    private fun Channel.toForm() = ChannelForm(
        id = id, name = name, type = type, baseUrl = base_url.orEmpty(), key = "", models = models, groups = group,
        priority = (priority ?: 0).toString(), weight = (weight ?: 0).toString(), tag = tag.orEmpty(), testModel = test_model.orEmpty(),
        modelMapping = model_mapping.orEmpty(), statusCodeMapping = status_code_mapping.orEmpty(), paramOverride = param_override.orEmpty(),
        headerOverride = header_override.orEmpty(), setting = setting.orEmpty(), other = other.orEmpty(), openaiOrganization = openai_organization.orEmpty(),
        remark = remark.orEmpty(), autoBan = (auto_ban ?: 1) == 1, status = status,
    )
}
