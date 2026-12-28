package com.newapi.admin.data.ops

import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelStatus
import com.newapi.admin.data.model.UpstreamRateSummary

/** One alert about channels, as a view of the channel tab: which channels it means and what comes first. */
enum class ChannelFocus(val label: String, val order: String, val none: String) {
    AUTO_DISABLED("被自动禁用", "最近被禁用的在前", "现在没有被自动禁用的渠道"),
    EJECTED("被路由暂停", "暂停最久的在前", "现在没有被路由暂停的渠道，近期也没有暂停过"),
    FAILING("失败率偏高", "失败率高的在前", "现在没有失败率偏高的渠道"),
    UNPROFITABLE("利润不达标", "不达标分组多的在前", "现在没有利润不达标的渠道"),
    GROUP_FAULT("故障分组的渠道", "有问题的在前", "这些分组下没有渠道"),
}

/**
 * The channels behind each channel alert. The overview counts with these and the channel tab lists with these, so the
 * number on the overview is the number of rows the tap leads to, in the same order.
 */
object ChannelAlerts {
    fun autoDisabled(channels: Collection<Channel>): List<Channel> =
        channels.filter { it.status == ChannelStatus.AUTO_DISABLED }.sortedWith(compareByDescending<Channel> { it.statusTime }.thenBy { it.id })

    /** The longest pause first: pauses double each time, so that is the channel that keeps failing. */
    fun ejected(traffic: Collection<ChannelTraffic>): List<ChannelTraffic> =
        traffic.filter { it.ejected }.sortedWith(compareByDescending<ChannelTraffic> { it.ejectedUntil }.thenBy { it.channelId })

    /** Back in rotation, but paused so recently that the server still remembers it. */
    fun recovered(traffic: Collection<ChannelTraffic>): List<ChannelTraffic> =
        traffic.filter { it.recovered }.sortedWith(compareByDescending<ChannelTraffic> { it.ejections }.thenByDescending { it.failurePct }.thenBy { it.channelId })

    fun failing(traffic: Collection<ChannelTraffic>): List<ChannelTraffic> =
        traffic.filter { !it.ejected && it.failing }.sortedWith(compareByDescending<ChannelTraffic> { it.failurePct }.thenByDescending { it.failures }.thenBy { it.channelId })

    fun unprofitable(costs: Collection<UpstreamRateSummary>): List<UpstreamRateSummary> =
        costs.filter { !it.failing_groups.isNullOrEmpty() }.sortedWith(compareByDescending<UpstreamRateSummary> { it.failing_groups.orEmpty().size }.thenBy { it.channel_id })

    /**
     * The rows of the channel tab under [focus]. A channel the alert counted but [channels] does not hold, because it
     * was deleted meanwhile or another filter hides it, is left out.
     */
    fun select(
        focus: ChannelFocus,
        channels: List<Channel>,
        traffic: Map<Int, ChannelTraffic>,
        costs: Collection<UpstreamRateSummary>,
        groups: Collection<String> = emptyList(),
    ): List<Channel> {
        val byId = channels.associateBy { it.id }
        return when (focus) {
            ChannelFocus.AUTO_DISABLED -> autoDisabled(channels)
            ChannelFocus.EJECTED -> (ejected(traffic.values) + recovered(traffic.values)).mapNotNull { byId[it.channelId] }
            ChannelFocus.FAILING -> failing(traffic.values).mapNotNull { byId[it.channelId] }
            ChannelFocus.UNPROFITABLE -> unprofitable(costs).mapNotNull { byId[it.channel_id] }
            ChannelFocus.GROUP_FAULT -> channels.filter { c -> c.groupList.any { it in groups } }
                .sortedWith(compareBy<Channel> { faultRank(it, traffic[it.id]) }.thenByDescending { it.priority ?: 0 }.thenBy { it.id })
        }
    }

    /** Within a broken group: what the server switched off first, then what fails on real requests, then the rest. */
    private fun faultRank(channel: Channel, traffic: ChannelTraffic?): Int = when {
        channel.status == ChannelStatus.AUTO_DISABLED -> 0
        channel.status != ChannelStatus.ENABLED -> 5
        traffic?.ejected == true -> 1
        traffic?.failing == true -> 2
        traffic?.recovered == true -> 3
        else -> 4
    }
}
