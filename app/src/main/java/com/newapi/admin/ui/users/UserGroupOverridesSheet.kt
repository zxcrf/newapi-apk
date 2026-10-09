@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.MarginWarning
import com.newapi.admin.data.model.UserGroupOverride
import com.newapi.admin.data.model.UserGroupOverrideRow
import com.newapi.admin.data.model.UserGroupOverridesData
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.ErrorBox
import com.newapi.admin.ui.common.MarginWarningsDialog
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.theme.StatusColors
import kotlinx.coroutines.launch

/** Editable copy of one group's override; blank fields inherit the user group's rules. */
private data class OverrideDraft(val group: String, val visibility: String, val ratio: String, val description: String) {
    fun toOverride(): UserGroupOverride? {
        val r = ratio.trim().toDoubleOrNull()
        if (visibility.isBlank() && r == null && description.isBlank()) return null
        return UserGroupOverride(group = group, visibility = visibility, ratio = r, description = description.trim())
    }
}

private fun UserGroupOverrideRow.draft() = OverrideDraft(
    group = group,
    visibility = override?.visibility.orEmpty(),
    ratio = override?.ratio?.let { trimRatio(it) }.orEmpty(),
    description = override?.description.orEmpty(),
)

private fun trimRatio(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

private fun sourceLabel(source: String): String = when (source) {
    "user" -> "专属"
    "user_group" -> "用户分组特殊"
    else -> "分组"
}

/**
 * Per-user group rules (fork): show or hide a token group for this user, give them an exclusive ratio,
 * or rename the group for them. Mirrors the web user drawer's "group overrides" section.
 */
@Composable
fun UserGroupOverridesSheet(user: AdminUser, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<UserGroupOverridesData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf<List<MarginWarning>?>(null) }
    var warnings by remember { mutableStateOf<List<MarginWarning>?>(null) }
    val drafts = remember { mutableStateListOf<OverrideDraft>() }

    fun apply(d: UserGroupOverridesData) {
        data = d
        drafts.clear()
        drafts.addAll(d.groups.map { it.draft() })
    }

    suspend fun load() {
        error = null
        when (val r = Graph.service.userGroupOverrides(user.id)) {
            is ApiResult.Ok -> apply(r.data)
            is ApiResult.Err -> error = r.message
        }
    }

    fun save(force: Boolean) {
        val overrides = drafts.mapNotNull { it.toOverride() }
        val bad = overrides.firstOrNull { o -> o.ratio != null && (o.ratio <= 0 || o.ratio > (data?.max_ratio ?: 1000.0)) }
        if (bad != null) return Graph.notify("分组 ${bad.group} 的倍率需大于 0 且不超过 ${trimRatio(data?.max_ratio ?: 1000.0)}")
        scope.launch {
            saving = true
            when (val r = Graph.service.saveUserGroupOverrides(user.id, overrides, force)) {
                is ApiResult.Ok -> {
                    apply(r.data)
                    val w = r.data.margin_warnings.orEmpty()
                    if (w.isNotEmpty()) warnings = w else Graph.notify("已保存 ${user.username} 的分组设置")
                }
                is ApiResult.Err -> {
                    if (r.code == "MARGIN_BELOW_FLOOR") blocked = Graph.service.marginWarnings(r.root?.get("data"))
                    else Graph.notify(r.message)
                }
            }
            saving = false
        }
    }

    LaunchedEffect(user.id) { load() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${user.username} 的分组设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "用户分组 ${data?.user_group ?: user.group}。可见性留空 = 继承；倍率留空 = 按分组规则计费；显示名留空 = 不改名。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = { save(false) }, enabled = data != null && !saving) {
                    if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("保存")
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                error != null -> ErrorBox(error ?: "", Modifier.heightIn(max = 240.dp), onRetry = { scope.launch { load() } })
                data == null -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(data?.groups.orEmpty(), key = { it.group }) { row ->
                        val index = drafts.indexOfFirst { it.group == row.group }
                        if (index >= 0) OverrideRow(row, drafts[index]) { drafts[index] = it }
                    }
                }
            }
        }
    }

    blocked?.let { w ->
        MarginWarningsDialog(
            title = "保存会跌破利润底线",
            warnings = w,
            confirmText = "仍然保存",
            onConfirm = { blocked = null; save(true) },
            onDismiss = { blocked = null },
        )
    }
    warnings?.let { w ->
        MarginWarningsDialog(title = "已保存，但有分组低于利润底线", warnings = w, confirmText = "知道了", onConfirm = { warnings = null }, onDismiss = { warnings = null })
    }
}

@Composable
private fun OverrideRow(row: UserGroupOverrideRow, draft: OverrideDraft, onChange: (OverrideDraft) -> Unit) {
    val changed = draft != row.draft()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(row.group, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (row.visible) StatusChip("可见", StatusColors.ok, StatusColors.okContainer) else StatusChip("隐藏", StatusColors.bad, StatusColors.badContainer)
                if (row.group != "auto") StatusChip("${sourceLabel(row.ratio_source)}×${trimRatio(row.ratio)}", StatusColors.info, StatusColors.infoContainer)
                if (changed) WarnChip("未保存")
            }
            Text(
                buildString {
                    append("继承：").append(if (row.inherited_visible) "可见" else "隐藏")
                    if (row.group != "auto") append(" · ${sourceLabel(row.inherited_ratio_source)}倍率 ${trimRatio(row.inherited_ratio)}")
                    if (row.inherited_description.isNotBlank()) append(" · ${row.inherited_description}")
                    if (!row.in_group_ratio && row.group != "auto") append(" · 分组已从倍率表移除")
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChipRow(
                options = listOf("" to "继承", "allow" to "允许", "deny" to "禁止"),
                selected = draft.visibility,
                onSelect = { onChange(draft.copy(visibility = it)) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (row.group != "auto") {
                    OutlinedTextField(
                        draft.ratio, { v -> onChange(draft.copy(ratio = v.filter { c -> c.isDigit() || c == '.' })) },
                        label = { Text("专属倍率") }, placeholder = { Text(trimRatio(row.inherited_ratio)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    draft.description, { v -> onChange(draft.copy(description = v.take(255))) },
                    label = { Text("显示名") }, placeholder = { Text(row.inherited_description.ifBlank { row.group }) }, singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
