@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.upstream

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.BillingDayDetail
import com.newapi.admin.data.model.ModelVerdict
import com.newapi.admin.data.model.UsageSide
import com.newapi.admin.data.model.VerdictReason
import com.newapi.admin.data.model.VerdictStatus
import com.newapi.admin.ui.common.BadChip
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.InputDialog
import com.newapi.admin.ui.common.KeyValue
import com.newapi.admin.ui.common.OkChip
import com.newapi.admin.ui.common.StatusChip
import com.newapi.admin.ui.common.WarnChip
import com.newapi.admin.ui.common.trimNumber

private const val NOTE_MAX = 200

@Composable
private fun VerdictChip(status: String) {
    val label = VerdictStatus.label(status)
    when (status) {
        VerdictStatus.ABNORMAL -> BadChip(label)
        VerdictStatus.EXPLAINED -> WarnChip(label)
        VerdictStatus.OK -> OkChip(label)
        else -> StatusChip(label)
    }
}

/** Why one supplier key's bill of one day differs from this site's own usage. */
@Composable
fun DayDetailSheet(state: DetailState, canWrite: Boolean, onRetry: () -> Unit, onAccept: (Boolean, String) -> Unit, onAdopt: (String) -> Unit, onDismiss: () -> Unit) {
    var adopt by remember { mutableStateOf<ModelVerdict?>(null) }
    var writeNote by remember { mutableStateOf(false) }
    val detail = state.detail
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text(state.selection.key.channelNames, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val note = when {
                detail == null || detail.billed_at <= 0 -> ""
                detail.final -> " · 已出最终账单"
                else -> " · 账单读于 ${Format.relative(detail.billed_at)}，还不是最终账单"
            }
            Text(state.selection.day + note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                detail != null -> {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Summary(detail)
                        detail.models.forEach { m -> ModelRow(m, onAdopt = if (canWrite) ({ adopt = m }) else null) }
                    }
                    if (canWrite) AcceptRow(detail, state.saving, onAccept, onNote = { writeNote = true })
                }
                state.error != null -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onRetry) { Text("重试") }
                }
                else -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
    adopt?.let { m ->
        ConfirmDialog(
            "采用这个价目比？", "${m.model} 的价目比会写入这把密钥下所有渠道的成本配置，利润控制也会使用。",
            onConfirm = { adopt = null; onAdopt(m.model) }, onDismiss = { adopt = null }, confirmText = "采用",
        )
    }
    if (writeNote) {
        InputDialog("确认差异", "", label = "备注", hint = "确认后这一天不再算异常，除非差异继续变大。", onConfirm = { writeNote = false; onAccept(true, it.take(NOTE_MAX)) }, onDismiss = { writeNote = false })
    }
}

@Composable
private fun Summary(detail: BillingDayDetail) {
    if (detail.status.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VerdictChip(detail.status)
        Text(VerdictReason.join(detail.reasons), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
    if (VerdictReason.NOT_BILLED in detail.reasons) return
    if (detail.partial) Text("当天有一部分上游记录读不到明细。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        AmountLine("按我方用量应付", Format.credit(detail.expected))
        AmountLine("用量差", Format.credit(detail.usage_delta, signed = true))
        AmountLine("单价差", Format.credit(detail.unit_delta, signed = true))
        HorizontalDivider()
        AmountLine("上游实扣", Format.credit(detail.actual), FontWeight.SemiBold)
    }
}

@Composable
private fun AmountLine(label: String, value: String, weight: FontWeight = FontWeight.Normal) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
    }
}

@Composable
private fun ModelRow(m: ModelVerdict, onAdopt: (() -> Unit)?) {
    var expanded by remember(m.model) { mutableStateOf(m.status != VerdictStatus.OK) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(m.model.ifEmpty { "所有模型" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(Format.credit(m.deviation, signed = true), style = MaterialTheme.typography.titleSmall, color = verdictColor(m.status), modifier = Modifier.padding(horizontal = 6.dp))
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "收起" else "展开", tint = muted)
        }
        if (!expanded) return@Column
        if (m.reasons.isNotEmpty()) Text(VerdictReason.join(m.reasons), style = MaterialTheme.typography.bodySmall, color = verdictColor(m.status), modifier = Modifier.padding(bottom = 4.dp))
        val probed = m.probe.requests > 0
        UsageLine("", "上游账单", "使用日志", if (probed) "探测" else null, "差", muted)
        listOf<Pair<String, (UsageSide) -> Long>>("请求" to { it.requests }, "输入" to { it.input }, "输出" to { it.output }, "缓存读" to { it.cache_read }, "缓存写" to { it.cache_write }).forEach { (label, of) ->
            val billed = of(m.upstream)
            val ours = of(m.local) + of(m.probe)
            if (billed != 0L || ours != 0L) UsageLine(label, Format.number(billed), Format.number(of(m.local)), if (probed) Format.number(of(m.probe)) else null, Format.number(billed - ours), Color.Unspecified)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyValue("账单倍率", trimNumber(m.rate), Modifier.weight(1f))
            KeyValue("预期倍率", trimNumber(m.expected_rate), Modifier.weight(1f))
            KeyValue("价目 ÷ 我方", if (m.list_index > 0) "${trimNumber(m.list_index)}×" else "—", Modifier.weight(1f))
            KeyValue("无用量请求", Format.number(m.unmetered), Modifier.weight(1f))
        }
        if (onAdopt != null && m.suggested_price_ratio > 0) OutlinedButton(onClick = onAdopt, modifier = Modifier.padding(top = 6.dp)) { Text("采用 ${trimNumber(m.suggested_price_ratio)}× 作为已知价目比") }
    }
}

@Composable
private fun UsageLine(label: String, billed: String, logged: String, probed: String?, difference: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.8f))
        listOfNotNull(billed, logged, probed, difference).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = color, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f)) }
    }
}

/** Accepting keeps the day out of the anomalies until the difference grows. */
@Composable
private fun AcceptRow(detail: BillingDayDetail, saving: Boolean, onAccept: (Boolean, String) -> Unit, onNote: () -> Unit) {
    when (detail.status) {
        VerdictStatus.ACCEPTED -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(detail.ack_note.ifBlank { "差异已确认" }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Format.time(detail.ack_at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { onAccept(false, "") }, enabled = !saving) { Text("撤销确认") }
        }
        VerdictStatus.ABNORMAL, VerdictStatus.EXPLAINED -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onNote, enabled = !saving, modifier = Modifier.weight(1f)) { Text("写备注再确认") }
            Button(onClick = { onAccept(true, "") }, enabled = !saving, modifier = Modifier.weight(1f)) { Text("确认差异") }
        }
    }
}
