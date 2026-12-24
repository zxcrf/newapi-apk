package com.newapi.admin.data.ops

import com.newapi.admin.data.Format
import com.newapi.admin.data.alerts.AlertConfig
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelHealthStatus
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.PerfSummaryAll
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.model.VerdictStatus
import java.util.Locale

enum class AttentionLevel { BAD, WARN, INFO }

/** Where a line leads: the screen that shows the problem and lets the operator act on it. */
enum class AttentionTarget { NONE, UPSTREAM, CHANNELS, ERROR_LOGS, USERS, FOLLOWS }

data class AttentionItem(val level: AttentionLevel, val title: String, val detail: String = "", val target: AttentionTarget = AttentionTarget.NONE)

/** [checked] names what was actually looked at, so that an empty list never claims more than it knows. */
data class AttentionReport(val items: List<AttentionItem>, val checked: List<String>)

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
    /** Followed users whose balance is below the top-up agreement made with them. */
    val dueAgreements: Int? = null,
    val dataExport: Boolean? = null,
)

/** The opening screen's answer to "what needs me right now", most urgent first. */
object Attention {
    const val SUCCESS_WARN_PCT = 95.0
    const val SUCCESS_BAD_PCT = 80.0

    fun build(input: AttentionInput, now: Long): AttentionReport {
        val items = mutableListOf<AttentionItem>()
        val checked = mutableListOf<String>()

        input.upstream?.takeIf { it.setting.enabled }?.let { data ->
            checked += "上游余额与账单"
            val watched = data.accounts.filter { !input.alertConfig.rule(it.id).muted }
            val low = watched.filter { input.alertConfig.line(it.id, data.setting).isLow(it) }.sortedBy { it.runway_hours ?: Double.MAX_VALUE }
            if (low.isNotEmpty()) {
                val empty = low.any { (it.balance ?: 0.0) <= 0 }
                items += AttentionItem(
                    if (empty || low.any { (it.runway_hours ?: Double.MAX_VALUE) < 3 }) AttentionLevel.BAD else AttentionLevel.WARN,
                    if (low.size == 1) "上游余额不足：${low[0].name}" else "${low.size} 个上游余额不足",
                    low.take(3).joinToString("；") { a ->
                        "${a.name} ${Format.credit(a.balance)}" + (a.runway_hours?.let { "，约可用 ${Format.span((it * 3600).toLong())}" } ?: "")
                    },
                    AttentionTarget.UPSTREAM,
                )
            }
            val abnormal = data.keys.sumOf { key -> key.days.count { it.status == VerdictStatus.ABNORMAL } }
            if (abnormal > 0) items += AttentionItem(AttentionLevel.WARN, "上游计费异常 $abnormal 处", "上游扣的钱和本站记录对不上，点开逐笔核对", AttentionTarget.UPSTREAM)
            if (data.sync_error.isNotBlank()) items += AttentionItem(AttentionLevel.WARN, "上游账单同步出错", data.sync_error, AttentionTarget.UPSTREAM)
        }

        input.autoDisabled?.let { list ->
            checked += "渠道状态"
            if (list.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.BAD,
                    if (list.size == 1) "渠道被自动禁用：${list[0].name}" else "${list.size} 个渠道被自动禁用",
                    list.sortedByDescending { it.statusTime }.take(3).joinToString("；") { c ->
                        (if (list.size == 1) "" else "${c.name} ") + listOfNotNull(c.statusTime.takeIf { it > 0 }?.let(Format::relative), c.statusReason.ifBlank { null }).joinToString("，")
                    },
                    AttentionTarget.CHANNELS,
                )
            }
        }

