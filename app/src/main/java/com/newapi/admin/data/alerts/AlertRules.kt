package com.newapi.admin.data.alerts

import com.newapi.admin.data.ops.ChannelFocus
import com.newapi.admin.data.ops.UpstreamFocus
import com.newapi.admin.data.Format
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.BillingSetting
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.VerdictReason
import com.newapi.admin.data.model.VerdictStatus
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** What this device does for one wallet; a null line follows the site's setting. */
@Serializable
data class WalletRule(val muted: Boolean = false, val lowBalance: Double? = null, val lowHours: Double? = null)

@Serializable
data class AlertConfig(
    val enabled: Boolean = true,
    val intervalMinutes: Int = 30,
    val anomalies: Boolean = true,
    val wallets: Map<Int, WalletRule> = emptyMap(),
    /** Ring when the server switches a channel off by itself. */
    val channels: Boolean = true,
    /** Ring when a group's probe reports it down. */
    val groups: Boolean = true,
) {
    fun rule(accountId: Int): WalletRule = wallets[accountId] ?: WalletRule()

    fun line(accountId: Int, site: BillingSetting): LowLine =
        rule(accountId).let { LowLine(it.lowBalance ?: site.low_balance_usd, it.lowHours ?: site.low_runway_hours) }
}

/** A wallet is low below either line; 0 switches a line off. */
data class LowLine(val balance: Double, val hours: Double) {
    fun isLow(account: BillingAccount, margin: Double = 1.0): Boolean {
        val left = account.balance ?: return false
        if (!account.active) return false
        return left <= 0 || left < balance * margin || (account.runway_hours ?: Double.MAX_VALUE) < hours * margin
    }
}

/** [level] is 1 for low and 2 for used up. */
@Serializable
data class LowMark(val level: Int = 1, val at: Long = 0)

/** What was already reported, so that each problem rings once and then only as a reminder. */
@Serializable
data class AlertState(
    val low: Map<Int, LowMark> = emptyMap(),
    /** Anomalies as "key day": reported ones, and ones seen once that wait for a second sighting. */
    val reported: Set<String> = emptySet(),
    val pending: Set<String> = emptySet(),
    val troubles: Set<String> = emptySet(),
    val failingSince: Long = 0,
    /** Checks in a row that could not reach the site. */
    val failures: Int = 0,
    val checkedAt: Long = 0,
    val error: String = "",
    /** Channels and groups already known to be out; null before the first look, which only takes stock. */
    val autoDisabled: Set<Int>? = null,
    val downGroups: Set<String>? = null,
)

/** [route] is the screen a tap on the notification opens. */
data class Alert(val title: String, val lines: List<String>, val route: String = AlertRules.ROUTE_UPSTREAM)

data class AlertOutcome(
    val state: AlertState,
    val low: Alert? = null,
    val anomaly: Alert? = null,
    val trouble: Alert? = null,
    val channels: Alert? = null,
    val groups: Alert? = null,
    /** Nothing is low, or nothing is wrong with the check, any more: an older notification can go. */
    val clearLow: Boolean = false,
    val clearTrouble: Boolean = false,
    val clearChannels: Boolean = false,
    val clearGroups: Boolean = false,
)

object AlertRules {
    const val REMIND_SECONDS = 12 * 3600L

    /** One failed check can be the phone's own network; the second in a row is worth a ring. */
    const val UNREACHABLE_CHECKS = 2
    const val ROUTE_UPSTREAM = "upstream"
    const val ROUTE_CHANNELS = "channels"
    const val ROUTE_DASHBOARD = "dashboard"

    /** After the screen, a route may say what the alert was about, so the tap lands on the rows the notification spoke of. */
    const val ROUTE_GROUPS = "groups:"
    const val ROUTE_SEPARATOR = "\u001f"
    fun routeTo(focus: UpstreamFocus): String = "$ROUTE_UPSTREAM#${focus.name}"
    fun routeTo(focus: ChannelFocus): String = "$ROUTE_CHANNELS#${focus.name}"
    fun routeToGroups(groups: List<String>): String = "$ROUTE_CHANNELS#$ROUTE_GROUPS${groups.joinToString(ROUTE_SEPARATOR)}"
    private const val STALE_MIN_SECONDS = 3 * 3600L

