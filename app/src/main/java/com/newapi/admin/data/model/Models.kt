package com.newapi.admin.data.model

import kotlinx.serialization.Serializable

/**
 * Data transfer objects mirroring the new-api (v1.0.0-rc.25) dashboard JSON contract.
 * Field names intentionally follow the server's snake_case keys so the mapping stays 1:1.
 */

@Serializable
data class SystemStatus(
    val version: String = "",
    val system_name: String = "",
    val logo: String = "",
    val server_address: String = "",
    val start_time: Long = 0,
    val github_oauth: Boolean = false,
    val github_client_id: String = "",
    val password_login_enabled: Boolean = true,
    val turnstile_check: Boolean = false,
    val quota_per_unit: Double = 500000.0,
    val display_in_currency: Boolean = true,
    val quota_display_type: String = "USD",
    val usd_exchange_rate: Double = 7.0,
    val custom_currency_symbol: String = "",
    val custom_currency_exchange_rate: Double = 1.0,
    val self_use_mode_enabled: Boolean = false,
    val demo_site_enabled: Boolean = false,
    val enable_drawing: Boolean = false,
    val enable_task: Boolean = false,
    /** When true the password must be sent RSA-encrypted (see `/api/user/login/encryption-key`). */
    val password_login_encryption_enabled: Boolean = false,
    val usage_stats_enabled: Boolean = false,
    val group_monitor_enabled: Boolean = false,
    val group_monitor_interval_minutes: Int = 0,
    /** The data dashboard (`/api/data`) behind daily trends and per-user usage; null on a server that does not say. */
    val enable_data_export: Boolean? = null,
)

@Serializable
data class LoginSession(
    val sid: String = "",
    val current: Boolean = true,
    val login_method: String = "",
    val ip: String = "",
    val user_agent: String = "",
    val created_at: Long = 0,
    val last_active_at: Long = 0,
    val expires_at: Long = 0,
)

@Serializable
data class SelfUser(
    val id: Int = 0,
    val username: String = "",
    val display_name: String = "",
    val role: Int = 0,
    val status: Int = 1,
    val email: String? = null,
    val github_id: String? = null,
    val group: String = "default",
    val quota: Long = 0,
    val used_quota: Long = 0,
    val request_count: Long = 0,
    val aff_code: String? = null,
    val aff_count: Long = 0,
    val aff_quota: Long = 0,
    val aff_history_quota: Long = 0,
) {
    val isRoot: Boolean get() = role >= 100
    val isAdmin: Boolean get() = role >= 10
}

@Serializable
data class AuthBundle(
    val access_token: String = "",
    val token_type: String = "Bearer",
    val access_expires_at: Long = 0,
    val user: SelfUser? = null,
    val session: LoginSession? = null,
)

@Serializable
data class TwoFactorChallenge(
    val require_2fa: Boolean = false,
    val flow_token: String = "",
    val expires_at: Long = 0,
)

@Serializable
data class Paged<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val page_size: Int = 20,
)

@Serializable
data class ChannelInfo(
    val is_multi_key: Boolean = false,
    val multi_key_size: Int = 0,
    val multi_key_mode: String = "random",
    val multi_key_polling_index: Int = 0,
)

