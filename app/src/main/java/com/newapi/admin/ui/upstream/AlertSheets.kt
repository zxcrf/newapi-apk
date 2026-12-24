@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.upstream

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.alerts.SiteAlerts
import com.newapi.admin.data.alerts.UpstreamWatch
import com.newapi.admin.data.alerts.WalletRule
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingSetting
import com.newapi.admin.ui.common.ChipRow
import com.newapi.admin.ui.common.DetailRow
import com.newapi.admin.ui.common.InputDialog
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.trimNumber

class NotificationPermission(val granted: Boolean, val request: () -> Unit)

/** Asks once through the system dialog; when that is no longer possible, opens the app's notification settings. */
@Composable
fun rememberNotificationPermission(): NotificationPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Graph.watch.notifier.allowed) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = Graph.watch.notifier.allowed }
    fun openSettings() = context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = Graph.watch.notifier.allowed
        if (!granted) if (ok) openSettings() else Graph.notify("没有通知权限，预警只能在 App 里看到")
    }
    var asked by remember { mutableStateOf(false) }
    return NotificationPermission(granted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !asked) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else openSettings()
    }
}

@Composable
private fun PlainSheet(title: String, onDismiss: () -> Unit, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            action()
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = onChange)
    }
}

/**
 * Picks an amount with one tap; only an unusual one needs the keyboard. [inherited] adds a first chip that stands for
 * null, i.e. for following that value.
 */
@Composable
private fun AmountRow(title: String, value: Double?, presets: List<Double>, label: (Double) -> String, inherited: Double? = null, max: Double = 1e6, onPick: (Double?) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    val options = buildList<Pair<Double?, String>> {
        if (inherited != null) add(null to "跟随站点 ${label(inherited)}")
        (presets + listOfNotNull(value)).distinct().sorted().forEach { add(it to label(it)) }
        add(CUSTOM to "其他…")
    }
    Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
    ChipRow(options, value, onSelect = { if (it == CUSTOM) typing = true else if (it != value) onPick(it) })
    if (typing) {
        InputDialog(title, value?.let(::trimNumber).orEmpty(), keyboardType = KeyboardType.Decimal, hint = "0 到 ${trimNumber(max)} 之间", onDismiss = { typing = false }, onConfirm = { text ->
            val number = text.trim().toDoubleOrNull()?.takeIf { it in 0.0..max }
            if (number == null) Graph.notify("请输入 0 到 ${trimNumber(max)} 之间的数字") else { typing = false; onPick(number) }
        })
    }
}

private const val CUSTOM = -1.0

private fun dollars(v: Double) = if (v == 0.0) "不看" else "$" + trimNumber(v)
private fun hours(v: Double) = if (v == 0.0) "不看" else "${trimNumber(v)} 小时"

private val balancePresets = listOf(0.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0)
private val hourPresets = listOf(0.0, 6.0, 12.0, 24.0, 48.0, 72.0)

