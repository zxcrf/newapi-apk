package com.newapi.admin.data.model

import kotlinx.serialization.Serializable

/*
 * DTOs for the tokengo fork's supplier reconciliation (`/api/upstream-billing`, root only). Amounts are supplier
 * credits in USD and must not go through the site's display currency.
 */

object VerdictStatus {
    const val OK = "ok"
    const val EXPLAINED = "explained"
    const val ACCEPTED = "accepted"
    const val UNKNOWN = "unknown"
    const val ABNORMAL = "abnormal"

    fun label(status: String): String = when (status) {
        OK -> "误差内"
        EXPLAINED -> "原因已知"
        ACCEPTED -> "已确认"
        UNKNOWN -> "无法核对"
        ABNORMAL -> "计费异常"
        else -> status
    }
}

object VerdictReason {
    const val NOT_BILLED = "not_billed"

    fun label(reason: String): String = when (reason) {
        "rate" -> "扣费倍率与约定不符"
        "list_price" -> "上游价目与我方不同"
        "unit_price" -> "单位成本不符"
        "usage_over" -> "同样的请求，上游多计了 token"
        "usage_under" -> "上游计费少于我方用量"
        "unknown_calls" -> "有本站没有记录的调用"
        "aborted" -> "中断的请求仍被上游扣费"
        "probe_unrecorded" -> "当时的健康探测没有记录用量"
        "drift" -> "小额差异持续朝同一方向累积"
        "no_price" -> "本站没有该模型的定价"
        NOT_BILLED -> "没有当天的上游账单"
        "unreadable" -> "读取上游账单失败"
        else -> reason
    }

    fun join(reasons: List<String>): String = reasons.joinToString(" · ") { label(it) }
}

@Serializable
data class BillingSetting(
    val enabled: Boolean = false,
    val interval_minutes: Int = 15,
    val timezone: String = "",
    val tolerance_percent: Double = 3.0,
    val tolerance_usd: Double = 1.0,
    val low_balance_usd: Double = 20.0,
    val low_runway_hours: Double = 12.0,
)

/** One prepaid wallet at a supplier; several keys, and so several channels, may draw on it. */
@Serializable
data class BillingAccount(
    val id: Int = 0,
    val name: String = "",
    val domain: String = "",
    /** Null when the supplier does not reveal it. */
    val balance: Double? = null,
    val balance_at: Long = 0,
    /** False when no channel of the wallet is enabled any more. */
    val active: Boolean = false,
    val spent_today: Double = 0.0,
    val spent_per_day: Double = 0.0,
    val runway_hours: Double? = null,
    val top_up_at: Long = 0,
    val top_up: Double = 0.0,
    val drift: Double = 0.0,
    val drift_flagged: Boolean = false,
)

@Serializable
data class KeyChannel(val id: Int = 0, val name: String = "", val enabled: Boolean = false, val deleted: Boolean = false)

/** `deviation = actual - expected = usage_delta + unit_delta`. */
interface BillDifference {
    /** Empty when neither side saw any use. */
    val status: String
    val reasons: List<String>
    val actual: Double
    val expected: Double
    val deviation: Double
    val usage_delta: Double
    val unit_delta: Double
}

@Serializable
data class DayCell(
    val day: String = "",
    val requests: Long = 0,
    override val status: String = "",
    override val reasons: List<String> = emptyList(),
    override val actual: Double = 0.0,
    override val expected: Double = 0.0,
    override val deviation: Double = 0.0,
    override val usage_delta: Double = 0.0,
    override val unit_delta: Double = 0.0,
) : BillDifference

/** One supplier key, the unit suppliers bill by. */
@Serializable
data class BillingKey(
    val id: Int = 0,
    val account_id: Int = 0,
    val kind: String = "",
    val channels: List<KeyChannel> = emptyList(),
    val synced_at: Long = 0,
    val sync_error: String = "",
    val days: List<DayCell> = emptyList(),
    val total: DayCell = DayCell(),
) {
    val channelNames: String get() = channels.joinToString("、") { it.name }.ifBlank { "密钥 #$id" }

    /** Whether there is anything to show: use, a bill, or a live key that cannot be read. */
    val hasActivity: Boolean get() = days.any { it.status.isNotEmpty() } || (sync_error.isNotEmpty() && channels.any { it.enabled })
}

@Serializable
data class BillingOverview(
    val setting: BillingSetting = BillingSetting(),
    val generated_at: Long = 0,
    /** Newest day first. */
    val days: List<String> = emptyList(),
    val accounts: List<BillingAccount> = emptyList(),
    val keys: List<BillingKey> = emptyList(),
    val syncing: Boolean = false,
    val last_sync_at: Long = 0,
    val sync_error: String = "",
)

@Serializable
data class UsageSide(
    val requests: Long = 0,
    val input: Long = 0,
    val output: Long = 0,
    val cache_read: Long = 0,
    val cache_write: Long = 0,
)

@Serializable
data class ModelVerdict(
    /** Empty when the bill is not split by model. */
    val model: String = "",
    val upstream: UsageSide = UsageSide(),
    val local: UsageSide = UsageSide(),
    val probe: UsageSide = UsageSide(),
    val unmetered: Long = 0,
    val rate: Double = 0.0,
    val expected_rate: Double = 0.0,
    val list_index: Double = 0.0,
    val suggested_price_ratio: Double = 0.0,
    override val status: String = "",
    override val reasons: List<String> = emptyList(),
    override val actual: Double = 0.0,
    override val expected: Double = 0.0,
    override val deviation: Double = 0.0,
    override val usage_delta: Double = 0.0,
    override val unit_delta: Double = 0.0,
) : BillDifference

@Serializable
data class BillingDayDetail(
    val key_id: Int = 0,
    val day: String = "",
    val channels: List<KeyChannel> = emptyList(),
    val models: List<ModelVerdict> = emptyList(),
    val final: Boolean = false,
    val partial: Boolean = false,
    val billed_at: Long = 0,
    val ack_note: String = "",
    val ack_at: Long = 0,
    override val status: String = "",
    override val reasons: List<String> = emptyList(),
    override val actual: Double = 0.0,
    override val expected: Double = 0.0,
    override val deviation: Double = 0.0,
    override val usage_delta: Double = 0.0,
    override val unit_delta: Double = 0.0,
) : BillDifference