        input.health?.takeIf { it.enabled }?.let { health ->
            checked += "渠道真实失败率"
            val traffic = health.byChannel().values
            val ejected = traffic.filter { it.ejected }
            val failing = traffic.filter { !it.ejected && it.failing }.sortedByDescending { it.failurePct }
            if (ejected.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${ejected.size} 个渠道被健康路由暂停",
                    ejected.take(3).joinToString("；") { "${it.name}（失败 ${it.failures}/${it.total}）" }, AttentionTarget.CHANNELS,
                )
            }
            if (failing.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${failing.size} 个渠道失败率偏高",
                    failing.take(3).joinToString("；") { "${it.name} ${pct(it.failurePct)}（${it.failures}/${it.total}）" }, AttentionTarget.CHANNELS,
                )
            }
        }

        input.monitor?.takeIf { it.enabled }?.let { monitor ->
            checked += "分组探测"
            val down = monitor.groups.filter { it.status == "down" }
            val degraded = monitor.groups.filter { it.status == "degraded" }
            if (down.isNotEmpty()) {
                items += AttentionItem(AttentionLevel.BAD, "分组故障：${down.joinToString("、") { it.group }}", down.firstOrNull { it.last_error.isNotBlank() }?.last_error.orEmpty())
            }
            if (degraded.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "分组降级：${degraded.joinToString("、") { it.group }}",
                    degraded.take(3).joinToString("；") { "${it.group} 可用 ${pct(it.availability_pct)}" },
                )
            }
        }

        input.perf?.let { perf ->
            val summary = perf.summary ?: return@let
            checked += "请求成功率"
            if (summary.success_rate < SUCCESS_WARN_PCT) {
                val worst = perf.models.filter { it.success_rate < SUCCESS_WARN_PCT }.take(3)
                items += AttentionItem(
                    if (summary.success_rate < SUCCESS_BAD_PCT) AttentionLevel.BAD else AttentionLevel.WARN,
                    "成功率只有 ${pct(summary.success_rate)}",
                    if (worst.isEmpty()) "" else "拖后腿的模型：" + worst.joinToString("、") { "${it.model_name} ${pct(it.success_rate)}" },
                    AttentionTarget.ERROR_LOGS,
                )
            }
        }

        input.costs?.let { costs ->
            checked += "渠道利润"
            val failing = costs.filter { !it.failing_groups.isNullOrEmpty() }
            if (failing.isNotEmpty()) {
                items += AttentionItem(
                    AttentionLevel.WARN, "${failing.size} 个渠道利润不达标",
                    failing.take(3).joinToString("；") { "${it.name}（${it.failing_groups.orEmpty().take(2).joinToString("、")}）" }, AttentionTarget.CHANNELS,
                )
            }
        }

        input.risks?.let { risks ->
            checked += "用户余额与消费"
            fun names(kind: RiskKind) = risks.filter { kind in it.kinds }
            names(RiskKind.NEGATIVE).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.BAD, "${list.size} 位用户余额为负",
                    list.take(3).joinToString("；") { "${it.user.username} ${Format.quota(it.user.quota)}" }, AttentionTarget.USERS,
                )
            }
            (names(RiskKind.EMPTY) + names(RiskKind.RUNNING_OUT)).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.WARN, "${list.size} 位活跃用户快用完或已用完",
                    list.take(3).joinToString("；") { r ->
                        r.user.username + if (RiskKind.EMPTY in r.kinds) " 已用完" else " 剩 ${Format.quota(r.user.quota)}，${daysLeft(r.daysLeft)}"
                    },
                    AttentionTarget.USERS,
                )
            }
            names(RiskKind.SPIKE).takeIf { it.isNotEmpty() }?.let { list ->
                items += AttentionItem(
                    AttentionLevel.INFO, "${list.size} 位用户今日消费突增",
                    list.sortedByDescending { it.usage.today }.take(3).joinToString("；") { r ->
                        "${r.user.username} 今日 ${Format.quota(r.usage.today)}" + (r.spikeFactor?.let { "，平时的 ${String.format(Locale.US, "%.0f", it)} 倍" } ?: "，此前一周没有消费")
                    },
                    AttentionTarget.USERS,
                )
            }
        }

        input.dueAgreements?.let { due ->
            checked += "充值约定"
            if (due > 0) items += AttentionItem(AttentionLevel.WARN, "$due 位关注的用户低于约定余额", "按约定该给他们充值了", AttentionTarget.FOLLOWS)
        }

        if (input.dataExport == false) {
            items += AttentionItem(AttentionLevel.INFO, "站点没有开启数据看板", "每日趋势、模型排行和用户用量都依赖它，所以用户余额与消费这一项无法检查")
        }
        return AttentionReport(items.sortedBy { it.level.ordinal }, checked)
    }

    fun pct(v: Double): String = String.format(Locale.US, "%.1f%%", v)

    fun daysLeft(days: Double?): String = when {
        days == null -> "近期没有消费"
        days < 1 -> "不到 1 天用完"
        else -> "约 ${String.format(Locale.US, "%.1f", days)} 天用完"
    }
}
