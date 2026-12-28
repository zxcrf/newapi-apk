package com.newapi.admin.data.ops

import com.newapi.admin.data.Format
import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelHealthStatus
import com.newapi.admin.data.model.GroupMonitorGroup
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.PerfSummaryAll
import com.newapi.admin.data.model.UpstreamRateSummary
import java.util.Locale

enum class AttentionLevel { BAD, WARN, INFO }

/**
 * Where a line leads: the screen that lists exactly what the line counted, filtered and ordered for it, so the
 * operator lands on the rows behind the number instead of on a whole tab.
 */
sealed interface AttentionTarget {
    data object None : AttentionTarget
    data class Upstream(val focus: UpstreamFocus) : AttentionTarget

    /** [groups] and [note] belong to [ChannelFocus.GROUP_FAULT]: the groups whose channels are wanted, and what their probe said. */
    data class Channels(val focus: ChannelFocus, val groups: List<String> = emptyList(), val note: String = "") : AttentionTarget

    /** Error logs from [since] on, the start of the window the success rate was measured over. */
    data class ErrorLogs(val since: Long = 0) : AttentionTarget
    data class Users(val focus: RiskFocus) : AttentionTarget

    /** The followed users that are below their top-up agreement. */
    data object DueFollows : AttentionTarget

    /** The site option named [key], for those who may change it. */
    data class Setting(val key: String) : AttentionTarget
}

/** [count] is how many things the line is about, which is how many rows its target lists; 0 where nothing is counted. */
data class AttentionItem(
    val level: AttentionLevel,
    val title: String,
    val detail: String = "",
    val target: AttentionTarget = AttentionTarget.None,
    val count: Int = 0,
)

/** [checked] names what was actually looked at, so that an empty list never claims more than it knows. */
data class AttentionReport(val items: List<AttentionItem>, val checked: List<String>)

/** A followed user whose balance is below the top-up agreement made with them. All amounts in raw quota. */
data class DueAgreement(val name: String, val quota: Long, val floor: Long, val topUp: Long)

/** Everything is nullable: null means "could not be read" or "this site does not have it", never "fine". */
class AttentionInput(
    val upstream: BillingOverview? = null,
    val alertConfig: AlertConfig = AlertConfig(),
    val autoDisabled: List<Channel>? = null,
    val health: ChannelHealthStatus? = null,
    val costs: List<UpstreamRateSummary>? = null,
    val monitor: GroupMonitorStatus? = null,
    val perf: PerfSummaryAll? = null,
    val risks: List<UserRisk>? = null,
    /** Followed users whose balance is below the top-up agreement made with them, the biggest shortfall first. */
    val dueAgreements: List<DueAgreement>? = null,
    val dataExport: Boolean? = null,
    /** Only root can open the site's options, so only root is sent there. */
    val canEditOptions: Boolean = false,
)

/** The opening screen's answer to "what needs me right now", most urgent first. */
object Attention {
    const val SUCCESS_WARN_PCT = 95.0
    const val SUCCESS_BAD_PCT = 80.0

    /** A line names this many of the things it counts; the tap shows them all. */
    const val NAMED = 3
    const val DATA_EXPORT_OPTION = "DataExportEnabled"