/** Details of one wallet and the lines below which this device rings. */
@Composable
fun WalletSheet(
    account: BillingAccount,
    keys: List<BillingKey>,
    site: BillingSetting,
    rule: WalletRule,
    alertsOn: Boolean,
    onRule: (WalletRule) -> Unit,
    onRename: ((String) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    PlainSheet(account.name, onDismiss, action = { if (onRename != null) TextButton(onClick = { renaming = true }) { Text("改名") } }) {
        Column {
            DetailRow("余额", if (account.balance == null) "读不到" else "${Format.credit(account.balance)}（${Format.relative(account.balance_at)}更新）")
            if (account.top_up_at > 0) DetailRow("最近充值", "${Format.credit(account.top_up, signed = true)}，${Format.relative(account.top_up_at)}")
            if (account.name != account.domain) DetailRow("上游", account.domain)
            DetailRow("渠道", keys.flatMap { it.channels }.distinctBy { it.id }.joinToString("、") { "${it.name} #${it.id}" + if (it.deleted) "（已删除）" else if (!it.enabled) "（停用）" else "" })
            keys.filter { it.sync_error.isNotEmpty() }.forEach { DetailRow("读取失败", "${it.channelNames}：${it.sync_error}") }
        }
        if (account.balance == null) {
            Text(
                "上游令牌是无限额度时，要在上游为这个令牌开启“允许查询用户额度”，才能查到真实余额。读不到余额时不会预警。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionTitle("余额预警")
        if (!alertsOn) Text("本机预警总开关已关闭，在右上角设置里打开后，下面的设置才生效。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        SwitchRow("提醒我充值", "同一个钱包下的渠道共用余额，只提醒一次", !rule.muted) { onRule(rule.copy(muted = !it)) }
        if (!rule.muted) {
            AmountRow("余额低于", rule.lowBalance, balancePresets, ::dollars, inherited = site.low_balance_usd) { onRule(rule.copy(lowBalance = it)) }
            AmountRow("或预计可用不足", rule.lowHours, hourPresets, ::hours, inherited = site.low_runway_hours) { onRule(rule.copy(lowHours = it)) }
        }
    }
    if (renaming) InputDialog("改名", account.name, onConfirm = { renaming = false; onRename?.invoke(it.take(60)) }, onDismiss = { renaming = false }, hint = "会保存到站点，网页端也会显示这个名字。")
}

/** What this device watches in the background; the same switches for root and for ordinary administrators. */
@Composable
private fun LocalAlertSettings(alerts: SiteAlerts, permission: NotificationPermission, upstream: Boolean) {
    val config = alerts.config
    SwitchRow("后台检查并通知", lastCheck(alerts), config.enabled) { on -> Graph.alerts.editConfig { it.copy(enabled = on) } }
    if (config.enabled) {
        if (!permission.granted) OutlinedButton(onClick = permission.request) { Text("打开通知权限") }
        Text("检查间隔", style = MaterialTheme.typography.bodyMedium)
        ChipRow(UpstreamWatch.INTERVALS.map { it to if (it < 60) "$it 分钟" else "${it / 60} 小时" }, config.intervalMinutes, onSelect = { m -> Graph.alerts.editConfig { it.copy(intervalMinutes = m) } })
        SwitchRow("渠道被自动禁用", "服务器自己停掉一个渠道时通知，附带原因", config.channels) { on -> Graph.alerts.editConfig { it.copy(channels = on) } }
        SwitchRow("分组故障", "站点开了分组监控时，某个分组探测不通就通知", config.groups) { on -> Graph.alerts.editConfig { it.copy(groups = on) } }
        if (upstream) SwitchRow("上游计费异常", "连续两次检查都异常才通知", config.anomalies) { on -> Graph.alerts.editConfig { it.copy(anomalies = on) } }
        Text(
            (if (upstream) "上游余额不足按每个钱包自己的提醒线通知。" else "") + "站点连续两次检查都连不上时也会通知。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (permission.granted) OutlinedButton(onClick = { Graph.watch.notifier.test() }) { Text("发一条测试通知") }
        Text("系统为了省电可能推迟检查。小米、华为、OPPO、vivo 等手机请允许本应用自启动，并把省电策略设为无限制。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The device's alert switches on their own, for the opening screen. */
@Composable
fun AlertSettingsSheet(alerts: SiteAlerts, permission: NotificationPermission, upstream: Boolean, onDismiss: () -> Unit) {
    PlainSheet("预警通知", onDismiss) { LocalAlertSettings(alerts, permission, upstream) }
}

@Composable
fun SettingsSheet(site: BillingSetting, alerts: SiteAlerts, permission: NotificationPermission, onSaveSite: (Map<String, Any>) -> Unit, onDismiss: () -> Unit) {
    PlainSheet("预警与对账设置", onDismiss) {
        SectionTitle("本机预警")
        LocalAlertSettings(alerts, permission, upstream = true)
        SectionTitle("站点设置（网页端共用）")
        SwitchRow("上游对账", "服务器定时读取上游余额与账单", site.enabled) { onSaveSite(mapOf("enabled" to it)) }
        fun save(field: String): (Double?) -> Unit = { v -> if (v != null) onSaveSite(mapOf(field to v)) }
        AmountRow("低余额提醒线", site.low_balance_usd, balancePresets, ::dollars, onPick = save("low_balance_usd"))
        AmountRow("可用时长提醒线", site.low_runway_hours, hourPresets, ::hours, onPick = save("low_runway_hours"))
        AmountRow("容许误差", site.tolerance_percent, listOf(1.0, 3.0, 5.0, 10.0), { "${trimNumber(it)}%" }, max = 100.0, onPick = save("tolerance_percent"))
        AmountRow("最低容许金额", site.tolerance_usd, listOf(0.5, 1.0, 2.0, 5.0), { "$" + trimNumber(it) }, onPick = save("tolerance_usd"))
        Text("服务器同步间隔", style = MaterialTheme.typography.bodyMedium)
        ChipRow((listOf(5, 15, 30, 60) + site.interval_minutes).distinct().sorted().map { it to "$it 分钟" }, site.interval_minutes, onSelect = { if (it != site.interval_minutes) onSaveSite(mapOf("interval_minutes" to it)) })
    }
}

private fun lastCheck(alerts: SiteAlerts): String = when {
    !alerts.config.enabled -> "App 关闭时也能收到提醒"
    alerts.state.error.isNotBlank() -> "上次检查没有成功：${alerts.state.error}"
    alerts.state.checkedAt > 0 -> "上次检查：${Format.relative(alerts.state.checkedAt)}"
    else -> "还没有检查过，稍后会自动开始"
}
