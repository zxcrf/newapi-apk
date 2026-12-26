@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.newapi.admin.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Lays chips out on a 36dp pitch instead of Material's 48dp so wrapped rows do not waste a third of the height. */
@Composable
fun DenseChips(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 36.dp, content = content)

/** One-line, horizontally scrollable strip that hosts the quick filters under a top bar. */
@Composable
fun FilterStrip(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    DenseChips {
        Row(
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Chip that opens a picker. While active it is highlighted and, when [onClear] is given, its × removes the filter. */
@Composable
fun PickerChip(label: String, active: Boolean, onClick: () -> Unit, onClear: (() -> Unit)? = null) {
    FilterChip(
        selected = active,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = {
            if (active && onClear != null) {
                Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(18.dp).clickable(onClick = onClear))
            } else {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        },
    )
}

/** Chip with a small drop-down, for short option lists such as sorting or time ranges. */
@Composable
fun <T> MenuChip(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, active: Boolean, label: String? = null) {
    var open by remember { mutableStateOf(false) }
    Box {
        PickerChip(label ?: options.firstOrNull { it.first == selected }?.second.orEmpty(), active, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    trailingIcon = if (value == selected) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
                    onClick = { open = false; onSelect(value) },
                )
            }
        }
    }
}

/** Takes the focus a freshly opened sheet would otherwise hand to its first text field, which would pop up the keyboard. */
@Composable
private fun Modifier.initialFocus(): Modifier {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    return focusRequester(requester).focusable()
}

/**
 * Bottom sheet form. The confirm button sits in the header so it stays reachable while the keyboard is open and no
 * matter how long the content is.
 */
@Composable
fun FormSheet(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.initialFocus())
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmText) }
            }
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                content = content,
            )
        }
    }
}

data class PickerOption<T>(val value: T, val label: String, val hint: String = "")

private const val SEARCH_THRESHOLD = 12

/**
 * Two-column option sheet: one tap picks and closes. Long lists get a search box, which never grabs focus by itself so
 * the keyboard stays away. With [onCustom] the typed text can also be used as is.
 */
@Composable
fun <T> PickerSheet(
    title: String,
    options: List<PickerOption<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
    onCustom: ((String) -> Unit)? = null,
    loading: Boolean = false,
    note: String = "",
) {
    var query by remember { mutableStateOf("") }
    val typed = query.trim()
    val shown = remember(options, typed) {
        if (typed.isEmpty()) options else options.filter { it.label.contains(typed, ignoreCase = true) || it.hint.contains(typed, ignoreCase = true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            PickerHeader(title, loading) { if (onClear != null) TextButton(onClick = onClear) { Text("清除") } }
            if (options.size > SEARCH_THRESHOLD || onCustom != null) {
                SearchField(query, { query = it }, onSearch = {}, modifier = Modifier.padding(bottom = 8.dp), placeholder = if (onCustom != null) "搜索或直接输入" else "搜索")
            }
            if (onCustom != null && typed.isNotEmpty() && options.none { it.label == typed }) {
                TextButton(onClick = { onCustom(typed) }) { Text("使用「$typed」", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            if (shown.isEmpty() && !loading) {
                Text("没有可选项", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
            }
            OptionGrid(shown) { o -> OptionCell(o.label, o.hint, o.value == selected) { onPick(o.value) } }
        }
    }
}

/** Multi-select counterpart of [PickerSheet]; "全选" and "全不选" act on the rows matching the current search. */
@Composable
fun MultiPickerSheet(
    title: String,
    options: List<String>,
    initial: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(initial) }
    val typed = query.trim()
    val shown = remember(options, typed) { if (typed.isEmpty()) options else options.filter { it.contains(typed, ignoreCase = true) } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            PickerHeader(title, loading = false) {
                TextButton(onClick = { picked = (picked + shown).distinct() }) { Text("全选") }
                TextButton(onClick = { val drop = shown.toSet(); picked = picked.filterNot { it in drop } }) { Text("全不选") }
                Button(onClick = { onConfirm(picked) }) { Text("确定 ${picked.size}") }
            }
            if (options.size > SEARCH_THRESHOLD) {
                SearchField(query, { query = it }, onSearch = {}, modifier = Modifier.padding(bottom = 8.dp), placeholder = "搜索 ${options.size} 项")
            }
            val pickedSet = picked.toSet()
            OptionGrid(shown.map { PickerOption(it, it) }) { o ->
                OptionCell(o.label, "", o.value in pickedSet) { picked = if (o.value in pickedSet) picked - o.value else picked + o.value }
            }
        }
    }
}

@Composable
private fun PickerHeader(title: String, loading: Boolean, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).initialFocus())
        if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        actions()
    }
}

@Composable
private fun <T> ColumnScope.OptionGrid(options: List<PickerOption<T>>, cell: @Composable (PickerOption<T>) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(bottom = 16.dp),
    ) {
        items(options) { cell(it) }
    }
}

@Composable
private fun OptionCell(label: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.dp, scheme.primary) else null,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** Looks like a text field but opens a picker on tap, so no keyboard is involved. */
@Composable
fun PickerField(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, placeholder: String = "不限") {
    Box(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false },
        )
        // Transparent overlay captures the tap because a read-only text field swallows clicks.
        Box(Modifier.matchParentSize().clickable(onClick = onClick))
    }
}

/** Integer field with − / + buttons; typing still works for far-away values. */
@Composable
fun StepperField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, min: Long = Long.MIN_VALUE, step: Long = 1) {
    val current = value.toLongOrNull() ?: 0L
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(v.filterIndexed { i, c -> c.isDigit() || (c == '-' && i == 0 && min < 0) }) },
        label = { Text(label) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        leadingIcon = {
            IconButton(onClick = { onValueChange((current - step).coerceAtLeast(min).toString()) }, enabled = current > min) { Icon(Icons.Default.Remove, contentDescription = "减少") }
        },
        trailingIcon = { IconButton(onClick = { onValueChange((current + step).toString()) }) { Icon(Icons.Default.Add, contentDescription = "增加") } },
        modifier = modifier,
    )
}
