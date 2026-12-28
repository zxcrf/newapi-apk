package com.newapi.admin.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * DTOs for endpoints added after v1.0.0-rc.25: step-up verification, scoped access tokens and audit logs
 * (upstream rc.41), plus the fork's group overrides, profit control, usage analytics and group monitor.
 */

// ------------------------------------------------------------------ security verification

@Serializable
data class VerificationMethodOption(
    val method: String = "",
    val available: Boolean = false,
    val reason: String = "",
)

/** `GET /api/verify/methods?scope=` */
@Serializable
data class VerificationRequirements(
    val scope: String = "",
    val methods: List<VerificationMethodOption> = emptyList(),
    val password_encryption_enabled: Boolean = false,
)

/** `GET /api/user/login/encryption-key` */
@Serializable
data class PasswordEncryptionKey(
    val enabled: Boolean = false,
    val kid: String = "",
    val public_key: String = "",
)

// ------------------------------------------------------------------ scoped access tokens

@Serializable
data class AccessTokenItem(
    val id: Int = 0,
    val name: String = "",
    val token_ref: String = "",
    val token_hint: String = "",
    val expires_at: Long = 0,
    val last_used_at: Long = 0,
    val last_used_ip: String = "",
    val created_at: Long = 0,
    val scopes: List<String> = emptyList(),
) {
    val isExpired: Boolean get() = expires_at > 0 && expires_at < System.currentTimeMillis() / 1000
}

@Serializable
data class LegacyAccessToken(
    val token_hint: String = "",
    val created_at: Long = 0,
    val last_used_at: Long = 0,
    val last_used_ip: String = "",
    val retire_at: Long = 0,
)

@Serializable
data class AccessTokenList(
    val items: List<AccessTokenItem> = emptyList(),
    val legacy: LegacyAccessToken? = null,
)

@Serializable
data class AccessTokenAction(
    val action: String = "",
    val label_key: String = "",
    val description_key: String = "",
)

@Serializable
data class AccessTokenResource(
    val resource: String = "",
    val label_key: String = "",
    val actions: List<AccessTokenAction> = emptyList(),
)

@Serializable
data class AccessTokenCatalogGroup(
    val group: String = "",
    val resources: List<AccessTokenResource> = emptyList(),
)

@Serializable
data class AccessTokenCatalog(
    val groups: List<AccessTokenCatalogGroup> = emptyList(),
    val max_tokens: Int = 20,
    val default_expiry_days: Int = 90,
)

@Serializable
data class CreatedAccessToken(
    val token: String = "",
    val item: AccessTokenItem? = null,
)

// ------------------------------------------------------------------ audit logs

/** Login, security and management events, moved out of `/api/log/` into `/api/audit`. */
@Serializable
data class AuditLog(
    val id: Long = 0,
    val user_id: Int = 0,
    val username: String = "",
    val created_at: Long = 0,
    val category: String = "",
    val action: String = "",
    val auth_method: String = "",
    val ip: String = "",
    val user_agent: String = "",
    val method: String = "",
    val route: String = "",
    val status: Int = 0,
    val success: Boolean = true,
    val request_id: String = "",
    val content: String = "",
    val other: JsonElement? = null,
)

// ------------------------------------------------------------------ profit control & group overrides

/** Returned when a ratio save leaves a group with no channel inside its margin floor. */
@Serializable
data class MarginWarning(
    val group: String = "",
    val models: List<String> = emptyList(),
    val ratio: Double = 0.0,
    val cost_cap: Double = 0.0,
    val cheapest_cost: Double = 0.0,
    val enforce_mode: String = "",
)

@Serializable
data class UserGroupOverride(
    val group: String = "",
    /** "" inherits the user group's rules; "allow" / "deny" override them. */
    val visibility: String = "",
    val ratio: Double? = null,
    val description: String = "",
)

