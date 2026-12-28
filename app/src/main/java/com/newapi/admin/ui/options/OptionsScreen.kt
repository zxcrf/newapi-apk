@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.options

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.MarginWarning
import com.newapi.admin.data.model.OptionItem
import com.newapi.admin.ui.common.MarginWarningsDialog
import com.newapi.admin.ui.common.EmptyBox
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.InputDialog
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.listPadding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An option another screen wants looked up when this one opens: the one an alert on the overview is about. */
object OptionsRequest {
    val keyword = MutableStateFlow<String?>(null)
}

data class OptionsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val all: List<OptionItem> = emptyList(),
    val keyword: String = "",
    /** A ratio save the server refused because it breaks a margin floor; confirmed with `force`. */
    val blocked: Pair<OptionItem, List<MarginWarning>>? = null,
    /** Warnings returned by a save that went through. */
    val warnings: List<MarginWarning>? = null,
) {
    val filtered: List<OptionItem>
        get() = all.filter { keyword.isBlank() || it.key.contains(keyword, ignoreCase = true) || it.value.contains(keyword, ignoreCase = true) }
}

class OptionsViewModel : ViewModel() {
    private val _state = MutableStateFlow(OptionsUiState())
    val state: StateFlow<OptionsUiState> = _state

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.all.isEmpty(), refreshing = it.all.isNotEmpty(), error = null) }
            when (val r = Graph.service.options()) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, refreshing = false, all = r.data.sortedBy { o -> o.key }) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, refreshing = false, error = if (it.all.isEmpty()) r.message else null) }.also { Graph.notify(r.message) }
            }
        }
    }

    fun setKeyword(v: String) = _state.update { it.copy(keyword = v) }

    fun save(key: String, value: String, force: Boolean = false) {
        viewModelScope.launch {
            when (val r = Graph.service.updateOption(key, value, force)) {
                is ApiResult.Ok -> {
                    _state.update { s -> s.copy(all = s.all.map { if (it.key == key) it.copy(value = value) else it }, warnings = r.data.ifEmpty { null }) }
                    Graph.notify("已保存 $key")
                }
                is ApiResult.Err -> {
                    if (r.code == "MARGIN_BELOW_FLOOR") {
                        _state.update { it.copy(blocked = OptionItem(key, value) to Graph.service.marginWarnings(r.root?.get("data"))) }
                    } else {
                        Graph.notify(r.message)
                    }
                }
            }
        }
    }

    fun dismissWarnings() = _state.update { it.copy(blocked = null, warnings = null) }
}

private val sensitiveHints = listOf("Secret", "Token", "Password", "Key", "SMTP")

@Composable
fun OptionsScreen(onBack: () -> Unit, vm: OptionsViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<OptionItem?>(null) }
    LaunchedEffect(Unit) {
        OptionsRequest.keyword.collect { key -> if (key != null) { OptionsRequest.keyword.value = null; vm.setKeyword(key) } }
    }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text("系统设置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
            )
        },
    ) { padding ->
        when {
            s.loading -> LoadingBox(Modifier.padding(padding))
            s.error != null -> ErrorBox(s.error ?: "", Modifier.padding(padding), onRetry = vm::load)
            else -> PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::load, modifier = Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(contentPadding = listPadding(24), modifier = Modifier.fillMaxSize()) {
                    item {
                        Column(Modifier.padding(bottom = 8.dp)) {
                            Text(
                                "这里是站点的原始配置项（仅超级管理员可用）。修改后立即生效，请谨慎操作；布尔项可直接切换开关。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp),
                            )
                            SearchField(s.keyword, vm::setKeyword, onSearch = {}, placeholder = "搜索配置键 / 值")
                        }
                    }
                    if (s.filtered.isEmpty()) item { EmptyBox("没有匹配的配置项", Modifier.fillMaxWidth().padding(top = 60.dp)) }
                    items(s.filtered, key = { it.key }) { o ->
                        OptionRow(o, onEdit = { editing = o }, onToggle = { v -> vm.save(o.key, if (v) "true" else "false") })
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
    s.blocked?.let { (o, w) ->
        MarginWarningsDialog(
            title = "保存 ${o.key} 会跌破利润底线",
            warnings = w,
            confirmText = "仍然保存",
            onConfirm = { vm.dismissWarnings(); vm.save(o.key, o.value, force = true) },
            onDismiss = vm::dismissWarnings,
        )
    }
    s.warnings?.let { w ->
        MarginWarningsDialog(title = "已保存，但有分组低于利润底线", warnings = w, confirmText = "知道了", onConfirm = vm::dismissWarnings, onDismiss = vm::dismissWarnings)
    }
    editing?.let { o ->
        InputDialog(
            title = o.key,
            initial = o.value,
            label = "值",
            singleLine = o.value.length < 60 && !o.value.contains('\n'),
            onConfirm = { v -> vm.save(o.key, v); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun OptionRow(o: OptionItem, onEdit: () -> Unit, onToggle: (Boolean) -> Unit) {
    val isBool = o.value == "true" || o.value == "false"
    val sensitive = sensitiveHints.any { o.key.contains(it, ignoreCase = true) } && !isBool
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(o.key, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (!isBool) {
                    Text(
                        if (sensitive && o.value.isNotBlank()) "••••••••" else o.value.ifBlank { "(空)" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isBool) Switch(checked = o.value == "true", onCheckedChange = onToggle)
        }
    }
}
