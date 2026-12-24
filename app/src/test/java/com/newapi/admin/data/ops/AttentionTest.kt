package com.newapi.admin.data.ops

import com.newapi.admin.data.AppJson
import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.alerts.WalletRule
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.BillingAccount
import com.newapi.admin.data.model.BillingKey
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.BillingSetting
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelHealthStatus
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.DayCell
import com.newapi.admin.data.model.GroupMonitorGroup
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.PerfSummaryAll
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.model.VerdictStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttentionTest {
    private val now = 1_800_000_000L
    private val site = BillingSetting(enabled = true, low_balance_usd = 20.0, low_runway_hours = 12.0)

    private fun build(input: AttentionInput) = Attention.build(input, now)

    private val health = AppJson.decodeFromString(
        ChannelHealthStatus.serializer(),
        """{"node":"n1","enabled":true,"generated_at":$now,"rules":{"vip":{"window_minutes":10,"min_samples":5}},"rows":[
            {"group":"vip","channel_id":7,"channel_name":"甲","model":"m1","total":30,"failures":12,"rate_limited":2,"ttft_samples":20,"ttft_p90_ms":1800,"ejected":true,"ejected_until":${now + 300},"reason":"error rate"},
            {"group":"vip","channel_id":7,"channel_name":"甲","model":"m2","total":10,"failures":0,"ttft_samples":0,"ttft_p90_ms":0,"ejected":false},
            {"group":"vip","channel_id":8,"channel_name":"乙","model":"m1","total":40,"failures":10,"ejected":false},
            {"group":"vip","channel_id":9,"channel_name":"丙","model":"m1","total":4,"failures":4,"ejected":false},
            {"group":"vip","channel_id":10,"channel_name":"丁","model":"m1","total":200,"failures":3,"ejected":false}]}""",
    )

    @Test
    fun `traffic is summed per channel and only judged on enough requests`() {
        val traffic = health.byChannel()
        val a = traffic.getValue(7)
        assertEquals(40, a.total)
        assertEquals(12, a.failures)
        assertEquals(2, a.rateLimited)
        assertEquals(1800, a.ttftP90Ms)
        assertTrue(a.ejected)
        assertEquals(now + 300, a.ejectedUntil)
        assertEquals("error rate", a.reason)
        assertEquals(10, a.windowMinutes)
        assertTrue(traffic.getValue(8).failing)
        assertFalse("four requests say nothing", traffic.getValue(9).troubled)
        assertFalse(traffic.getValue(10).troubled)
    }

    @Test
    fun `nothing read means nothing checked and nothing claimed`() {
        val report = build(AttentionInput())
        assertTrue(report.items.isEmpty())
        assertTrue(report.checked.isEmpty())
    }

    @Test
    fun `a healthy site lists what was checked`() {
        val report = build(
            AttentionInput(
                upstream = BillingOverview(site, accounts = listOf(BillingAccount(id = 1, name = "上游", balance = 300.0, active = true, runway_hours = 90.0))),
                autoDisabled = emptyList(), health = health.copy(rows = emptyList()), costs = emptyList(),
                monitor = GroupMonitorStatus(enabled = true, groups = listOf(GroupMonitorGroup(group = "vip", status = "healthy"))),
                perf = AppJson.decodeFromString(PerfSummaryAll.serializer(), """{"summary":{"avg_latency_ms":900,"success_rate":99.4,"avg_tps":40.5},"window_start":1,"window_end":2,"models":[]}"""),
                risks = emptyList(), dueAgreements = 0, dataExport = true,
            ),
        )
        assertTrue(report.items.isEmpty())
        assertEquals(listOf("上游余额与账单", "渠道状态", "渠道真实失败率", "分组探测", "请求成功率", "渠道利润", "用户余额与消费", "充值约定"), report.checked)
    }

    @Test
    fun `problems come worst first and lead to where they are fixed`() {
        val key = BillingKey(id = 1, days = listOf(DayCell(day = "2026-12-24", status = VerdictStatus.ABNORMAL), DayCell(day = "2026-12-23", status = VerdictStatus.OK)))
        val spender = UserRisk(AdminUser(id = 3, username = "c", quota = 500_000), listOf(RiskKind.RUNNING_OUT), UserUsage(today = 100), 400_000.0, 1.25, null)
        val debtor = UserRisk(AdminUser(id = 4, username = "d", quota = -5), listOf(RiskKind.NEGATIVE), UserUsage(), 0.0, null, null)
        val report = build(
            AttentionInput(
                upstream = BillingOverview(
                    site, keys = listOf(key),
                    accounts = listOf(BillingAccount(id = 1, name = "上游一", balance = 5.0, active = true, runway_hours = 2.0), BillingAccount(id = 2, name = "上游二", balance = 1.0, active = true, runway_hours = 1.0)),
                ),
                alertConfig = AlertConfig(wallets = mapOf(2 to WalletRule(muted = true))),
                autoDisabled = listOf(Channel(id = 5, name = "戊", status = ChannelStatus.AUTO_DISABLED, other_info = """{"status_reason":"invalid api key","status_time":${now - 60}}""")),
                health = health,
                costs = listOf(UpstreamRateSummary(channel_id = 8, name = "乙", failing_groups = listOf("vip")), UpstreamRateSummary(channel_id = 9, name = "丙")),
                monitor = GroupMonitorStatus(enabled = true, groups = listOf(GroupMonitorGroup(group = "vip", status = "down", last_error = "timeout"), GroupMonitorGroup(group = "free", status = "degraded", availability_pct = 80.0))),
                perf = AppJson.decodeFromString(
                    PerfSummaryAll.serializer(),
                    """{"summary":{"avg_latency_ms":900,"success_rate":91.25,"avg_tps":12},"window_start":1,"window_end":2,"models":[{"model_name":"m1","success_rate":62.0},{"model_name":"m2","success_rate":99.9}]}""",
                ),
                risks = listOf(debtor, spender), dueAgreements = 2, dataExport = false,
            ),
        )
        val titles = report.items.map { it.title }
        assertEquals(
            listOf(
                "上游余额不足：上游一", "渠道被自动禁用：戊", "分组故障：vip", "1 位用户余额为负",
                "上游计费异常 1 处", "1 个渠道被健康路由暂停", "1 个渠道失败率偏高", "分组降级：free", "成功率只有 91.3%", "1 个渠道利润不达标",
                "1 位活跃用户快用完或已用完", "2 位关注的用户低于约定余额", "站点没有开启数据看板",
            ),
            titles,
        )
        fun item(prefix: String) = report.items.first { it.title.startsWith(prefix) }
        assertEquals(AttentionTarget.UPSTREAM, item("上游余额不足").target)
        assertTrue(item("渠道被自动禁用").detail.contains("invalid api key"))
        assertEquals(AttentionTarget.CHANNELS, item("渠道被自动禁用").target)
        assertTrue(item("成功率").detail.contains("m1 62.0%"))
        assertFalse(item("成功率").detail.contains("m2"))
        assertEquals(AttentionTarget.ERROR_LOGS, item("成功率").target)
        assertEquals(AttentionTarget.USERS, item("1 位用户余额为负").target)
        assertTrue(item("1 位活跃用户").detail.contains("约 1.3 天用完"))
        assertEquals(AttentionTarget.FOLLOWS, item("2 位关注").target)
    }

    @Test
    fun `a site that samples no requests says nothing about success`() {
        val report = build(AttentionInput(perf = AppJson.decodeFromString(PerfSummaryAll.serializer(), """{"summary":null,"window_start":1,"window_end":2,"models":[]}""")))
        assertTrue(report.items.isEmpty())
        assertTrue(report.checked.isEmpty())
    }
}
