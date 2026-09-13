@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.tokens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.ApiToken
import com.newapi.admin.data.model.Paged
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PagedViewModel
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.WarnChip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class TokensViewModel : PagedViewModel<ApiToken>(pageSize = 30) {
    private val service = Graph.service
    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword

    init { refresh() }

    override fun keyOf(item: ApiToken): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<ApiToken>> {
        val k = _keyword.value.trim()
        return if (k.isBlank()) service.tokens(page, pageSize) else service.searchTokens(k, page, pageSize)
    }

    fun setKeyword(v: String) { _keyword.value = v }
    fun search() = refresh()

    fun toggle(t: ApiToken) {
        val target = if (t.status == 1) 2 else 1
        viewModelScope.launch {
            when (val r = service.setTokenStatus(t.id, target)) {
                is ApiResult.Ok -> replaceItem({ it.id == t.id }) { it.copy(status = target) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun delete(t: ApiToken) {
        viewModelScope.launch {
            when (val r = service.deleteToken(t.id)) {
                is ApiResult.Ok -> { removeItem { it.id == t.id }; Graph.notify("已删除令牌 ${t.name}") }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun copyKey(t: ApiToken, onKey: (String) -> Unit) {
        viewModelScope.launch {
            when (val r = service.tokenKey(t.id)) {
                is ApiResult.Ok -> onKey(if (r.data.startsWith("sk-")) r.data else "sk-${r.data}")
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun create(name: String, unlimited: Boolean, quotaUsd: Double, expireDays: Int, group: String) {
        val now = System.currentTimeMillis() / 1000
        val body = buildJsonObject {
            put("name", name.trim())
            put("unlimited_quota", unlimited)
            put("remain_quota", if (unlimited) 0L else Format.usdToQuota(quotaUsd))
            put("expired_time", if (expireDays <= 0) -1L else now + expireDays * 86400L)
            put("group", group.trim())
        }
        viewModelScope.launch {
            when (val r = service.createToken(body)) {
                is ApiResult.Ok -> { Graph.notify("令牌已创建"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }
}

@Composable
fun TokensScreen(onBack: () -> Unit, vm: TokensViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val keyword by vm.keyword.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var deleteTarget by remember { mutableStateOf<ApiToken?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf<Pair<String, String>?>(null) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text("我的令牌" + if (state.total > 0) " (${state.total})" else "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, contentDescription = "新建令牌") } },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            emptyText = "还没有令牌",
            header = { item { SearchField(keyword, vm::setKeyword, vm::search, Modifier.padding(bottom = 8.dp), placeholder = "搜索令牌名称") } },
        ) {
            items(state.items, key = { it.id }) { t ->
                TokenCard(
                    t,
                    onToggle = { vm.toggle(t) },
                    onCopy = { vm.copyKey(t) { key -> clipboard.setText(AnnotatedString(key)); revealed = t.name to key; Graph.notify("已复制到剪贴板") } },
                    onDelete = { deleteTarget = t },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    deleteTarget?.let { t -> ConfirmDialog("删除令牌", "确定删除令牌「${t.name}」？使用它的客户端将立即失效。", onConfirm = { vm.delete(t); deleteTarget = null }, onDismiss = { deleteTarget = null }, confirmText = "删除", destructive = true) }
    revealed?.let { (name, key) ->
        AlertDialog(
            onDismissRequest = { revealed = null },
            title = { Text(name) },
            text = { Text(key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(key)); revealed = null }) { Text("复制并关闭") } },
        )
    }
    if (showCreate) CreateTokenDialog(onDismiss = { showCreate = false }) { n, u, q, d, g -> vm.create(n, u, q, d, g); showCreate = false }
}

@Composable
private fun TokenCard(t: ApiToken, onToggle: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.name.ifBlank { "未命名令牌" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when {
                            t.status == 1 && t.isExpired -> WarnChip("已过期")
                            t.status == 1 && t.isExhausted -> WarnChip("额度耗尽")
                            t.status == 1 -> OkChip("已启用")
                            else -> BadChip("已禁用")
                        }
                        if (t.group.isNotBlank()) com.newapi.admin.ui.common.InfoChip("分组 ${t.group}")
                        if (t.key.isNotBlank()) com.newapi.admin.ui.common.StatusChip(t.key.take(14) + "…", com.newapi.admin.ui.theme.StatusColors.neutral, com.newapi.admin.ui.theme.StatusColors.neutralContainer)
                    }
                }
                IconButton(onClick = onCopy) { Icon(Icons.Default.ContentCopy, contentDescription = "复制密钥") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (t.status == 1) "禁用" else "启用") }, onClick = { menu = false; onToggle() })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyValue("剩余", if (t.unlimited_quota) "无限" else Format.quota(t.remain_quota), Modifier.weight(1f))
                KeyValue("已用", Format.quota(t.used_quota), Modifier.weight(1f))
                KeyValue("过期", if (t.expired_time <= 0) "永不" else Format.date(t.expired_time), Modifier.weight(1f))
                KeyValue("最近使用", Format.relative(t.accessed_time), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CreateTokenDialog(onDismiss: () -> Unit, onConfirm: (String, Boolean, Double, Int, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var unlimited by remember { mutableStateOf(true) }
    var quota by remember { mutableStateOf("10") }
    var days by remember { mutableStateOf("0") }
    var group by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建令牌") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = unlimited, onCheckedChange = { unlimited = it })
                    Text("无限额度")
                }
                if (!unlimited) OutlinedTextField(quota, { quota = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("额度 (USD)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(days, { days = it.filter { c -> c.isDigit() } }, label = { Text("有效天数（0 = 永不过期）") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it }, label = { Text("分组（留空跟随用户）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(name, unlimited, quota.toDoubleOrNull() ?: 0.0, days.toIntOrNull() ?: 0, group) }, enabled = name.isNotBlank()) { Text("创建") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