@Serializable
data class Channel(
    val id: Int = 0,
    val type: Int = 0,
    val key: String = "",
    val status: Int = 1,
    val name: String = "",
    val weight: Int? = null,
    val created_time: Long = 0,
    val test_time: Long = 0,
    val response_time: Long = 0,
    val base_url: String? = null,
    val other: String? = null,
    val balance: Double = 0.0,
    val balance_updated_time: Long = 0,
    val models: String = "",
    val group: String = "default",
    val used_quota: Long = 0,
    val model_mapping: String? = null,
    val status_code_mapping: String? = null,
    val priority: Long? = null,
    val auto_ban: Int? = null,
    val other_info: String? = null,
    val tag: String? = null,
    val setting: String? = null,
    val param_override: String? = null,
    val header_override: String? = null,
    val remark: String? = null,
    val max_input_tokens: Int? = null,
    val test_model: String? = null,
    val openai_organization: String? = null,
    val channel_info: ChannelInfo? = null,
    val settings: String? = null,
    /** Requests this server node currently holds on the channel (admin list only). */
    val in_flight: Int = 0,
) {
    val modelList: List<String> get() = models.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val groupList: List<String> get() = group.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Fork: per-channel concurrency limit stored as `setting.max_concurrency`; 0 = unlimited. */
    val maxConcurrency: Int
        get() = settingField(setting, "max_concurrency")?.toIntOrNull() ?: 0

    /** Why and when the server last changed the status by itself, e.g. the upstream error that got the channel disabled. */
    val statusReason: String get() = settingField(other_info, "status_reason").orEmpty()
    val statusTime: Long get() = settingField(other_info, "status_time")?.toDoubleOrNull()?.toLong() ?: 0
}