@Serializable
data class UserGroupOverrideRow(
    val group: String = "",
    val description: String = "",
    val inherited_description: String = "",
    val in_group_ratio: Boolean = false,
    val inherited_visible: Boolean = false,
    val inherited_ratio: Double = 0.0,
    val inherited_ratio_source: String = "",
    val visible: Boolean = false,
    val ratio: Double = 0.0,
    val ratio_source: String = "",
    val override: UserGroupOverride? = null,
)

@Serializable
data class UserGroupOverridesData(
    val user_group: String = "",
    val max_ratio: Double = 1000.0,
    val auto_groups: List<String>? = null,
    val groups: List<UserGroupOverrideRow> = emptyList(),
    val margin_warnings: List<MarginWarning>? = null,
)

/** `GET /api/group/details`: every billing group with its vendor and served models. */
@Serializable
data class GroupDetail(
    val name: String = "",
    val ratio: Double = 0.0,
    val description: String = "",
    val user_selectable: Boolean = false,
    val provider: String = "",
    val models: List<String> = emptyList(),
)

/** One entry of `GET /api/user/self/groups`; `ratio` is the string "自动" for the auto group. */
data class SelfGroup(
    val name: String,
    val description: String,
    val ratio: Double?,
    val ratioSource: String,
    val baseRatio: Double?,
    val provider: String,
)

@Serializable
data class CostBasis(
    val known: Boolean = false,
    val ratio: Double = 0.0,
    val recharge_price_cny: Double = 0.0,
    val source: String = "",
    val stale: Boolean = false,
)

@Serializable
data class UpstreamRateConfig(
    val channel_id: Int = 0,
    val upstream_type: String = "",
    val rate_mode: String = "",
    val manual_ratio: Double = 0.0,
    val recharge_price_cny: Double = 0.0,
    val model_price_ratios: String = "",
    val probe_status: String = "never",
    val probed_ratio: Double = 0.0,
    val probed_at: Long = 0,
    val probe_error: String = "",
    val updated_at: Long = 0,
)

@Serializable
data class ChannelProfitVerdict(
    val group: String = "",
    /** ok | fail | unknown */
    val status: String = "",
    val cost: Double = 0.0,
    val cost_cap: Double = 0.0,
    val margin: Double = 0.0,
    val exempt: Boolean = false,
)

@Serializable
data class UpstreamRateDetail(
    val config: UpstreamRateConfig = UpstreamRateConfig(),
    val basis: CostBasis = CostBasis(),
    val default_recharge_price_cny: Double = 0.0,
    val suggested_upstream_type: String = "",
    val verdicts: List<ChannelProfitVerdict> = emptyList(),
)

/** `GET /api/channel/upstream_rate`: one row per channel with the groups it fails the margin floor for. */
@Serializable
data class UpstreamRateSummary(
    val channel_id: Int = 0,
    val name: String = "",
    val upstream_type: String = "",
    val rate_mode: String = "",
    val probe_status: String = "",
    val basis: CostBasis = CostBasis(),
    val cost: Double = 0.0,
    val failing_groups: List<String>? = null,
)

// ------------------------------------------------------------------ usage analytics

@Serializable
data class AnalyticsCounters(
    val request_count: Long = 0,
    val prompt_tokens: Long = 0,
    val completion_tokens: Long = 0,
    val cache_read_tokens: Long = 0,
    val cache_write_tokens: Long = 0,
    val quota: Long = 0,
    val use_time_seconds: Long = 0,
    val stream_count: Long = 0,
)

@Serializable
data class AnalyticsPoint(
    val ts: Long = 0,
    val request_count: Long = 0,
    val prompt_tokens: Long = 0,
    val completion_tokens: Long = 0,
    val cache_read_tokens: Long = 0,
    val quota: Long = 0,
)

@Serializable
data class AnalyticsDimension(
    val name: String = "",
    val request_count: Long = 0,
    val prompt_tokens: Long = 0,
    val completion_tokens: Long = 0,
    val cache_read_tokens: Long = 0,
    val quota: Long = 0,
)