    /** Leaving the low state takes 10% more than the line, or a balance hovering around it would ring every time. */
    private const val RECOVERY_MARGIN = 1.1

    fun evaluate(data: BillingOverview, config: AlertConfig, state: AlertState, now: Long): AlertOutcome {
        val healthy = reached(state, now)
        if (!data.setting.enabled) return withoutBilling(state, now)

        val watched = data.accounts.filter { !config.rule(it.id).muted }
        val low = watched.filter { config.line(it.id, data.setting).isLow(it) }.sortedBy { it.runway_hours ?: Double.MAX_VALUE }
        val levels = low.associate { it.id to if ((it.balance ?: 0.0) <= 0) 2 else 1 }
        val ring = low.any { a ->
            val mark = state.low[a.id]
            mark == null || levels.getValue(a.id) > mark.level || now - mark.at >= REMIND_SECONDS
        }
        val recovering = watched.filter { it.id !in levels && it.id in state.low && config.line(it.id, data.setting).isLow(it, RECOVERY_MARGIN) }
        val marks = levels.mapValues { (id, level) -> LowMark(level, if (ring) now else state.low.getValue(id).at) } +
            recovering.associate { it.id to state.low.getValue(it.id) }

        // Today's bill and our own usage are read moments apart, so an anomaly counts only when it is still there next time.
        val abnormal = if (!config.anomalies) emptyList() else data.keys.flatMap { key ->
            key.days.filter { it.status == VerdictStatus.ABNORMAL }.map { Triple("${key.id} ${it.day}", key, it) }
        }
        val confirmed = abnormal.filter { (id) -> id in state.pending && id !in state.reported }
        val oldest = data.days.lastOrNull().orEmpty()
        val reported = (state.reported + confirmed.map { it.first }).filter { it.substringAfter(' ') >= oldest }.toSet()

        val troubles = troubles(data, watched, now)
        val newTroubles = troubles.filterKeys { it !in state.troubles }

        return AlertOutcome(
            state = healthy.copy(low = marks, reported = reported, pending = abnormal.map { it.first }.toSet() - reported, troubles = troubles.keys),
            low = if (!ring) null else Alert(
                if (low.size == 1) lowTitle(low[0]) else "${low.size} 个上游余额不足",
                if (low.size == 1) listOf(lowDetail(low[0])) else low.map { "${it.name}：${Format.credit(it.balance)}，${runway(it.runway_hours)}" },
                routeTo(UpstreamFocus.LOW),
            ),
            anomaly = if (confirmed.isEmpty()) null else Alert(
                "上游计费异常 ${confirmed.size} 处",
                confirmed.sortedByDescending { abs(it.third.deviation) }.map { (_, key, cell) ->
                    "${key.channelNames} ${cell.day.drop(5)}：${if (cell.deviation >= 0) "多扣" else "少扣"} ${Format.credit(abs(cell.deviation))}，${VerdictReason.join(cell.reasons)}"
                },
                routeTo(UpstreamFocus.ABNORMAL),
            ),
            trouble = if (newTroubles.isEmpty()) null else Alert("上游余额没有更新，预警可能不准", troubles.values.toList()),
            clearLow = low.isEmpty(),
            clearTrouble = troubles.isEmpty(),
        )
    }

    /** The site answers but its own reading of the suppliers has stopped, which would silence the alerts unnoticed. */
    private fun troubles(data: BillingOverview, watched: List<BillingAccount>, now: Long): Map<String, String> {
        val limit = maxOf(data.setting.interval_minutes * 60L * 3, STALE_MIN_SECONDS)
        if (data.last_sync_at > 0 && now - data.last_sync_at > limit) {
            return mapOf("sync" to "站点已 ${Format.span(now - data.last_sync_at)}没有同步上游账单" + if (data.sync_error.isBlank()) "" else "：${data.sync_error}")
        }
        return watched.filter { it.active && it.balance != null && now - it.balance_at > limit }
            .associate { "wallet ${it.id}" to "${it.name}：余额已 ${Format.span(now - it.balance_at)}没有更新" }
    }

    /** The site answered: whatever was wrong with reaching it is over. */
    private fun reached(state: AlertState, now: Long): AlertState = state.copy(checkedAt = now, error = "", failingSince = 0, failures = 0)

