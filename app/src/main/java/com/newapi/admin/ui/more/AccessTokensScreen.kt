@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.model.AccessTokenCatalog
import com.newapi.admin.data.model.AccessTokenItem
import com.newapi.admin.data.model.LegacyAccessToken
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.CompactTopBar
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.StepUp
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.listPadding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Scopes this app needs for every screen; preselected when the catalog offers them. */
val APP_TOKEN_SCOPES = listOf(
    "profile:read", "usage:read",
    "channel:read", "channel:operate", "channel:write", "channel:sensitive_write", "channel:secret_view",
    "group:read", "log:read", "audit:read",
    "user:read", "user:write",
    "api_key:read", "api_key:write", "api_key:reveal",
    "redemption:read", "redemption:write",
    "option:read", "option:write",
    "ops:read",
)

private val resourceLabels = mapOf(
    "profile" to "个人资料", "api_key" to "API Key", "usage" to "我的用量", "wallet" to "钱包", "account_security" to "账号安全",
    "user" to "用户", "billing" to "充值与订阅", "model" to "模型", "deployment" to "部署", "log" to "日志", "redemption" to "兑换码",
    "group" to "分组", "option" to "系统设置", "plugin" to "任务插件", "ops" to "运维", "channel" to "渠道", "audit" to "审计日志",
    "task_plugin" to "任务插件绑定",
)

private val actionLabels = mapOf(
    "read" to "查看", "write" to "编辑", "reveal" to "查看完整 Key", "operate" to "操作", "sensitive_write" to "敏感编辑",
    "secret_view" to "查看密钥", "bind" to "绑定",
)

private val groupLabels = mapOf("personal" to "个人", "admin" to "管理", "system" to "系统")

fun scopeLabel(scope: String): String {
    val (res, act) = scope.split(':', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    return "${resourceLabels[res] ?: res}·${actionLabels[act] ?: act}"
}

data class AccessTokensUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val items: List<AccessTokenItem> = emptyList(),
    val legacy: LegacyAccessToken? = null,
    val catalog: AccessTokenCatalog? = null,
    val created: String? = null,
)

class AccessTokensViewModel : ViewModel() {
    private val service = Graph.service
    private val _state = MutableStateFlow(AccessTokensUiState())
    val state: StateFlow<AccessTokensUiState> = _state
    val sessionMode: Boolean get() = Graph.store.current.mode == AuthMode.SESSION

    init { if (sessionMode) load() else _state.update { it.copy(loading = false) } }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.items.isEmpty() && it.legacy == null, refreshing = true, error = null) }
            when (val r = service.accessTokens()) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, refreshing = false, items = r.data.items, legacy = r.data.legacy) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, refreshing = false, error = r.message) }
            }
            if (_state.value.catalog == null) service.accessTokenCatalog().getOrNull()?.let { c -> _state.update { it.copy(catalog = c) } }
        }
    }

    fun create(name: String, scopes: List<String>, expiresAt: Long, onDone: () -> Unit) {
        val sorted = scopes.distinct().sorted()
        viewModelScope.launch {
            val context = buildJsonObject {
                put("scopes", JsonArray(sorted.map { JsonPrimitive(it) }))
                put("expires_at", expiresAt)
            }
            when (val r = StepUp.run("access_token.generate", context, "生成访问令牌") { proof -> service.createAccessToken(name.trim(), sorted, expiresAt, proof) }) {
                is ApiResult.Ok -> { _state.update { it.copy(created = r.data.token) }; onDone(); load() }
                is ApiResult.Err -> if (r.code != StepUp.CANCELLED) Graph.notify(r.message)
            }
        }
    }

    fun revoke(item: AccessTokenItem) {
        viewModelScope.launch {
            val context = buildJsonObject { put("token_id", item.id) }
            when (val r = StepUp.run("access_token.revoke", context, "吊销令牌 ${item.name}") { proof -> service.revokeAccessToken(item.id, proof) }) {
                is ApiResult.Ok -> { Graph.notify("已吊销 ${item.name}"); load() }
                is ApiResult.Err -> if (r.code != StepUp.CANCELLED) Graph.notify(r.message)
            }
        }
    }

    fun revokeLegacy() {
        viewModelScope.launch {
            val context = buildJsonObject { put("legacy", true) }
            when (val r = StepUp.run("access_token.revoke", context, "吊销旧版访问令牌") { proof -> service.revokeLegacyAccessToken(proof) }) {
                is ApiResult.Ok -> { Graph.notify("已吊销旧版令牌"); load() }
                is ApiResult.Err -> if (r.code != StepUp.CANCELLED) Graph.notify(r.message)
            }
        }
    }

    fun clearCreated() = _state.update { it.copy(created = null) }
}

/**
 * Scoped access tokens (`nap_…`, rc.41). They replace the single personal token that `GET /api/user/token`
 * used to rotate; that route no longer exists. Only a password / OAuth session may list or create them.
 */
