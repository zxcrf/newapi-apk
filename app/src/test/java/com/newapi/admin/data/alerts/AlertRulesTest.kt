package com.newapi.admin.data.alerts

import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.BillingSetting
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.DayCell
import com.newapi.admin.data.model.GroupMonitorGroup
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.KeyChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRulesTest {
    private val now = 1_800_000_000L
    private val site = BillingSetting(enabled = true, low_balance_usd = 20.0, low_runway_hours = 12.0)

    private fun wallet(balance: Double?, hours: Double? = 100.0, id: Int = 1, active: Boolean = true, at: Long = now) =
        BillingAccount(id = id, name = "上游$id", balance = balance, balance_at = at, active = active, runway_hours = hours)

    private fun overview(vararg wallets: BillingAccount, keys: List<BillingKey> = emptyList(), at: Long = now) =
        BillingOverview(site, days = listOf("2026-12-24", "2026-12-23"), accounts = wallets.toList(), keys = keys, last_sync_at = at)

    private fun check(data: BillingOverview, state: AlertState = AlertState(), config: AlertConfig = AlertConfig(), at: Long = now) = AlertRules.evaluate(data, config, state, at)

    @Test
    fun `low by balance, by runway or used up, but never when unused or unreadable`() {
        val line = LowLine(20.0, 12.0)
        assertTrue(line.isLow(wallet(19.99)))
        assertFalse(line.isLow(wallet(20.0)))
        assertTrue(line.isLow(wallet(500.0, hours = 11.0)))
        assertFalse(line.isLow(wallet(500.0, hours = null)))
        assertFalse(line.isLow(wallet(1.0, active = false)))
        assertFalse(line.isLow(wallet(null, hours = null)))
        assertTrue(LowLine(0.0, 0.0).isLow(wallet(0.0, hours = 0.0)))
        assertFalse(LowLine(0.0, 0.0).isLow(wallet(0.5, hours = 1.0)))
    }

    @Test
    fun `a wallet follows the site unless it has its own line`() {
        val data = overview(wallet(30.0))
        assertNull(check(data).low)
        assertNotNull(check(data, config = AlertConfig(wallets = mapOf(1 to WalletRule(lowBalance = 50.0)))).low)
        val low = overview(wallet(5.0))
        assertNotNull(check(low).low)
        assertNull(check(low, config = AlertConfig(wallets = mapOf(1 to WalletRule(muted = true)))).low)
    }

    @Test
    fun `rings once, again when used up, and as a reminder`() {
        val first = check(overview(wallet(10.0)))
        assertNotNull(first.low)
        assertNull(check(overview(wallet(9.0)), first.state, at = now + 1800).low)
        assertNotNull(check(overview(wallet(-0.1)), first.state, at = now + 1800).low)
        val later = now + AlertRules.REMIND_SECONDS
        assertNotNull(check(overview(wallet(9.0, at = later), at = later), first.state, at = later).low)
    }

    @Test
    fun `a second wallet rings although the first was reported`() {
        val first = check(overview(wallet(10.0), wallet(90.0, id = 2)))
        val second = check(overview(wallet(10.0), wallet(10.0, id = 2)), first.state)
        assertEquals("2 个上游余额不足", second.low?.title)
    }

    @Test
    fun `hovering around the line does not ring every time, a real top-up resets it`() {
        val low = check(overview(wallet(19.0)))
        val above = check(overview(wallet(20.5)), low.state)
        assertTrue(above.clearLow)
        assertNull(check(overview(wallet(19.5)), above.state).low)
        val toppedUp = check(overview(wallet(100.0)), low.state)
        assertNotNull(check(overview(wallet(19.5)), toppedUp.state).low)
    }

    @Test
    fun `an anomaly is reported once, on its second sighting`() {
        fun data(status: String) = overview(wallet(100.0), keys = listOf(BillingKey(id = 7, channels = listOf(KeyChannel(3, "claude")), days = listOf(DayCell("2026-12-24", status = status, reasons = listOf("rate"), deviation = 3.2)))))
        val first = check(data("abnormal"))
        assertNull(first.anomaly)
        assertNull(check(data("ok"), first.state).let { check(data("abnormal"), it.state).anomaly })
        val second = check(data("abnormal"), first.state)
        assertEquals(listOf("claude 12-24：多扣 $3.20，扣费倍率与约定不符"), second.anomaly?.lines)
        assertNull(check(data("abnormal"), second.state).anomaly)
        assertNull(check(data("abnormal"), first.state, AlertConfig(anomalies = false)).anomaly)
    }

    @Test
    fun `stale readings are reported once and cleared`() {
        val late = now + 4 * 3600
        val stale = check(overview(wallet(100.0), at = late), at = late)
        assertEquals(1, stale.trouble?.lines?.size)
        assertNull(check(overview(wallet(100.0), at = late), stale.state, at = late).trouble)
        assertTrue(check(overview(wallet(100.0, at = late), at = late), stale.state, at = late).clearTrouble)
        assertTrue(check(overview(wallet(100.0)), at = late).trouble!!.lines[0].contains("4 小时没有同步"))
    }

    @Test
    fun `one failed check stays silent, the second in a row rings once`() {
        val first = AlertRules.failed("请求超时", signInLost = false, siteDown = true, AlertState(), now)
        assertNull(first.trouble)
        val second = AlertRules.failed("请求超时", false, true, first.state, now + 900)
        assertEquals("连不上站点", second.trouble!!.title)
        assertEquals(AlertRules.ROUTE_DASHBOARD, second.trouble!!.route)
        assertTrue(second.trouble!!.lines[0].contains("连续 2 次"))
        assertNull(AlertRules.failed("请求超时", false, true, second.state, now + 1800).trouble)
        val back = check(overview(wallet(100.0)), second.state)
        assertEquals(0, back.state.failures)
        assertEquals(0, back.state.failingSince)
        assertTrue(back.clearTrouble)
        // After a recovery the count starts over.
        assertNull(AlertRules.failed("请求超时", false, true, back.state, now + 3600).trouble)
    }

    @Test
    fun `a lost sign-in rings at once, unreadable balances are not called an outage`() {
        val first = AlertRules.failed("已过期", signInLost = false, siteDown = true, AlertState(), now)
        assertNotNull(AlertRules.failed("已过期", true, true, first.state, now + 60).trouble)
        val billing = AlertRules.failed("内部错误", false, siteDown = false, first.state, now + 900).trouble!!
        assertTrue(billing.title.startsWith("读不到上游余额"))
        assertEquals(AlertRules.ROUTE_UPSTREAM, billing.route)
    }

    private fun autoDisabled(id: Int, reason: String = "") =
        Channel(id = id, name = "渠道$id", status = ChannelStatus.AUTO_DISABLED, other_info = if (reason.isEmpty()) null else """{"status_reason":"$reason","status_time":$now}""")

    @Test
    fun `a newly auto-disabled channel rings once with its reason, the first look only takes stock`() {
        val start = AlertOutcome(AlertState())
        val stock = AlertRules.channels(listOf(autoDisabled(1)), AlertConfig(), start)
        assertNull(stock.channels)
        assertEquals(setOf(1), stock.state.autoDisabled)

        val next = AlertRules.channels(listOf(autoDisabled(1), autoDisabled(2, "余额不足")), AlertConfig(), AlertOutcome(stock.state))
        assertEquals("渠道被自动禁用：渠道2", next.channels!!.title)
        assertEquals(listOf("余额不足"), next.channels!!.lines)
        assertEquals("the tap lands on the disabled channels", "channels#AUTO_DISABLED", next.channels!!.route)
        assertNull(AlertRules.channels(listOf(autoDisabled(1), autoDisabled(2)), AlertConfig(), AlertOutcome(next.state)).channels)

        val healed = AlertRules.channels(emptyList(), AlertConfig(), AlertOutcome(next.state))
        assertTrue(healed.clearChannels)
        // Disabled again later: that is news again.
        assertNotNull(AlertRules.channels(listOf(autoDisabled(2)), AlertConfig(), AlertOutcome(healed.state)).channels)
    }

    @Test
    fun `switching channel alerts off forgets what was known`() {
        val known = AlertOutcome(AlertState(autoDisabled = setOf(1)))
        val off = AlertRules.channels(listOf(autoDisabled(1), autoDisabled(2)), AlertConfig(channels = false), known)
        assertNull(off.channels)
        assertNull(off.state.autoDisabled)
        assertTrue(off.clearChannels)
    }

    private fun monitor(vararg groups: Pair<String, String>) =
        GroupMonitorStatus(enabled = true, groups = groups.map { (name, status) -> GroupMonitorGroup(group = name, status = status, last_error = if (status == "down") "上游超时" else "") })

    @Test
    fun `a group going down rings once, degraded does not`() {
        val stock = AlertRules.groups(monitor("vip" to "healthy", "free" to "degraded"), AlertConfig(), AlertOutcome(AlertState()))
        assertNull(stock.groups)
        val down = AlertRules.groups(monitor("vip" to "down", "free" to "degraded"), AlertConfig(), AlertOutcome(stock.state))
        assertEquals("分组故障：vip", down.groups!!.title)
        assertEquals(listOf("vip：上游超时"), down.groups!!.lines)
        assertNull(AlertRules.groups(monitor("vip" to "down"), AlertConfig(), AlertOutcome(down.state)).groups)
        assertTrue(AlertRules.groups(monitor("vip" to "healthy"), AlertConfig(), AlertOutcome(down.state)).clearGroups)
        // A site without the monitor has nothing to report and nothing to remember.
        assertNull(AlertRules.groups(null, AlertConfig(), AlertOutcome(down.state)).state.downGroups)
    }

    @Test
    fun `an account without supplier balances keeps what it knows about channels`() {
        val state = AlertState(low = mapOf(1 to LowMark(1, now)), troubles = setOf("unreachable"), failures = 3, failingSince = now - 60, autoDisabled = setOf(4))
        val out = AlertRules.withoutBilling(state, now)
        assertTrue(out.clearLow && out.clearTrouble)
        assertTrue(out.state.low.isEmpty() && out.state.troubles.isEmpty())
        assertEquals(0, out.state.failures)
        assertEquals("", out.state.error)
        assertEquals(setOf(4), out.state.autoDisabled)
    }

    @Test
    fun `a site that stopped reconciling clears everything`() {
        val low = check(overview(wallet(1.0)))
        val off = check(overview(wallet(1.0)).copy(setting = site.copy(enabled = false)), low.state)
        assertNull(off.low)
        assertTrue(off.clearLow && off.clearTrouble)
        assertTrue(off.state.low.isEmpty())
    }
}
