package com.newapi.admin.ui.follows

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.newapi.admin.data.Format
import com.newapi.admin.data.TopUpAgreement
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.FormSheet
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.theme.StatusColors
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

private val floorAmounts = listOf("5", "10", "20", "50", "100", "200")
private val topUpAmounts = listOf("10", "20", "50", "100", "200", "500", "1000")

/** Raw quota for a typed USD amount; null unless it is a positive number. */
internal fun parseUsd(text: String): Long? =
    text.toDoubleOrNull()?.let { (it * Format.quotaPerUnit).roundToLong() }?.takeIf { it > 0 }

/** Inverse of [parseUsd] without trailing zeros, so a stored amount matches its quick-pick chip again. */
internal fun usdText(quota: Long): String =
    BigDecimal(Format.quotaToUsd(quota)).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private fun describe(a: TopUpAgreement) = "低于 ${Format.quota(a.floor)} 充 ${Format.quota(a.topUp)}"

/** The agreement on a user's card; turns into a call to action once the balance is below the line. */
@Composable
internal fun AgreementRow(card: FollowCard, onEdit: () -> Unit, onTopUp: () -> Unit) {
    val agreement = card.agreement
    val due = card.due
    Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                agreement == null -> "设置充值约定"
                due != null -> "已低于约定的 ${Format.quota(due.floor)}"
                else -> "约定${describe(agreement)}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = when {
                due != null -> StatusColors.warn
                agreement == null -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (due != null) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f).clickable(onClickLabel = "修改充值约定", onClick = onEdit).padding(vertical = 8.dp),
        )
        if (due != null) {
            Spacer(Modifier.width(8.dp))
            Button(onClick = onTopUp, enabled = !card.toppingUp) {
                Text(if (card.toppingUp) "充值中…" else "充值 ${Format.quota(due.topUp)}")
            }
        }
    }
}

@Composable
internal fun TopUpConfirm(card: FollowCard, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val agreement = card.agreement ?: return
    val balance = card.user?.quota ?: return
    val after = balance + agreement.topUp
    ConfirmDialog(
        title = "给 ${card.name} 充值 ${Format.quota(agreement.topUp)}",
        text = "余额 ${Format.quota(balance)}  →  ${Format.quota(after)}\n约定：${describe(agreement)}" +
            if (agreement.isDue(after)) "\n\n充值后仍低于约定余额。" else "",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        confirmText = "确认充值",
    )
}

@Composable
internal fun AgreementSheet(card: FollowCard, onDismiss: () -> Unit, onSave: (TopUpAgreement?) -> Unit) {
    val existing = card.agreement
    var floor by remember { mutableStateOf(existing?.let { usdText(it.floor) }.orEmpty()) }
    var topUp by remember { mutableStateOf(existing?.let { usdText(it.topUp) }.orEmpty()) }
    val edited = parseUsd(floor)?.let { f -> parseUsd(topUp)?.let { t -> TopUpAgreement(f, t) } }
    FormSheet(
        title = "${card.name} 的充值约定",
        subtitle = listOfNotNull(card.user?.let { "余额 ${Format.quota(it.quota)}" }, edited?.let(::describe)).joinToString(" · "),
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = edited != null && edited != existing,
        onConfirm = { onSave(edited) },
    ) {
        AmountPicker("余额低于 (USD)", floorAmounts, floor) { floor = it }
        AmountPicker("充值 (USD)", topUpAmounts, topUp) { topUp = it }
        Text(
            "到了约定余额只会提醒你，不会自动充值。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
        if (existing != null) {
            TextButton(onClick = { onSave(null) }) { Text("删除约定", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun AmountPicker(title: String, amounts: List<String>, value: String, onChange: (String) -> Unit) {
    SectionTitle(title)
    ChipRow(options = amounts.map { it to "$$it" }, selected = value, onSelect = onChange)
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value, { onChange(it.filter { c -> c.isDigit() || c == '.' }) },
        label = { Text("其他金额") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}