    fun build(input: AttentionInput, now: Long): AttentionReport {
        val items = mutableListOf<AttentionItem>()
        val checked = mutableListOf<String>()

        input.upstream?.takeIf { it.setting.enabled }?.let { data ->
            checked += "上游余额与账单"
            val low = UpstreamAlerts.low(data, input.alertConfig)
            if (low.isNotEmpty()) {
                val empty = low.any { (it.balance ?: 0.0) <= 0 }
                items += AttentionItem(
                    if (empty || low.any { (it.runway_hours ?: Double.MAX_VALUE) < 3 }) AttentionLevel.BAD else AttentionLevel.WARN,
                    if (low.size == 1) "上游余额不足：${low[0].name}" else "${low.size} 个上游余额不足",
                    named(low, "个") { a ->
                        "${a.name} ${Format.credit(a.balance)}" + (a.runway_hours?.let { "，约可用 ${Format.span((it * 3600).toLong())}" } ?: "")
                    },
                    AttentionTarget.Upstream(UpstreamFocus.LOW), low.size,
                )
            }
            val abnormal = UpstreamAlerts.abnormalDays(data)
            if (abnormal > 0) {
                items += AttentionItem(AttentionLevel.WARN, "上游计费异常 $abnormal 处", "上游扣的钱和本站记录对不上，点开逐笔核对", AttentionTarget.Upstream(UpstreamFocus.ABNORMAL), abnormal)
            }
            if (data.sync_error.isNotBlank()) {
                items += AttentionItem(AttentionLevel.WARN, "上游账单同步出错", data.sync_error, AttentionTarget.Upstream(UpstreamFocus.SYNC_ERROR))
            }
        }

        input.autoDisabled?.let { all ->
            checked += "渠道状态"
            val list = ChannelAlerts.autoDisabled(all)
            if (list.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.BAD,
                    if (list.size == 1) "渠道被自动禁用：${list[0].name}" else "${list.size} 个渠道被自动禁用",
                    named(list, "个") { c ->
                        (if (list.size == 1) "" else "${c.name} ") + listOfNotNull(c.statusTime.takeIf { it > 0 }?.let(Format::relative), c.statusReason.ifBlank { null }).joinToString("，")
                    },
                    AttentionTarget.Channels(ChannelFocus.AUTO_DISABLED), list.size,
                )
            }
        }

