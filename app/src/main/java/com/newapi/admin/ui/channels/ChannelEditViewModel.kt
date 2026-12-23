package com.newapi.admin.ui.channels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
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
    val keyRequires2fa: Boolean = false,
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
        }
    }

    fun edit(transform: (ChannelForm) -> ChannelForm) = _state.update { it.copy(form = transform(it.form)) }

    /** A new channel is named after its type until the user types a name of their own. */
    fun setType(type: Int) = edit { f ->
        val autoNamed = isNew && (f.name.isBlank() || f.name == ChannelTypes.name(f.type))
        f.copy(type = type, name = if (autoNamed) ChannelTypes.name(type) else f.name)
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

    fun setModels(models: List<String>) = edit { it.copy(models = models.joinToString(",")) }

    fun dismissUpstreamModels() = _state.update { it.copy(upstreamModels = null) }

    fun revealKey(code: String?) {
        viewModelScope.launch {
            var proof: String? = null
            if (!code.isNullOrBlank()) {
                when (val p = service.securityProof("channel.key.read", code)) {
                    is ApiResult.Ok -> proof = p.data
                    is ApiResult.Err -> { Graph.notify(p.message); return@launch }
                }
            }
            when (val r = service.channelKey(channelId, proof)) {
                is ApiResult.Ok -> _state.update { it.copy(revealedKey = r.data, keyRequires2fa = false) }
                is ApiResult.Err -> {
                    if (r.httpStatus == 401 || r.httpStatus == 403 || r.message.contains("验证") || r.message.contains("2FA") || r.message.contains("proof", ignoreCase = true)) {
                        _state.update { it.copy(keyRequires2fa = true) }
                    }
                    Graph.notify(r.message)
                }
            }
        }
    }

    fun dismissKeyPrompt() = _state.update { it.copy(keyRequires2fa = false) }

    fun save() {
        val f = _state.value.form
        if (f.name.isBlank()) return Graph.notify("请填写渠道名称")
        if (isNew && f.key.isBlank()) return Graph.notify("新建渠道必须填写密钥")
        if (f.models.isBlank()) return Graph.notify("请至少填写一个模型")
        val channel = f.toUpdateBody(isNew)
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
}

internal fun Channel.toForm() = ChannelForm(
    id = id, name = name, type = type, baseUrl = base_url.orEmpty(), key = "", models = models, groups = group,
    priority = (priority ?: 0).toString(), weight = (weight ?: 0).toString(), tag = tag.orEmpty(), testModel = test_model.orEmpty(),
    modelMapping = model_mapping.orEmpty(), statusCodeMapping = status_code_mapping.orEmpty(), paramOverride = param_override.orEmpty(),
    headerOverride = header_override.orEmpty(), setting = setting.orEmpty(), other = other.orEmpty(), openaiOrganization = openai_organization.orEmpty(),
    remark = remark.orEmpty(), autoBan = (auto_ban ?: 1) == 1, status = status,
)

/** Request body shared by creating, editing and the quick routing change in the list. */
internal fun ChannelForm.toUpdateBody(isNew: Boolean): JsonObject = buildJsonObject {
    if (!isNew) put("id", id)
    put("name", name.trim())
    put("type", type)
    put("base_url", baseUrl.trim())
    if (key.isNotBlank()) put("key", key.trim())
    put("models", models.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","))
    put("group", groups.split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("default") }.joinToString(","))
    put("priority", priority.trim().toLongOrNull() ?: 0L)
    put("weight", weight.trim().toIntOrNull() ?: 0)
    put("tag", tag.trim())
    put("test_model", testModel.trim())
    put("model_mapping", modelMapping.trim())
    put("status_code_mapping", statusCodeMapping.trim())
    put("param_override", paramOverride.trim())
    put("header_override", headerOverride.trim())
    put("setting", setting.trim())
    put("other", other.trim())
    put("openai_organization", openaiOrganization.trim())
    put("remark", remark.trim())
    put("auto_ban", if (autoBan) 1 else 0)
    // The update endpoint rejects any body that carries `status` ("Invalid parameters"); enabling or
    // disabling goes through the dedicated status endpoint instead. Creation accepts it.
    if (isNew) put("status", status)
}
