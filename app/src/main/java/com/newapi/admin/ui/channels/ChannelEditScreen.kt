@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.channels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.Graph
import com.newapi.admin.data.ChannelTypes
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.ui.common.DropdownField
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.LoadingBox
import com.newapi.admin.ui.common.SectionTitle

@Composable
fun ChannelEditScreen(channelId: Int, onBack: () -> Unit) {
    val vm: ChannelEditViewModel = viewModel(
        key = "channel_edit_$channelId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ChannelEditViewModel(channelId) as T
        },
    )
    val s by vm.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var showAdvanced by remember { mutableStateOf(false) }
    var twoFaCode by remember { mutableStateOf("") }

    LaunchedEffect(s.saved) { if (s.saved) onBack() }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CompactTopBar(
                scrollBehavior = scrollBehavior,
                title = { Text(if (vm.isNew) "新建渠道" else "编辑渠道 #$channelId") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
                actions = {
                    Button(onClick = vm::save, enabled = !s.saving && !s.loading, modifier = Modifier.padding(end = 8.dp)) {
                        if (s.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("保存")
                    }
                },
            )
        },
    ) { padding ->
        when {
            s.loading -> LoadingBox(Modifier.padding(padding))
            s.error != null -> ErrorBox(s.error ?: "", Modifier.padding(padding), onRetry = vm::load)
            else -> {
                val f = s.form
                Column(
                    Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionTitle("基本信息")
                    val typeOptions = (ChannelTypes.popular + ChannelTypes.names.keys.filter { it !in ChannelTypes.popular }).map { it to ChannelTypes.name(it) }
                    DropdownField(label = "渠道类型", value = f.type, options = typeOptions, onSelect = vm::setType)
                    OutlinedTextField(f.name, { v -> vm.edit { it.copy(name = v) } }, label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        f.baseUrl, { v -> vm.edit { it.copy(baseUrl = v) } },
                        label = { Text("代理地址 (Base URL)") },
                        placeholder = { Text(ChannelTypes.defaultBaseUrl[f.type] ?: "留空使用官方地址") },
                        singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        f.key, { v -> vm.edit { it.copy(key = v) } },
                        label = { Text(if (vm.isNew) "密钥（多行 = 批量创建）" else "密钥（留空保持不变）") },
                        minLines = 1, maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                    if (!vm.isNew) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { vm.revealKey(null) }) { Text("查看当前密钥") }
                            Spacer(Modifier.width(8.dp))
                            s.revealedKey?.let { k ->
                                Text(k, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(onClick = { clipboard.setText(AnnotatedString(k)); Graph.notify("已复制密钥") }) { Icon(Icons.Default.ContentCopy, contentDescription = "复制") }
                            }
                        }
                    }
                    if (f.type == 1) {
                        OutlinedTextField(f.openaiOrganization, { v -> vm.edit { it.copy(openaiOrganization = v) } }, label = { Text("组织 ID（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }

                    SectionTitle("模型")
                    OutlinedTextField(
                        f.models, { v -> vm.edit { it.copy(models = v) } },
                        label = { Text("模型列表（逗号分隔）") }, minLines = 2, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("${f.models.split(',').count { it.isNotBlank() }} 个模型") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::fetchUpstreamModels, enabled = !s.fetchingModels) {
                            if (s.fetchingModels) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("获取上游模型")
                        }
                        TextButton(onClick = vm::clearModels) { Text("清空") }
                    }
                    s.upstreamModels?.let { list ->
                        val current = f.models.split(',').map { it.trim() }.toSet()
                        Text("上游返回 ${list.size} 个模型，点击添加：", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.addModels(list) }) { Text("全部添加") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            list.forEach { m ->
                                FilterChip(selected = m in current, onClick = { if (m !in current) vm.addModels(listOf(m)) }, label = { Text(m) })
                            }
                        }
                    }
                    OutlinedTextField(f.testModel, { v -> vm.edit { it.copy(testModel = v) } }, label = { Text("默认测试模型（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    SectionTitle("路由")
                    OutlinedTextField(f.groups, { v -> vm.edit { it.copy(groups = v) } }, label = { Text("分组（逗号分隔）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (s.groups.isNotEmpty()) {
                        val current = f.groups.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.groups.forEach { g ->
                                FilterChip(
                                    selected = g in current,
                                    onClick = { vm.edit { it.copy(groups = (if (g in current) current - g else current + g).joinToString(",")) } },
                                    label = { Text(g) },
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(f.priority, { v -> vm.edit { it.copy(priority = v.filter { c -> c.isDigit() || c == '-' }) } }, label = { Text("优先级") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(f.weight, { v -> vm.edit { it.copy(weight = v.filter { c -> c.isDigit() }) } }, label = { Text("权重") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(f.tag, { v -> vm.edit { it.copy(tag = v) } }, label = { Text("标签（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("自动禁用", style = MaterialTheme.typography.bodyMedium)
                            Text("上游持续出错时自动禁用该渠道", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = f.autoBan, onCheckedChange = { v -> vm.edit { it.copy(autoBan = v) } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("启用", style = MaterialTheme.typography.bodyMedium)
                            Text(ChannelStatus.label(f.status), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = f.status == ChannelStatus.ENABLED, onCheckedChange = { v -> vm.edit { it.copy(status = if (v) ChannelStatus.ENABLED else ChannelStatus.MANUAL_DISABLED) } })
                    }
                    OutlinedTextField(f.remark, { v -> vm.edit { it.copy(remark = v) } }, label = { Text("备注") }, minLines = 1, maxLines = 3, modifier = Modifier.fillMaxWidth())

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        SectionTitle("高级设置", Modifier.weight(1f))
                        IconButton(onClick = { showAdvanced = !showAdvanced }) { Icon(if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null) }
                    }
                    if (showAdvanced) {
                        JsonField("模型重定向 (model_mapping)", f.modelMapping) { v -> vm.edit { it.copy(modelMapping = v) } }
                        JsonField("状态码复写 (status_code_mapping)", f.statusCodeMapping) { v -> vm.edit { it.copy(statusCodeMapping = v) } }
                        JsonField("参数覆盖 (param_override)", f.paramOverride) { v -> vm.edit { it.copy(paramOverride = v) } }
                        JsonField("请求头覆盖 (header_override)", f.headerOverride) { v -> vm.edit { it.copy(headerOverride = v) } }
                        JsonField("渠道额外设置 (setting)", f.setting) { v -> vm.edit { it.copy(setting = v) } }
                        JsonField("其他 (other，如 Azure 版本 / Vertex 区域)", f.other) { v -> vm.edit { it.copy(other = v) } }
                    }

                    s.original?.let { c ->
                        SectionTitle("状态")
                        Text(
                            "创建于 ${Format.time(c.created_time)} · 最近测试 ${Format.relative(c.test_time)} (${Format.millis(c.response_time)})\n" +
                                "余额 ${Format.usd(c.balance)}（${Format.relative(c.balance_updated_time)}） · 已用 ${Format.quota(c.used_quota)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (s.keyRequires2fa) {
        AlertDialog(
            onDismissRequest = vm::dismissKeyPrompt,
            title = { Text("需要两步验证") },
            text = {
                Column {
                    Text("查看渠道密钥需要输入账号的 2FA 动态码（站点安全策略）。", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(twoFaCode, { twoFaCode = it }, label = { Text("验证码") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { vm.revealKey(twoFaCode); twoFaCode = "" }) { Text("验证") } },
            dismissButton = { TextButton(onClick = vm::dismissKeyPrompt) { Text("取消") } },
        )
    }
}

@Composable
private fun JsonField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) }, minLines = 2, maxLines = 8, modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
}
