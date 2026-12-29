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
                risks = emptyList(), dueAgreements = emptyList(), dataExport = true,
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
                risks = listOf(debtor, spender),
                dueAgreements = listOf(DueAgreement("e", 100_000, 500_000, 2_500_000), DueAgreement("f", 400_000, 500_000, 2_500_000)), dataExport = false,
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
        // The second wallet is silenced, so it is neither named nor counted.
        assertEquals(AttentionTarget.Upstream(UpstreamFocus.LOW), item("上游余额不足").target)
        assertEquals(1, item("上游余额不足").count)
        assertEquals(AttentionTarget.Upstream(UpstreamFocus.ABNORMAL), item("上游计费异常").target)
        assertTrue(item("渠道被自动禁用").detail.contains("invalid api key"))
        assertEquals(AttentionTarget.Channels(ChannelFocus.AUTO_DISABLED), item("渠道被自动禁用").target)
        assertEquals(AttentionTarget.Channels(ChannelFocus.EJECTED), item("1 个渠道被健康路由暂停").target)
        assertEquals(AttentionTarget.Channels(ChannelFocus.FAILING), item("1 个渠道失败率偏高").target)
        assertEquals(AttentionTarget.Channels(ChannelFocus.UNPROFITABLE), item("1 个渠道利润不达标").target)
        // A broken group leads to its channels, and takes along what the probe said.
        val fault = item("分组故障").target as AttentionTarget.Channels
        assertEquals(ChannelFocus.GROUP_FAULT, fault.focus)
        assertEquals(listOf("vip"), fault.groups)
        assertTrue(fault.note.contains("timeout"))
        assertEquals(listOf("free"), (item("分组降级").target as AttentionTarget.Channels).groups)
        assertTrue(item("成功率").detail.contains("m1 62.0%"))
        assertFalse(item("成功率").detail.contains("m2"))
        assertEquals(AttentionTarget.ErrorLogs(since = 1), item("成功率").target)
        assertEquals(AttentionTarget.Users(RiskFocus.NEGATIVE), item("1 位用户余额为负").target)
        assertEquals(AttentionTarget.Users(RiskFocus.LOW), item("1 位活跃用户").target)
        assertTrue(item("1 位活跃用户").detail.contains("约 1.3 天用完"))
        assertEquals(AttentionTarget.DueFollows, item("2 位关注").target)
        assertTrue("the alert names who is due", item("2 位关注").detail.startsWith("e 剩"))
        // Only root can change the option, so nobody else is sent to it.
        assertEquals(AttentionTarget.None, item("站点没有开启数据看板").target)
    }

    @Test
    fun `every line leads somewhere for those who can act on it`() {
        val report = build(AttentionInput(dataExport = false, canEditOptions = true))
        assertEquals(AttentionTarget.Setting("DataExportEnabled"), report.items.single().target)
    }

    @Test
    fun `a paused channel is described by what tripped it, not by the counter that restarted`() {
        val paused = AppJson.decodeFromString(
            ChannelHealthStatus.serializer(),
            """{"enabled":true,"rules":{"vip":{"window_minutes":10}},"rows":[
                {"group":"vip","channel_id":600,"channel_name":"奶酪","model":"m1","total":0,"failures":0,"ejected":true,"ejected_until":${now + 240},"ejections":3,"reason":"29 consecutive failures"}]}""",
        )
        val line = build(AttentionInput(health = paused)).items.single()
        assertTrue(line.detail, line.detail.startsWith("奶酪（连续失败 29 次，暂停到 "))
        assertFalse("0/0 is the count since the pause, not why it happened", line.detail.contains("0/0"))
    }

    @Test
    fun `a channel in two groups is counted once`() {
        val shared = AppJson.decodeFromString(
            ChannelHealthStatus.serializer(),
            """{"enabled":true,"rules":{"vip":{"window_minutes":10},"pro":{"window_minutes":15}},"rows":[
                {"group":"vip","channel_id":7,"channel_name":"甲","model":"m1","total":20,"failures":5,"rate_limited":1},
                {"group":"pro","channel_id":7,"channel_name":"甲","model":"m1","total":24,"failures":6,"rate_limited":1},
                {"group":"pro","channel_id":7,"channel_name":"甲","model":"m2","total":6,"failures":0}]}""",
        )
        val t = shared.byChannel().getValue(7)
        assertEquals("the fuller window of m1 plus m2", 30, t.total)
        assertEquals(6, t.failures)
        assertEquals(1, t.rateLimited)
        assertEquals(listOf("vip", "pro"), t.groups)
    }

    @Test
    fun `the channel tab lists exactly what a channel alert counted, in the same order`() {
        val status = AppJson.decodeFromString(
            ChannelHealthStatus.serializer(),
            """{"enabled":true,"rules":{"vip":{"window_minutes":10}},"rows":[
                {"group":"vip","channel_id":1,"channel_name":"一","model":"m","total":0,"ejected":true,"ejected_until":${now + 60},"ejections":1,"reason":"3 consecutive failures"},
                {"group":"vip","channel_id":2,"channel_name":"二","model":"m","total":0,"ejected":true,"ejected_until":${now + 480},"ejections":4,"reason":"error rate 9/12"},
                {"group":"vip","channel_id":3,"channel_name":"三","model":"m","total":50,"failures":10},
                {"group":"vip","channel_id":4,"channel_name":"四","model":"m","total":50,"failures":30},
                {"group":"vip","channel_id":5,"channel_name":"五","model":"m","total":50,"failures":1,"ejections":2,"reason":"error rate 6/10"},
                {"group":"vip","channel_id":6,"channel_name":"六","model":"m","total":50,"failures":0}]}""",
        )
        val traffic = status.byChannel()
        val channels = (1..8).map { Channel(id = it, name = "c$it", group = if (it % 2 == 0) "vip" else "free", priority = it.toLong()) } +
            Channel(id = 9, name = "c9", status = ChannelStatus.AUTO_DISABLED, group = "vip", other_info = """{"status_time":${now - 600}}""") +
            Channel(id = 10, name = "c10", status = ChannelStatus.AUTO_DISABLED, other_info = """{"status_time":${now - 60}}""")
        val costs = listOf(
            UpstreamRateSummary(channel_id = 3, name = "三", failing_groups = listOf("vip")),
            UpstreamRateSummary(channel_id = 6, name = "六", failing_groups = listOf("vip", "pro", "max")),
            UpstreamRateSummary(channel_id = 7, name = "七"),
        )
        fun ids(focus: ChannelFocus, groups: List<String> = emptyList()) = ChannelAlerts.select(focus, channels, traffic, costs, groups).map { it.id }
        val report = build(AttentionInput(autoDisabled = channels, health = status, costs = costs))
        fun count(focus: ChannelFocus) = report.items.first { (it.target as? AttentionTarget.Channels)?.focus == focus }.count

        assertEquals("the one disabled last comes first", listOf(10, 9), ids(ChannelFocus.AUTO_DISABLED))
        assertEquals(2, count(ChannelFocus.AUTO_DISABLED))
        // The alert counts what is paused now; the tab adds, after those, what was paused moments ago.
        assertEquals("the longest pause first, then the one that is back", listOf(2, 1, 5), ids(ChannelFocus.EJECTED))
        assertEquals(2, count(ChannelFocus.EJECTED))
        assertEquals(listOf(4, 3), ids(ChannelFocus.FAILING))
        assertEquals(2, count(ChannelFocus.FAILING))
        assertEquals(listOf(6, 3), ids(ChannelFocus.UNPROFITABLE))
        assertEquals(2, count(ChannelFocus.UNPROFITABLE))
        assertTrue("the worst is the one named first", report.items.first { it.title.contains("失败率偏高") }.detail.startsWith("四 60.0%"))
        // Inside a broken group: switched off by the server, paused, failing, lately paused, then the rest by priority.
        assertEquals(listOf(9, 2, 4, 8, 6), ids(ChannelFocus.GROUP_FAULT, listOf("vip")))
    }

    @Test
    fun `a line names three and says how many more there are`() {
        val debtors = (1..5).map { UserRisk(AdminUser(id = it, username = "u$it", quota = -it * 1000L), listOf(RiskKind.NEGATIVE), UserUsage(today = (10 - it).toLong()), 0.0, null, null) }
        val line = build(AttentionInput(risks = debtors)).items.single()
        assertEquals(5, line.count)
        assertTrue(line.detail, line.detail.startsWith("u5 "))
        assertTrue(line.detail, line.detail.endsWith("另有 2 位"))
    }

    @Test
    fun `a site that samples no requests says nothing about success`() {
        val report = build(AttentionInput(perf = AppJson.decodeFromString(PerfSummaryAll.serializer(), """{"summary":null,"window_start":1,"window_end":2,"models":[]}""")))
        assertTrue(report.items.isEmpty())
        assertTrue(report.checked.isEmpty())
    }
}
