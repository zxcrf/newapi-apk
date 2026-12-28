package com.newapi.admin.data.ops

import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.QuotaDataItem

/** What one user spent lately, in raw quota. [prior] covers the seven whole days before today. */
data class UserUsage(val today: Long = 0, val prior: Long = 0, val todayCount: Long = 0)

enum class RiskKind(val label: String) { NEGATIVE("余额为负"), EMPTY("已用完"), RUNNING_OUT("快用完"), SPIKE("消费突增") }

/** One alert about users, as a view of the users tab: which of the [RiskKind]s it means and what comes first. */
enum class RiskFocus(val label: String, val order: String) {
    NEGATIVE("余额为负", "欠得多的在前"),
    LOW("快用完或已用完", "已用完的在前，其后按还能用几天"),
    SPIKE("今日消费突增", "今日消费多的在前"),
}

/** A customer the operator should look at today without having picked them by hand. */
data class UserRisk(
    val user: AdminUser,
    val kinds: List<RiskKind>,
    val usage: UserUsage,
    /** Raw quota per day at the pace of the last week, today included. */
    val dailyBurn: Double,
    /** Null when the user is not spending. */
    val daysLeft: Double?,
    /** Today against an average earlier day; null without earlier spending. */
    val spikeFactor: Double?,
)

object UserRisks {
    const val WINDOW_DAYS = 7
    const val LOW_DAYS = 3.0
    const val SPIKE_FACTOR = 3.0

    /** Below these amounts in USD a user is too small to be worth a line. */
    const val MIN_WEEK_USD = 1.0
    const val MIN_SPIKE_USD = 2.0

    /**
     * The users tab's opening order: whoever spends most today first, the rest newest first. The fallback has to be a
     * Long like the amounts: a bare 0 is an Int there, and comparing the two throws.
     */
    fun byTodaySpend(users: List<AdminUser>, usage: Map<String, UserUsage>): List<AdminUser> =
        users.sortedWith(compareByDescending<AdminUser> { usage[it.username]?.today ?: 0L }.thenByDescending { it.id })

    fun windowStart(todayStart: Long): Long = todayStart - WINDOW_DAYS * 86400L

    /** Sums the hourly rows of `/api/data/users` per user name. */
    fun usage(rows: List<QuotaDataItem>, todayStart: Long): Map<String, UserUsage> {
        val from = windowStart(todayStart)
        val out = HashMap<String, UserUsage>()
        for (row in rows) {
            if (row.username.isBlank() || row.created_at < from) continue
            val u = out[row.username] ?: UserUsage()
            out[row.username] = if (row.created_at >= todayStart) u.copy(today = u.today + row.quota, todayCount = u.todayCount + row.count) else u.copy(prior = u.prior + row.quota)
        }
        return out
    }

    /**
     * The users behind one alert, worst first. The overview counts with this and the users tab lists with this, so the
     * number on the overview is the number of rows the tap leads to. [risks] is the result of [evaluate].
     */
    fun select(risks: List<UserRisk>, focus: RiskFocus): List<UserRisk> = when (focus) {
        RiskFocus.NEGATIVE -> risks.filter { RiskKind.NEGATIVE in it.kinds }.sortedBy { it.user.quota }
        // [evaluate] already puts the empty ones first and the rest by the days they have left.
        RiskFocus.LOW -> risks.filter { RiskKind.EMPTY in it.kinds || RiskKind.RUNNING_OUT in it.kinds }
        RiskFocus.SPIKE -> risks.filter { RiskKind.SPIKE in it.kinds }.sortedByDescending { it.usage.today }
    }

    /**
     * Users that are in debt, that ran dry while still active, that run dry within [LOW_DAYS] at their pace of the last
     * week, or that spend several times their usual amount today. Most urgent first.
     */
    fun evaluate(users: List<AdminUser>, usage: Map<String, UserUsage>, todayStart: Long, now: Long, quotaPerUnit: Double): List<UserRisk> {
        val days = WINDOW_DAYS + ((now - todayStart).coerceIn(0, 86400) / 86400.0)
        return users.mapNotNull { user ->
            if (!user.isEnabled || user.isReservedPlaceholder) return@mapNotNull null
            val u = usage[user.username] ?: UserUsage()
            val week = u.today + u.prior
            val burn = week / days
            val active = week >= MIN_WEEK_USD * quotaPerUnit
            val daysLeft = if (burn > 0 && user.quota > 0) user.quota / burn else null
            val usual = u.prior / WINDOW_DAYS.toDouble()
            val spike = u.today >= MIN_SPIKE_USD * quotaPerUnit && u.today >= SPIKE_FACTOR * usual
            val kinds = buildList {
                when {
                    user.quota < 0 -> add(RiskKind.NEGATIVE)
                    user.quota == 0L && active -> add(RiskKind.EMPTY)
                    active && daysLeft != null && daysLeft < LOW_DAYS -> add(RiskKind.RUNNING_OUT)
                }
                if (spike) add(RiskKind.SPIKE)
            }
            if (kinds.isEmpty()) null else UserRisk(user, kinds, u, burn, daysLeft, if (spike && usual > 0) u.today / usual else null)
        }.sortedWith(
            compareBy<UserRisk> { it.kinds.first().ordinal }
                .thenBy { if (it.kinds.first() == RiskKind.RUNNING_OUT) it.daysLeft ?: Double.MAX_VALUE else 0.0 }
                .thenByDescending { it.usage.today },
        )
    }
}