        input.health?.takeIf { it.enabled }?.let { health ->
            checked += "渠道真实失败率"
            val traffic = health.byChannel().values
            val ejected = ChannelAlerts.ejected(traffic)
            val failing = ChannelAlerts.failing(traffic)
            if (ejected.isNotEmpty()) {
                // A paused channel starts counting from zero, so its failures say nothing here: the reason is what tripped it.
                items += AttentionItem(
                    AttentionLevel.WARN, "${ejected.size} 个渠道被健康路由暂停",
                    named(ejected, "个") { t ->
                        t.name + listOfNotNull(
                            ejectReasonText(t.reason).ifBlank { null },
                            t.ejectedUntil.takeIf { it > now }?.let { "暂停到 ${Format.hourMinute(it)}" },
                        ).takeIf { it.isNotEmpty() }?.joinToString("，", "（", "）").orEmpty()
                    },
                    AttentionTarget.Channels(ChannelFocus.EJECTED), ejected.size,
                )
            }
            if (failing.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${failing.size} 个渠道失败率偏高",
                    named(failing, "个") { "${it.name} ${pct(it.failurePct)}（${it.failures}/${it.total}）" },
                    AttentionTarget.Channels(ChannelFocus.FAILING), failing.size,
                )
            }
        }

        input.monitor?.takeIf { it.enabled }?.let { monitor ->
            checked += "分组探测"
            val down = monitor.groups.filter { it.status == "down" }.sortedBy { it.availability_pct }
            val degraded = monitor.groups.filter { it.status == "degraded" }.sortedBy { it.availability_pct }
            fun probe(g: GroupMonitorGroup) = "${g.group} 探测可用 ${pct(g.availability_pct)}" +
                (if (g.sample_count > 0) "（${g.success_count}/${g.sample_count}）" else "") + (g.last_error.ifBlank { null }?.let { "：$it" } ?: "")
            if (down.isNotEmpty()) {
                val detail = named(down, "个", ::probe)
                items += AttentionItem(
                    AttentionLevel.BAD, "分组故障：${down.joinToString("、") { it.group }}", detail,
                    AttentionTarget.Channels(ChannelFocus.GROUP_FAULT, down.map { it.group }, detail), down.size,
                )
            }
            if (degraded.isNotEmpty()) {
                val detail = named(degraded, "个", ::probe)
                items += AttentionItem(
                    AttentionLevel.WARN, "分组降级：${degraded.joinToString("、") { it.group }}", detail,
                    AttentionTarget.Channels(ChannelFocus.GROUP_FAULT, degraded.map { it.group }, detail), degraded.size,
                )
            }
        }

        input.perf?.let { perf ->
            val summary = perf.summary ?: return@let
            checked += "请求成功率"
            if (summary.success_rate < SUCCESS_WARN_PCT) {
                val worst = perf.models.filter { it.success_rate < SUCCESS_WARN_PCT }.sortedBy { it.success_rate }.take(NAMED)
                items += AttentionItem(
                    if (summary.success_rate < SUCCESS_BAD_PCT) AttentionLevel.BAD else AttentionLevel.WARN,
                    "成功率只有 ${pct(summary.success_rate)}",
                    if (worst.isEmpty()) "" else "拖后腿的模型：" + worst.joinToString("、") { "${it.model_name} ${pct(it.success_rate)}" },
                    AttentionTarget.ErrorLogs(perf.window_start),
                )
            }
        }

        input.costs?.let { costs ->
            checked += "渠道利润"
            val failing = ChannelAlerts.unprofitable(costs)
            if (failing.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${failing.size} 个渠道利润不达标",
                    named(failing, "个") { c ->
                        val groups = c.failing_groups.orEmpty()
                        "${c.name}（${groups.take(2).joinToString("、")}${if (groups.size > 2) " 等 ${groups.size} 个分组" else ""}）"
                    },
                    AttentionTarget.Channels(ChannelFocus.UNPROFITABLE), failing.size,
                )
            }
        }

        input.risks?.let { risks ->
            checked += "用户余额与消费"
            UserRisks.select(risks, RiskFocus.NEGATIVE).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.BAD, "${list.size} 位用户余额为负",
                    named(list, "位") { "${it.user.username} ${Format.quota(it.user.quota)}" }, AttentionTarget.Users(RiskFocus.NEGATIVE), list.size,
                )
            }
            UserRisks.select(risks, RiskFocus.LOW).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.WARN, "${list.size} 位活跃用户快用完或已用完",
                    named(list, "位") { r ->
                        r.user.username + if (RiskKind.EMPTY in r.kinds) " 已用完" else " 剩 ${Format.quota(r.user.quota)}，${daysLeft(r.daysLeft)}"
                    },
                    AttentionTarget.Users(RiskFocus.LOW), list.size,
                )
            }
            UserRisks.select(risks, RiskFocus.SPIKE).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.INFO, "${list.size} 位用户今日消费突增",
                    named(list, "位") { r ->
                        "${r.user.username} 今日 ${Format.quota(r.usage.today)}" + (r.spikeFactor?.let { "，平时的 ${String.format(Locale.US, "%.0f", it)} 倍" } ?: "，此前一周没有消费")
                    },
                    AttentionTarget.Users(RiskFocus.SPIKE), list.size,
                )
            }
        }

        input.dueAgreements?.let { due ->
            checked += "充值约定"
            if (due.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${due.size} 位关注的用户低于约定余额",
                    named(due, "位") { "${it.name} 剩 ${Format.quota(it.quota)}，约定低于 ${Format.quota(it.floor)} 时充 ${Format.quota(it.topUp)}" },
                    AttentionTarget.DueFollows, due.size,
                )
            }
        }

        if (input.dataExport == false) {
            items += AttentionItem(
                AttentionLevel.INFO, "站点没有开启数据看板",
                "每日趋势、模型排行和用户用量都依赖它，所以用户余额与消费这一项无法检查" + if (input.canEditOptions) "。点开到系统设置里打开它" else "。需要 root 在系统设置里打开",
                if (input.canEditOptions) AttentionTarget.Setting(DATA_EXPORT_OPTION) else AttentionTarget.None,
            )
        }
        return AttentionReport(items.sortedBy { it.level.ordinal }, checked)
    }

    /** The first few by name and how many more there are, so that a line never passes three names off as the whole list. */
    private fun <T> named(list: List<T>, unit: String, text: (T) -> String): String =
        list.take(NAMED).joinToString("；", transform = text) + if (list.size > NAMED) "；另有 ${list.size - NAMED} $unit" else ""

    fun pct(v: Double): String = String.format(Locale.US, "%.1f%%", v)

    fun daysLeft(days: Double?): String = when {
        days == null -> "近期没有消费"
        days < 1 -> "不到 1 天用完"
        else -> "约 ${String.format(Locale.US, "%.1f", days)} 天用完"
    }
}