/** Reads one primitive field from a JSON object kept as a string, such as a channel's `setting` or `other_info`. */
fun settingField(setting: String?, key: String): String? = runCatching {
    val obj = com.newapi.admin.data.AppJson.parseToJsonElement(setting.orEmpty().ifBlank { "{}" }) as? kotlinx.serialization.json.JsonObject
    (obj?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content
}.getOrNull()

object ChannelStatus {
    const val ENABLED = 1
    const val MANUAL_DISABLED = 2
    const val AUTO_DISABLED = 3

    fun label(status: Int): String = when (status) {
        ENABLED -> "已启用"
        MANUAL_DISABLED -> "手动禁用"
        AUTO_DISABLED -> "自动禁用"
        else -> "未知($status)"
    }
}

@Serializable
data class LogEntry(
    val id: Long = 0,
    val user_id: Int = 0,
    val created_at: Long = 0,
    val type: Int = 0,
    val content: String = "",
    val username: String = "",
    val token_name: String = "",
    val model_name: String = "",
    val quota: Long = 0,
    val prompt_tokens: Long = 0,
    val completion_tokens: Long = 0,
    val use_time: Long = 0,
    val is_stream: Boolean = false,
    val channel: Int = 0,
    val channel_name: String? = null,
    val token_id: Int = 0,
    val group: String = "",
    val ip: String = "",
    val other: String = "",
    val request_id: String = "",
    val upstream_request_id: String = "",
)

object LogType {
    const val ALL = 0
    const val TOPUP = 1
    const val CONSUME = 2
    const val MANAGE = 3
    const val SYSTEM = 4
    const val ERROR = 5
    const val REFUND = 6
    const val LOGIN = 7

    /** App-only filter values for audit categories that have no `/api/log/` type. */
    const val SECURITY = 101
    const val TOKEN_AUDIT = 102

    fun label(type: Int): String = when (type) {
        TOPUP -> "充值"
        CONSUME -> "消费"
        MANAGE -> "管理"
        SYSTEM -> "系统"
        ERROR -> "错误"
        REFUND -> "退款"
        LOGIN -> "登录"
        SECURITY -> "安全"
        TOKEN_AUDIT -> "访问令牌"
        else -> "全部"
    }

    /**
     * Since rc.41 login, security and management events live in the audit log (`/api/audit`), not in
     * `/api/log/`; these filter values are served from there.
     */
    fun auditCategory(type: Int): String? = when (type) {
        MANAGE -> "operation"
        LOGIN -> "login"
        SECURITY -> "security"
        TOKEN_AUDIT -> "access_token"
        else -> null
    }

    val filterOptions: List<Pair<Int, String>> = listOf(
        ALL to "全部", CONSUME to "消费", ERROR to "错误", TOPUP to "充值",
        SYSTEM to "系统", REFUND to "退款", MANAGE to "管理", LOGIN to "登录",
        SECURITY to "安全", TOKEN_AUDIT to "访问令牌",
    )
}

@Serializable
data class LogStat(
    val quota: Long = 0,
    val rpm: Long = 0,
    val tpm: Long = 0,
)

@Serializable
data class QuotaDataItem(
    val id: Long = 0,
    val user_id: Int = 0,
    val username: String = "",
    val model_name: String = "",
    val created_at: Long = 0,
    val token_used: Long = 0,
    val count: Long = 0,
    val quota: Long = 0,
)

/** Usage totals of `/api/data/flow` per user, group, channel and model (and per token for the root account). */
@Serializable
data class FlowUsage(
    val use_group: String = "",
    val channel_id: Int = 0,
    val token_name: String = "",
    val model_name: String = "",
    val count: Long = 0,
)

@Serializable
data class AdminUser(
    val id: Int = 0,
    val username: String = "",
    val display_name: String = "",
    val email: String? = null,
    val quota: Long = 0,
    val used_quota: Long = 0,
    val request_count: Long = 0,
    val group: String = "default",
    val status: Int = 1,
    val role: Int = 1,
    val created_at: Long? = null,
    val last_login_at: Long? = null,
    val remark: String? = null,
    val aff_code: String? = null,
    val aff_count: Long = 0,
    val aff_quota: Long = 0,
    val github_id: String? = null,
    val inviter_id: Int? = null,
) {
    val roleLabel: String get() = UserRole.label(role)
    val isEnabled: Boolean get() = status == 1

    /** Disabled accounts the server seeds to hold names such as "admin" (model/reserved_username.go). */
    val isReservedPlaceholder: Boolean
        get() = remark == RESERVED_REMARK || aff_code?.startsWith("reserved_") == true

    companion object {
        const val RESERVED_REMARK = "reserved username placeholder"
    }
}

object UserRole {
    const val COMMON = 1
    const val ADMIN = 10
    const val ROOT = 100
    fun label(role: Int): String = when {
        role >= ROOT -> "超级管理员"
        role >= ADMIN -> "管理员"
        else -> "普通用户"
    }
}

@Serializable
data class ApiToken(
    val id: Int = 0,
    val user_id: Int = 0,
    val key: String = "",
    val status: Int = 1,
    val name: String = "",
    val created_time: Long = 0,
    val accessed_time: Long = 0,
    val expired_time: Long = -1,
    val remain_quota: Long = 0,
    val unlimited_quota: Boolean = false,
    val model_limits_enabled: Boolean = false,
    val model_limits: String = "",
    val allow_ips: String? = null,
    val used_quota: Long = 0,
    val group: String = "",
    val cross_group_retry: Boolean = false,
) {
    val isEnabled: Boolean get() = status == 1
    val isExpired: Boolean get() = expired_time > 0 && expired_time < System.currentTimeMillis() / 1000
    val isExhausted: Boolean get() = !unlimited_quota && remain_quota <= 0
}

@Serializable
data class Redemption(
    val id: Int = 0,
    val user_id: Int = 0,
    val key: String = "",
    val status: Int = 1,
    val name: String = "",
    val quota: Long = 0,
    val created_time: Long = 0,
    val redeemed_time: Long = 0,
    val used_user_id: Int = 0,
    val expired_time: Long = 0,
) {
    /** 1 = enabled, 2 = disabled, 3 = used (mirrors common.RedemptionCodeStatus*). */
    val statusLabel: String
        get() = when (status) {
            1 -> if (expired_time > 0 && expired_time < System.currentTimeMillis() / 1000) "已过期" else "未使用"
            2 -> "已禁用"
            3 -> "已使用"
            else -> "未知($status)"
        }
}

@Serializable
data class OptionItem(
    val key: String = "",
    val value: String = "",
)

@Serializable
data class PricingModel(
    val model_name: String = "",
    val description: String = "",
    val tags: String = "",
    val quota_type: Int = 0,
    val model_ratio: Double = 0.0,
    val model_price: Double = 0.0,
    val owner_by: String = "",
    val completion_ratio: Double = 0.0,
    val cache_ratio: Double? = null,
    val enable_groups: List<String> = emptyList(),
    val supported_endpoint_types: List<String> = emptyList(),
    val billing_mode: String = "",
)
