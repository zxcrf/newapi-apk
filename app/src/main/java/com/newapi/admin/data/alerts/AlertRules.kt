package com.newapi.admin.data.alerts

import com.newapi.admin.data.Format
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.BillingSetting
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
    val checkedAt: Long = 0,
    val error: String = "",
)

data class Alert(val title: String, val lines: List<String>)

data class AlertOutcome(
    val state: AlertState,
    val low: Alert? = null,
    val anomaly: Alert? = null,
    val trouble: Alert? = null,
    /** Nothing is low, or nothing is wrong with the check, any more: an older notification can go. */
    val clearLow: Boolean = false,
    val clearTrouble: Boolean = false,
)

object AlertRules {
    const val REMIND_SECONDS = 12 * 3600L
    const val UNREACHABLE_SECONDS = 2 * 3600L
    private const val STALE_MIN_SECONDS = 3 * 3600L

    /** Leaving the low state takes 10% more than the line, or a balance hovering around it would ring every time. */
    private const val RECOVERY_MARGIN = 1.1

    fun evaluate(data: BillingOverview, config: AlertConfig, state: AlertState, now: Long): AlertOutcome {
        val healthy = state.copy(checkedAt = now, error = "", failingSince = 0)
        if (!data.setting.enabled) {
            return AlertOutcome(healthy.copy(low = emptyMap(), pending = emptySet(), troubles = emptySet(), error = "站点没有开启上游对账"), clearLow = true, clearTrouble = true)
        }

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
            ),
            anomaly = if (confirmed.isEmpty()) null else Alert(
                "上游计费异常 ${confirmed.size} 处",
                confirmed.sortedByDescending { abs(it.third.deviation) }.map { (_, key, cell) ->
                    "${key.channelNames} ${cell.day.drop(5)}：${if (cell.deviation >= 0) "多扣" else "少扣"} ${Format.credit(abs(cell.deviation))}，${VerdictReason.join(cell.reasons)}"
                },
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

    /** The overview could not be read. A short outage stays silent; a lost sign-in does not heal by itself. */
    fun failed(message: String, signInLost: Boolean, unavailable: Boolean, state: AlertState, now: Long): AlertOutcome {
        val since = if (state.failingSince > 0) state.failingSince else now
        val next = state.copy(failingSince = since, error = message)
        val trouble = when {
            unavailable -> null
            signInLost -> "signin" to Alert("登录已失效，余额预警已停止", listOf("打开 App 重新登录后会自动恢复。", message))
            now - since >= UNREACHABLE_SECONDS -> "unreachable" to Alert("连不上站点，余额预警暂时失效", listOf("已持续 ${Format.span(now - since)}：$message"))
            else -> null
        } ?: return AlertOutcome(next)
        val (id, alert) = trouble
        return AlertOutcome(next.copy(troubles = state.troubles + id), trouble = alert.takeIf { id !in state.troubles })
    }

    private fun lowTitle(a: BillingAccount): String =
        if ((a.balance ?: 0.0) <= 0) "${a.name} 余额已用完" else "${a.name} 余额不足：${Format.credit(a.balance)}"

    private fun lowDetail(a: BillingAccount): String = "${runway(a.runway_hours)}，近 24 小时花费 ${Format.credit(a.spent_per_day)}"

    private fun runway(hours: Double?): String = if (hours == null) "近期没有花费" else "约可用 ${Format.span((hours * 3600).toLong())}"
}
