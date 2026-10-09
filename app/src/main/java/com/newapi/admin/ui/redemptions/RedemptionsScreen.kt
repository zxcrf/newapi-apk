@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.redemptions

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.Redemption
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.PagedList
import com.newapi.admin.ui.common.PagedViewModel
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.WarnChip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class RedemptionsViewModel : PagedViewModel<Redemption>(pageSize = 30) {
    private val service = Graph.service
    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword
    private val _generated = MutableStateFlow<List<String>>(emptyList())
    val generated: StateFlow<List<String>> = _generated

    init { refresh() }

    override fun keyOf(item: Redemption): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<Redemption>> {
        val k = _keyword.value.trim()
        return if (k.isBlank()) service.redemptions(page, pageSize) else service.searchRedemptions(k, page, pageSize)
    }

    fun setKeyword(v: String) { _keyword.value = v }
    fun search() = refresh()
    fun clearGenerated() { _generated.value = emptyList() }

    fun create(name: String, quotaUsd: Double, count: Int, expireDays: Int) {
        val expired = if (expireDays <= 0) 0L else System.currentTimeMillis() / 1000 + expireDays * 86400L
        viewModelScope.launch {
            when (val r = service.createRedemptions(name.trim(), Format.usdToQuota(quotaUsd), count, expired)) {
                is ApiResult.Ok -> { _generated.value = r.data; Graph.notify("已生成 ${r.data.size} 个兑换码"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun toggle(r: Redemption) {
        val target = if (r.status == 1) 2 else 1
        viewModelScope.launch {
            when (val res = service.setRedemptionStatus(r.id, target)) {
                is ApiResult.Ok -> replaceItem({ it.id == r.id }) { it.copy(status = target) }
                // rc.41 re-validates the stored quota on every update, so zero-quota codes can no longer be toggled.
                is ApiResult.Err -> Graph.notify(if (r.quota <= 0) "额度为 0 的旧兑换码无法启停（服务器要求额度 > 0），请删除后重新生成" else res.message)
            }
        }
    }

    fun delete(r: Redemption) {
        viewModelScope.launch {
            when (val res = service.deleteRedemption(r.id)) {
                is ApiResult.Ok -> { removeItem { it.id == r.id }; Graph.notify("已删除") }
                is ApiResult.Err -> Graph.notify(res.message)
            }
        }
    }

    fun deleteInvalid() {
        viewModelScope.launch {
            when (val res = service.deleteInvalidRedemptions()) {
                is ApiResult.Ok -> { Graph.notify("已清理 ${res.data} 个失效兑换码"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(res.message)
            }
        }
    }
}

@Composable
fun RedemptionsScreen(onBack: () -> Unit, vm: RedemptionsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val keyword by vm.keyword.collectAsStateWithLifecycle()
    val generated by vm.generated.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Redemption?>(null) }
    var confirmClean by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text("兑换码" + if (state.total > 0) " (${state.total})" else "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "更多") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("清理已用/过期兑换码") }, onClick = { menu = false; confirmClean = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, contentDescription = "生成兑换码") } },
    ) { padding ->
        PagedList(
            state = state,
            onRefresh = { vm.refresh(silent = true) },
            onLoadMore = vm::loadMore,
            modifier = Modifier.padding(padding),
            emptyText = "还没有兑换码",
            header = { item { SearchField(keyword, vm::setKeyword, vm::search, Modifier.padding(bottom = 8.dp), placeholder = "搜索名称") } },
        ) {
            items(state.items, key = { it.id }) { r ->
                RedemptionCard(r, onCopy = { clipboard.setText(AnnotatedString(r.key)); Graph.notify("已复制兑换码") }, onToggle = { vm.toggle(r) }, onDelete = { deleteTarget = r })
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showCreate) CreateDialog(onDismiss = { showCreate = false }) { n, q, c, d -> vm.create(n, q, c, d); showCreate = false }
    deleteTarget?.let { r -> ConfirmDialog("删除兑换码", "确定删除「${r.name}」？", onConfirm = { vm.delete(r); deleteTarget = null }, onDismiss = { deleteTarget = null }, confirmText = "删除", destructive = true) }
    if (confirmClean) ConfirmDialog("清理失效兑换码", "将删除所有已使用、已禁用或已过期的兑换码。", onConfirm = { vm.deleteInvalid(); confirmClean = false }, onDismiss = { confirmClean = false }, confirmText = "清理", destructive = true)
    if (generated.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = vm::clearGenerated,
            title = { Text("已生成 ${generated.size} 个兑换码") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    generated.forEach { k -> Text(k, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { Button(onClick = { clipboard.setText(AnnotatedString(generated.joinToString("\n"))); Graph.notify("已复制全部兑换码"); vm.clearGenerated() }) { Text("复制全部") } },
            dismissButton = { TextButton(onClick = vm::clearGenerated) { Text("关闭") } },
        )
    }
}

@Composable
private fun RedemptionCard(r: Redemption, onCopy: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.name.ifBlank { "#${r.id}" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when (r.status) {
                            1 -> if (r.statusLabel == "已过期") WarnChip("已过期") else OkChip("未使用")
                            3 -> InfoChip("已使用")
                            else -> BadChip(r.statusLabel)
                        }
                        Text(r.key.take(8) + "…", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (r.status == 1) IconButton(onClick = onCopy) { Icon(Icons.Default.ContentCopy, contentDescription = "复制") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (r.status != 3) DropdownMenuItem(text = { Text(if (r.status == 1) "禁用" else "启用") }, onClick = { menu = false; onToggle() })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyValue("额度", Format.quota(r.quota), Modifier.weight(1f))
                KeyValue("创建", Format.date(r.created_time), Modifier.weight(1f))
                KeyValue("过期", if (r.expired_time <= 0) "永不" else Format.date(r.expired_time), Modifier.weight(1f))
                KeyValue("使用", if (r.redeemed_time > 0) "${Format.date(r.redeemed_time)} · 用户#${r.used_user_id}" else "—", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CreateDialog(onDismiss: () -> Unit, onConfirm: (String, Double, Int, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var quota by remember { mutableStateOf("10") }
    var count by remember { mutableStateOf("1") }
    var days by remember { mutableStateOf("0") }
    val q = quota.toDoubleOrNull()
    val c = count.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("生成兑换码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("名称（≤20 字）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(quota, { quota = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("每个额度 (USD)") }, supportingText = { Text("必须大于 0") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(count, { count = it.filter { ch -> ch.isDigit() } }, label = { Text("数量 (1-100)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(days, { days = it.filter { ch -> ch.isDigit() } }, label = { Text("有效天数（0 = 永不过期）") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(name, q ?: 0.0, c ?: 1, days.toIntOrNull() ?: 0) }, enabled = name.isNotBlank() && q != null && Format.usdToQuota(q) > 0 && c != null && c in 1..100) { Text("生成") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