    /** The site is fine but has no supplier balances to read, or this account may not read them. */
    fun withoutBilling(state: AlertState, now: Long): AlertOutcome =
        AlertOutcome(reached(state, now).copy(low = emptyMap(), pending = emptySet(), troubles = emptySet()), clearLow = true, clearTrouble = true)

    /**
     * A check failed. [siteDown] tells a site that does not answer at all from one that only fails to give the supplier
     * balances. The first failure stays silent; a lost sign-in does not heal by itself.
     */
    fun failed(message: String, signInLost: Boolean, siteDown: Boolean, state: AlertState, now: Long): AlertOutcome {
        val since = if (state.failingSince > 0) state.failingSince else now
        val count = state.failures + 1
        val next = state.copy(failingSince = since, failures = count, error = message)
        val lasting = if (now > since) "，已持续 ${Format.span(now - since)}" else ""
        val trouble = when {
            signInLost -> "signin" to Alert("登录已失效，预警已停止", listOf("打开 App 重新登录后会自动恢复。", message), ROUTE_DASHBOARD)
            count < UNREACHABLE_CHECKS -> null
            siteDown -> "unreachable" to Alert("连不上站点", listOf("连续 $count 次检查失败$lasting：$message", "你的用户此刻可能也用不了，请尽快确认。"), ROUTE_DASHBOARD)
            else -> "billing" to Alert("读不到上游余额，余额预警暂时失效", listOf("连续 $count 次读取失败$lasting：$message"))
        } ?: return AlertOutcome(next)
        val (id, alert) = trouble
        return AlertOutcome(next.copy(troubles = state.troubles + id), trouble = alert.takeIf { id !in state.troubles })
    }

    /**
     * Channels the server has switched off by itself. Each rings once, when it first shows up; the first look after
     * installing or switching this on only takes stock, because those channels are already on the opening screen.
     */
    fun channels(autoDisabled: List<Channel>, config: AlertConfig, outcome: AlertOutcome): AlertOutcome {
        if (!config.channels) return outcome.copy(state = outcome.state.copy(autoDisabled = null), clearChannels = true)
        val known = outcome.state.autoDisabled
        val fresh = if (known == null) emptyList() else autoDisabled.filter { it.id !in known }
        return outcome.copy(
            state = outcome.state.copy(autoDisabled = autoDisabled.map { it.id }.toSet()),
            channels = if (fresh.isEmpty()) null else Alert(
                if (fresh.size == 1) "渠道被自动禁用：${fresh[0].name}" else "${fresh.size} 个渠道被自动禁用",
                if (fresh.size == 1) listOf(fresh[0].statusReason.ifBlank { "服务器没有给出原因" }) else fresh.map { c -> c.name + if (c.statusReason.isBlank()) "" else "：${c.statusReason}" },
                routeTo(ChannelFocus.AUTO_DISABLED),
            ),
            clearChannels = autoDisabled.isEmpty(),
        )
    }

    /** Groups whose probe says nobody can use them. [status] is null when the site has no group monitor. */
    fun groups(status: GroupMonitorStatus?, config: AlertConfig, outcome: AlertOutcome): AlertOutcome {
        if (!config.groups || status == null || !status.enabled) return outcome.copy(state = outcome.state.copy(downGroups = null), clearGroups = true)
        val down = status.groups.filter { it.status == "down" }
        val known = outcome.state.downGroups
        val fresh = if (known == null) emptyList() else down.filter { it.group !in known }
        return outcome.copy(
            state = outcome.state.copy(downGroups = down.map { it.group }.toSet()),
            groups = if (fresh.isEmpty()) null else Alert(
                "分组故障：${fresh.joinToString("、") { it.group }}",
                fresh.map { g -> "${g.group}：" + g.last_error.ifBlank { "探测全部失败" } },
                routeToGroups(fresh.map { it.group }),
            ),
            clearGroups = down.isEmpty(),
        )
    }

    private fun lowTitle(a: BillingAccount): String =
        if ((a.balance ?: 0.0) <= 0) "${a.name} 余额已用完" else "${a.name} 余额不足：${Format.credit(a.balance)}"

    private fun lowDetail(a: BillingAccount): String = "${runway(a.runway_hours)}，近 24 小时花费 ${Format.credit(a.spent_per_day)}"

    private fun runway(hours: Double?): String = if (hours == null) "近期没有花费" else "约可用 ${Format.span((hours * 3600).toLong())}"
}
