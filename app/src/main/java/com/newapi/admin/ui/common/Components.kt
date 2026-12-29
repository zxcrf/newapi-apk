@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.newapi.admin.ui.theme.StatusColors

/** Lifts a saturated accent towards white on dark surfaces, where the raw colour is too dim to read. */
@Composable
fun legible(color: Color): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) lerp(color, Color.White, 0.4f) else color

/** Small coloured pill used for statuses, types and tags. */
@Composable
fun StatusChip(text: String, color: Color = StatusColors.neutral, container: Color = StatusColors.neutralContainer, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(text, color = legible(color), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun OkChip(text: String, modifier: Modifier = Modifier) = StatusChip(text, StatusColors.ok, StatusColors.okContainer, modifier)

@Composable
fun WarnChip(text: String, modifier: Modifier = Modifier) = StatusChip(text, StatusColors.warn, StatusColors.warnContainer, modifier)

@Composable
fun BadChip(text: String, modifier: Modifier = Modifier) = StatusChip(text, StatusColors.bad, StatusColors.badContainer, modifier)

@Composable
fun InfoChip(text: String, modifier: Modifier = Modifier) = StatusChip(text, StatusColors.info, StatusColors.infoContainer, modifier)

/** Label/value pair laid out horizontally; wraps into a flow row nicely. */
@Composable
fun KeyValue(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Big number tile for dashboards. */
@Composable
fun StatTile(
    label: String, value: String, modifier: Modifier = Modifier, hint: String? = null, accent: Color = MaterialTheme.colorScheme.primary,
    /** A short figure beside the label, where the row has room to spare: a change, or the period counted. */
    badge: String? = null, badgeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /** The figure the hint is about. It is never cut: a long [hint] gives way to it. */
    hintEnd: String? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (badge != null) Text(badge, style = MaterialTheme.typography.labelMedium, color = badgeColor, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null || hintEnd != null) {
                Spacer(Modifier.height(2.dp))
                Row {
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (hintEnd != null) Text(hintEnd, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = if (hint != null) 6.dp else 0.dp))
                }
            }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ErrorBox(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
fun EmptyBox(message: String = "暂无数据", modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Inbox, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Compact 40dp search field with a clear button; `onSearch` fires on the IME action and on clear. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索",
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerHigh).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange(""); onSearch() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Close, contentDescription = "清空", modifier = Modifier.size(18.dp)) }
                } else Spacer(Modifier.width(12.dp))
            }
        },
    )
}

/** Horizontal wrap of selectable chips. */
@Composable
fun <T> ChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    DenseChips {
        FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (value, label) ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
            }
        }
    }
}

/** A read-only field that opens a searchable option sheet on tap. */
@Composable
fun <T> DropdownField(
    label: String,
    value: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    PickerField(label, options.firstOrNull { it.first == value }?.second ?: value.toString(), onClick = { expanded = true }, modifier = modifier)
    if (expanded) {
        PickerSheet(
            title = label,
            options = options.map { (v, text) -> PickerOption(v, text) },
            selected = value,
            onPick = { expanded = false; onSelect(it) },
            onDismiss = { expanded = false },
        )
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "确定",
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            if (destructive) {
                TextButton(onClick = onConfirm) { Text(confirmText, color = MaterialTheme.colorScheme.error) }
            } else {
                Button(onClick = onConfirm) { Text(confirmText) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** Single-field prompt dialog. */
@Composable
fun InputDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String = "",
    hint: String? = null,
    singleLine: Boolean = true,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = if (label.isNotEmpty()) ({ Text(label) }) else null,
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else 3,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { onConfirm(text) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** Standard content padding for list screens; extra bottom room so FABs never cover the last card. */
fun listPadding(bottomExtra: Int = 96): PaddingValues = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomExtra.dp)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun HSpace(width: Int = 8) = Spacer(Modifier.width(width.dp))

@Composable
fun VSpace(height: Int = 8) = Spacer(Modifier.height(height.dp))

/** Row of label + value used inside expanded log/channel details. */
@Composable
fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

/**
 * Margin warnings from the fork's profit control: groups whose every channel would cost more than the ratio
 * allows. Used both to confirm a blocked save (`force`) and to report warnings after a save went through.
 */
@Composable
fun MarginWarningsDialog(
    title: String,
    warnings: List<com.newapi.admin.data.model.MarginWarning>,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScrollable(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("以下分组按新倍率计费时，没有任何渠道的成本落在利润底线之内：", style = MaterialTheme.typography.bodySmall)
                warnings.forEach { w ->
                    Column {
                        Text(
                            "${w.group} · 倍率 ${trimNumber(w.ratio)}" + if (w.enforce_mode.isNotBlank()) " · ${enforceModeLabel(w.enforce_mode)}" else "",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "成本上限 ${trimNumber(w.cost_cap)} · 最便宜渠道成本 ${trimNumber(w.cheapest_cost)}" +
                                if (w.models.isNotEmpty()) "\n受影响模型：${w.models.take(8).joinToString("、")}${if (w.models.size > 8) " 等 ${w.models.size} 个" else ""}" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

fun enforceModeLabel(mode: String): String = when (mode) {
    "display" -> "仅展示"
    "warn" -> "告警"
    "exclude" -> "排除渠道"
    else -> mode
}

fun trimNumber(v: Double): String = when {
    v == v.toLong().toDouble() -> v.toLong().toString()
    else -> String.format(java.util.Locale.US, "%.4g", v).trimEnd('0').trimEnd('.')
}

@Composable
private fun Modifier.verticalScrollable(): Modifier =
    this.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())
