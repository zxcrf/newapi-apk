package com.newapi.admin.data.alerts

import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.BillingSetting
import com.newapi.admin.data.model.DayCell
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
    fun `short outages stay silent, long ones and a lost sign-in do not`() {
        val first = AlertRules.failed("请求超时", signInLost = false, unavailable = false, AlertState(), now)
        assertNull(first.trouble)
        val long = AlertRules.failed("请求超时", false, false, first.state, now + AlertRules.UNREACHABLE_SECONDS)
        assertNotNull(long.trouble)
        assertNull(AlertRules.failed("请求超时", false, false, long.state, now + 3 * 3600).trouble)
        assertNotNull(AlertRules.failed("已过期", true, false, first.state, now + 60).trouble)
        assertNull(AlertRules.failed("没有此接口", false, true, first.state, now + 9 * 3600).trouble)
        assertEquals(0, check(overview(wallet(100.0)), long.state).state.failingSince)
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
