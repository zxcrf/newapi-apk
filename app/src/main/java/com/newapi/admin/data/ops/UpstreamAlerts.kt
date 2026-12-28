package com.newapi.admin.data.ops

import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.VerdictStatus

/** One alert about suppliers, as a view of the reconciliation screen. */
enum class UpstreamFocus { LOW, ABNORMAL, SYNC_ERROR }

/** The wallets and bills behind the supplier alerts; the overview counts with these and the screen lists with these. */
object UpstreamAlerts {
    /** Wallets below their line that the operator has not silenced, the one that runs dry first on top. */
    fun low(data: BillingOverview, config: AlertConfig): List<BillingAccount> =
        data.accounts.filter { !config.rule(it.id).muted && config.line(it.id, data.setting).isLow(it) }.sortedWith(urgency)

    /** Low as well, but silenced: not counted by the alert, and said so where the low ones are listed. */
    fun lowMuted(data: BillingOverview, config: AlertConfig): List<BillingAccount> =
        data.accounts.filter { config.rule(it.id).muted && config.line(it.id, data.setting).isLow(it) }.sortedWith(urgency)

    /** Days on which a key was billed something the site's own records do not explain. */
    fun abnormalDays(data: BillingOverview): Int = data.keys.sumOf { key -> key.days.count { it.status == VerdictStatus.ABNORMAL } }

    private val urgency = compareBy<BillingAccount>({ (it.balance ?: 0.0) > 0 }, { it.runway_hours ?: Double.MAX_VALUE }, { it.balance ?: 0.0 })
}