@Serializable
data class AnalyticsSummary(
    val start: Long = 0,
    val end: Long = 0,
    val granularity: String = "day",
    val totals: AnalyticsCounters = AnalyticsCounters(),
    val series: List<AnalyticsPoint> = emptyList(),
    val by_model: List<AnalyticsDimension> = emptyList(),
    val by_group: List<AnalyticsDimension> = emptyList(),
    val by_endpoint: List<AnalyticsDimension> = emptyList(),
)

// ------------------------------------------------------------------ group monitor

@Serializable
data class GroupProbeSlot(
    val ts: Long = 0,
    val count: Int = 0,
    val ok_count: Int = 0,
    val slow_count: Int = 0,
)

@Serializable
data class GroupMonitorGroup(
    val group: String = "",
    val model: String = "",
    val provider: String = "",
    val group_ratio: Double = 0.0,
    val base_group_ratio: Double? = null,
    /** healthy | degraded | down | unknown */
    val status: String = "unknown",
    val availability_pct: Double = 0.0,
    val sample_count: Int = 0,
    val success_count: Int = 0,
    val avg_ttft_ms: Double = 0.0,
    val avg_latency_ms: Double = 0.0,
    val cache_rate_pct: Double? = null,
    val last_probe_at: Long = 0,
    val last_error: String = "",
    val strip: List<GroupProbeSlot> = emptyList(),
)

@Serializable
data class GroupMonitorStatus(
    val enabled: Boolean = false,
    val window: String = "90m",
    val interval_minutes: Int = 0,
    val generated_at: Long = 0,
    val groups: List<GroupMonitorGroup> = emptyList(),
)

// ------------------------------------------------------------------ real-traffic quality

/** Outcome of finished requests, after retries; business rejections and client cancellations are not counted. */
@Serializable
data class PerfSummary(
    val avg_latency_ms: Long = 0,
    /** Percent, 0..100. */
    val success_rate: Double = 0.0,
    val avg_tps: Double = 0.0,
)

@Serializable
data class PerfModel(
    val model_name: String = "",
    val avg_latency_ms: Long = 0,
    val success_rate: Double = 0.0,
    val avg_tps: Double = 0.0,
)

/** `GET /api/perf-metrics/summary?hours=`: models come busiest first; `summary` is null when nothing was sampled. */
@Serializable
data class PerfSummaryAll(
    val summary: PerfSummary? = null,
    val window_start: Long = 0,
    val window_end: Long = 0,
    val models: List<PerfModel> = emptyList(),
)

/** One channel and model as a group's health rule judges it, from real relay attempts and active probes. */
@Serializable
data class ChannelHealthRow(
    val group: String = "",
    val channel_id: Int = 0,
    val channel_name: String = "",
    val model: String = "",
    val total: Int = 0,
    val failures: Int = 0,
    val rate_limited: Int = 0,
    val ttft_samples: Int = 0,
    val ttft_p90_ms: Long = 0,
    val consecutive_failures: Int = 0,
    val ejected: Boolean = false,
    val ejected_until: Long = 0,
    /** How many times in a row the group has paused this channel and model; it stays above 0 for a while after they are back. */
    val ejections: Int = 0,
    val reason: String = "",
    val last_traffic: Long = 0,
    val last_probe_error: String = "",
)

@Serializable
data class ChannelHealthRule(val window_minutes: Int = 0)

/** `GET /api/group-monitor/channel-health` (fork, root): only groups with health routing switched on have rows. */
@Serializable
data class ChannelHealthStatus(
    val node: String = "",
    val enabled: Boolean = false,
    val generated_at: Long = 0,
    val rules: Map<String, ChannelHealthRule> = emptyMap(),
    val rows: List<ChannelHealthRow> = emptyList(),
)
