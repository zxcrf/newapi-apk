@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.pricing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.PricingGroup
import com.newapi.admin.data.model.PricingModel
import com.newapi.admin.ui.common.trimNumber
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.EmptyBox
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SearchField
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.listPadding
import com.newapi.admin.ui.theme.StatusColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class PricingUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val all: List<PricingModel> = emptyList(),
    /** Group ratios the signed-in account pays (per-user exclusive ratios applied by the server). */
    val groups: List<PricingGroup> = emptyList(),
    val keyword: String = "",
    val vendor: String = "",
) {
    val vendors: List<String> get() = all.map { it.owner_by }.filter { it.isNotBlank() }.distinct().sorted()
    val filtered: List<PricingModel>
        get() = all.filter { m ->
            (vendor.isBlank() || m.owner_by == vendor) &&
                (keyword.isBlank() || m.model_name.contains(keyword, ignoreCase = true) || m.tags.contains(keyword, ignoreCase = true))
        }
}

class PricingViewModel : ViewModel() {
    private val _state = MutableStateFlow(PricingUiState())
    val state: StateFlow<PricingUiState> = _state

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.all.isEmpty(), refreshing = it.all.isNotEmpty(), error = null) }
            when (val r = Graph.service.pricing()) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, refreshing = false, all = r.data.models.sortedBy { m -> m.model_name }, groups = r.data.groups) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, refreshing = false, error = if (it.all.isEmpty()) r.message else null) }.also { Graph.notify(r.message) }
            }
        }
    }

    fun setKeyword(v: String) = _state.update { it.copy(keyword = v) }
    fun setVendor(v: String) = _state.update { it.copy(vendor = v) }
}

@Composable
fun PricingScreen(onBack: () -> Unit, vm: PricingViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text("模型定价" + if (s.all.isNotEmpty()) " (${s.filtered.size}/${s.all.size})" else "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
                actions = { IconButton(onClick = vm::load) { Icon(Icons.Default.Refresh, contentDescription = "刷新") } },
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
                            if (s.groups.isNotEmpty()) {
                                Text("我的分组倍率", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 4.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                                    s.groups.forEach { g ->
                                        val base = g.baseRatio
                                        if (base != null) StatusChip("${g.name} ×${trimNumber(g.ratio)}（原 ×${trimNumber(base)}）", StatusColors.ok, StatusColors.okContainer)
                                        else StatusChip("${g.name} ×${trimNumber(g.ratio)}", StatusColors.neutral, StatusColors.neutralContainer)
                                    }
                                }
                            }
                            SearchField(s.keyword, vm::setKeyword, onSearch = {}, placeholder = "搜索模型名 / 标签")
                            if (s.vendors.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                ChipRow(options = listOf("" to "全部") + s.vendors.map { it to it }, selected = s.vendor, onSelect = vm::setVendor)
                            }
                        }
                    }
                    if (s.filtered.isEmpty()) item { EmptyBox("没有匹配的模型", Modifier.fillMaxWidth().padding(top = 60.dp)) }
                    items(s.filtered, key = { it.model_name }) { m ->
                        PricingCard(m)
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PricingCard(m: PricingModel) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Row {
                Text(m.model_name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (m.owner_by.isNotBlank()) InfoChip(m.owner_by)
                if (m.quota_type == 1) StatusChip("按次计费", StatusColors.warn, StatusColors.warnContainer) else StatusChip("按量计费", StatusColors.ok, StatusColors.okContainer)
                m.enable_groups.take(6).forEach { g -> StatusChip(g, StatusColors.neutral, StatusColors.neutralContainer) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (m.quota_type == 1) {
                    KeyValue("每次价格", Format.usd(m.model_price, 4), Modifier.weight(1f))
                } else {
                    // ratio 1 == $2 / 1M input tokens in new-api's pricing model.
                    KeyValue("输入 / 1M", Format.usd(m.model_ratio * 2, 3), Modifier.weight(1f))
                    KeyValue("输出 / 1M", Format.usd(m.model_ratio * 2 * m.completion_ratio, 3), Modifier.weight(1f))
                    KeyValue("倍率", String.format(Locale.US, "%.3g × %.2g", m.model_ratio, m.completion_ratio), Modifier.weight(1f))
                }
            }
            if (m.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(m.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
