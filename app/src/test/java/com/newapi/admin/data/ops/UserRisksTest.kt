package com.newapi.admin.data.ops

import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.QuotaDataItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRisksTest {
    private val unit = 500_000.0
    private val today = 1_800_000_000L
    private val noon = today + 12 * 3600

    private fun usd(v: Double) = (v * unit).toLong()
    private fun user(id: Int, balance: Double, enabled: Boolean = true, remark: String? = null) =
        AdminUser(id = id, username = "u$id", quota = usd(balance), status = if (enabled) 1 else 2, remark = remark)

    private fun row(id: Int, daysAgo: Int, spent: Double, count: Long = 1) =
        QuotaDataItem(username = "u$id", created_at = today - daysAgo * 86400L + 3600, quota = usd(spent), count = count)

    /** [perDay] on each of the seven days before today, [now] today. */
    private fun steady(id: Int, perDay: Double, now: Double = 0.0) = (1..7).map { row(id, it, perDay) } + if (now > 0) listOf(row(id, 0, now)) else emptyList()

    private fun risks(users: List<AdminUser>, rows: List<QuotaDataItem>) =
        UserRisks.evaluate(users, UserRisks.usage(rows, today), today, noon, unit)

    @Test
    fun `usage splits today from the seven days before and ignores older rows`() {
        val usage = UserRisks.usage(listOf(row(1, 0, 2.0, count = 5), row(1, 1, 3.0), row(1, 7, 1.0), row(1, 8, 100.0), QuotaDataItem(created_at = today, quota = 9)), today)
        assertEquals(UserUsage(today = usd(2.0), prior = usd(4.0), todayCount = 5), usage["u1"])
        assertEquals(1, usage.size)
    }

    @Test
    fun `a spender who runs dry within three days is flagged, a slow one is not`() {
        val out = risks(listOf(user(1, 10.0), user(2, 100.0)), steady(1, 5.0, now = 2.5) + steady(2, 5.0, now = 2.5))
        assertEquals(listOf(1), out.map { it.user.id })
        assertEquals(listOf(RiskKind.RUNNING_OUT), out[0].kinds)
        // 37.5 USD over 7.5 days is 5 a day, so 10 USD last two days.
        assertEquals(2.0, out[0].daysLeft!!, 0.01)
    }

    @Test
    fun `debt always counts, an empty balance only for someone who was spending`() {
        val out = risks(listOf(user(1, -0.5), user(2, 0.0), user(3, 0.0)), steady(2, 1.0))
        assertEquals(listOf(1, 2), out.map { it.user.id })
        assertEquals(listOf(RiskKind.NEGATIVE), out[0].kinds)
        assertEquals(listOf(RiskKind.EMPTY), out[1].kinds)
    }

    @Test
    fun `today at several times the usual pace is a spike, also for a newcomer`() {
        val out = risks(listOf(user(1, 500.0), user(2, 500.0), user(3, 500.0), user(4, 500.0)), steady(1, 1.0, now = 3.5) + steady(2, 1.0, now = 2.5) + listOf(row(3, 0, 2.5), row(4, 0, 1.5)))
        assertEquals(setOf(1, 3), out.map { it.user.id }.toSet())
        assertTrue(out.all { it.kinds == listOf(RiskKind.SPIKE) })
        assertEquals(3.5, out.first { it.user.id == 1 }.spikeFactor!!, 0.01)
        assertNull(out.first { it.user.id == 3 }.spikeFactor)
    }

    @Test
    fun `small change, disabled accounts and reserved names are left out`() {
        val out = risks(
            listOf(user(1, 0.01), user(2, 1.0, enabled = false), user(3, -1.0, enabled = false, remark = AdminUser.RESERVED_REMARK)),
            steady(1, 0.1) + steady(2, 5.0),
        )
        assertTrue(out.isEmpty())
    }

    @Test
    fun `most urgent first`() {
        val out = risks(
            listOf(user(1, 500.0), user(2, 10.0), user(3, 0.0), user(4, -1.0), user(5, 2.0)),
            listOf(row(1, 0, 9.0)) + steady(2, 5.0) + steady(3, 1.0) + steady(5, 5.0),
        )
        assertEquals(listOf(4, 3, 5, 2, 1), out.map { it.user.id })
    }

    @Test
    fun `the opening order puts today's spenders first and tolerates users without usage`() {
        val users = listOf(user(1, 1.0), user(2, 1.0), user(3, 1.0), user(4, 1.0))
        val usage = mapOf("u2" to UserUsage(today = 5), "u3" to UserUsage(today = 9), "u1" to UserUsage(prior = 7))
        assertEquals(listOf(3, 2, 4, 1), UserRisks.byTodaySpend(users, usage).map { it.id })
    }

    @Test
    fun `each alert lists its own users, worst first`() {
        val out = risks(
            listOf(user(1, 500.0), user(2, 10.0), user(3, 0.0), user(4, -1.0), user(5, 2.0), user(6, -30.0)),
            listOf(row(1, 0, 9.0)) + steady(2, 5.0) + steady(3, 1.0) + steady(5, 5.0),
        )
        assertEquals("whoever owes most", listOf(6, 4), UserRisks.select(out, RiskFocus.NEGATIVE).map { it.user.id })
        assertEquals("the empty one, then by the days left", listOf(3, 5, 2), UserRisks.select(out, RiskFocus.LOW).map { it.user.id })
        assertEquals(listOf(1), UserRisks.select(out, RiskFocus.SPIKE).map { it.user.id })
        assertEquals("nobody is listed twice or dropped", out.size, RiskFocus.entries.sumOf { UserRisks.select(out, it).size })
    }
}