@Composable
fun AccessTokensScreen(onBack: () -> Unit, vm: AccessTokensViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var showCreate by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<AccessTokenItem?>(null) }
    var revokeLegacy by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CompactTopBar(
                title = { Text("访问令牌") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
            )
        },
        floatingActionButton = {
            if (vm.sessionMode && s.catalog != null) FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, contentDescription = "生成令牌") }
        },
    ) { padding ->
        when {
            !vm.sessionMode -> ErrorBox("管理访问令牌需要用账号密码或 GitHub 登录本应用；用访问令牌登录时服务器不允许此操作。", Modifier.padding(padding))
            s.loading -> LoadingBox(Modifier.padding(padding))
            s.error != null && s.items.isEmpty() -> ErrorBox(s.error ?: "", Modifier.padding(padding), onRetry = vm::load)
            else -> PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::load, modifier = Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        Text(
                            "令牌以 nap_ 开头，按权限范围（scope）授权，可设置有效期，最多 ${s.catalog?.max_tokens ?: 20} 个。" +
                                "生成、修改权限和吊销都需要安全验证。用于本应用登录时，请勾选「推荐」中的权限。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    s.legacy?.let { legacy ->
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("旧版访问令牌 ${legacy.token_hint}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "将于 ${Format.time(legacy.retire_at)} 停用；不受权限范围限制，也不能做安全验证。最近使用 ${Format.relative(legacy.last_used_at)}" +
                                            if (legacy.last_used_ip.isNotBlank()) "（${legacy.last_used_ip}）" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    OutlinedButton(onClick = { revokeLegacy = true }) { Text("立即吊销") }
                                }
                            }
                        }
                    }
                    if (s.items.isEmpty()) item { Text("还没有新版访问令牌", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 24.dp)) }
                    items(s.items, key = { it.id }) { t -> TokenCard(t, onRevoke = { revokeTarget = t }) }
                }
            }
        }
    }

    if (showCreate) s.catalog?.let { catalog ->
        CreateTokenDialog(catalog, onDismiss = { showCreate = false }) { name, scopes, expiresAt -> vm.create(name, scopes, expiresAt) { showCreate = false } }
    }
    revokeTarget?.let { t ->
        ConfirmDialog("吊销令牌", "确定吊销「${t.name}」？使用它的脚本和设备会立即失效。", onConfirm = { revokeTarget = null; vm.revoke(t) }, onDismiss = { revokeTarget = null }, confirmText = "吊销", destructive = true)
    }
    if (revokeLegacy) {
        ConfirmDialog("吊销旧版令牌", "确定吊销旧版访问令牌？仍在使用它的设备会立即失效。", onConfirm = { revokeLegacy = false; vm.revokeLegacy() }, onDismiss = { revokeLegacy = false }, confirmText = "吊销", destructive = true)
    }
    s.created?.let { token ->
        AlertDialog(
            onDismissRequest = vm::clearCreated,
            title = { Text("访问令牌已生成") },
            text = {
                Column {
                    Text("请立即保存，关闭后无法再次查看。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Text(token, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { Button(onClick = { clipboard.setText(AnnotatedString(token)); Graph.notify("已复制"); vm.clearCreated() }) { Text("复制并关闭") } },
            dismissButton = { TextButton(onClick = vm::clearCreated) { Text("关闭") } },
        )
    }
}

@Composable
private fun TokenCard(t: AccessTokenItem, onRevoke: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                when {
                    t.isExpired -> BadChip("已过期")
                    t.expires_at == 0L -> InfoChip("永不过期")
                    else -> WarnChip("${Format.date(t.expires_at)} 到期")
                }
            }
            Text(
                "nap_…${t.token_hint} · 创建于 ${Format.date(t.created_at)} · 最近使用 ${Format.relative(t.last_used_at)}" + if (t.last_used_ip.isNotBlank()) "（${t.last_used_ip}）" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val missing = APP_TOKEN_SCOPES.filter { it !in t.scopes }
            Text(
                t.scopes.joinToString("  ") { scopeLabel(it) },
                style = MaterialTheme.typography.bodySmall,
            )
            if (missing.isNotEmpty() && t.scopes.isNotEmpty()) {
                Text("用于本应用时缺少：${missing.joinToString("、") { scopeLabel(it) }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onRevoke) { Text("吊销", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun CreateTokenDialog(catalog: AccessTokenCatalog, onDismiss: () -> Unit, onConfirm: (String, List<String>, Long) -> Unit) {
    val grantable = remember(catalog) { catalog.groups.flatMap { g -> g.resources.flatMap { r -> r.actions.map { "${r.resource}:${it.action}" } } } }
    val recommended = remember(grantable) { APP_TOKEN_SCOPES.filter { it in grantable } }
    var name by remember { mutableStateOf("Android 管理端") }
    var days by remember { mutableStateOf(catalog.default_expiry_days.takeIf { it > 0 } ?: 90) }
    var selected by remember { mutableStateOf(recommended.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("生成访问令牌") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(64) }, label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SectionTitle("有效期")
                ChipRow(options = listOf(30 to "30 天", 90 to "90 天", 365 to "1 年", 0 to "永不过期"), selected = days, onSelect = { days = it })
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    SectionTitle("权限（已选 ${selected.size}）", Modifier.weight(1f))
                    TextButton(onClick = { selected = recommended.toSet() }) { Text("推荐") }
                    TextButton(onClick = { selected = grantable.toSet() }) { Text("全选") }
                }
                catalog.groups.forEach { g ->
                    Text(groupLabels[g.group] ?: g.group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    g.resources.forEach { r ->
                        Text(resourceLabels[r.resource] ?: r.label_key.ifBlank { r.resource }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            r.actions.forEach { a ->
                                val scope = "${r.resource}:${a.action}"
                                FilterChip(
                                    selected = scope in selected,
                                    onClick = { selected = if (scope in selected) selected - scope else selected + scope },
                                    label = { Text(actionLabels[a.action] ?: a.label_key.ifBlank { a.action }) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val expiresAt = if (days == 0) 0L else System.currentTimeMillis() / 1000 + days * 86400L
                    onConfirm(name, selected.toList(), expiresAt)
                },
                enabled = name.isNotBlank() && selected.isNotEmpty(),
            ) { Text("生成") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
