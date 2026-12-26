package com.newapi.admin.data.api

import com.newapi.admin.data.AppJson
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AccessTokenCatalog
import com.newapi.admin.data.model.AccessTokenList
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.AnalyticsSummary
import com.newapi.admin.data.model.ApiToken
import com.newapi.admin.data.model.AuditLog
import com.newapi.admin.data.model.AuthBundle
import com.newapi.admin.data.model.BillingDayDetail
import com.newapi.admin.data.model.BillingOverview
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.ChannelHealthStatus
import com.newapi.admin.data.model.CreatedAccessToken
import com.newapi.admin.data.model.FlowUsage
import com.newapi.admin.data.model.GroupDetail
import com.newapi.admin.data.model.GroupMonitorStatus
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.MarginWarning
import com.newapi.admin.data.model.OptionItem
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.PerfSummaryAll
import com.newapi.admin.data.model.PricingModel
import com.newapi.admin.data.model.QuotaDataItem
import com.newapi.admin.data.model.Redemption
import com.newapi.admin.data.model.SelfGroup
import com.newapi.admin.data.model.SelfUser
import com.newapi.admin.data.model.SystemStatus
import com.newapi.admin.data.model.UpstreamRateDetail
import com.newapi.admin.data.model.UpstreamRateSummary
import com.newapi.admin.data.model.UserGroupOverride
import com.newapi.admin.data.model.UserGroupOverridesData
import com.newapi.admin.data.model.VerificationMethodOption
import com.newapi.admin.data.model.VerificationRequirements
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

sealed class LoginOutcome {
    data class Success(val bundle: AuthBundle) : LoginOutcome()
    data class TwoFactorRequired(val flowToken: String) : LoginOutcome()
    data class Failure(val message: String) : LoginOutcome()
}

data class ChannelTestResult(val success: Boolean, val message: String, val timeSeconds: Double)

data class PricingGroup(val name: String, val ratio: Double, val baseRatio: Double?, val description: String)

data class PricingPage(val models: List<PricingModel>, val groups: List<PricingGroup>)

/** All dashboard endpoints used by the app, grouped by feature. */
class NewApiService(val client: ApiClient, private val store: SessionStore) {

    // ------------------------------------------------------------------ site & auth

    suspend fun status(baseUrl: String = client.baseUrl()): ApiResult<SystemStatus> {
        val raw = try {
            client.executeRaw("GET", "/api/status", auth = false, base = baseUrl)
        } catch (e: Exception) {
            return ApiResult.Err(e.message ?: "连接失败", cause = e)
        }
        if (!raw.success || raw.data == null) return ApiResult.Err(raw.message.ifBlank { "无法获取站点状态 (HTTP ${raw.httpStatus})" }, raw.code, raw.httpStatus)
        return runCatching { ApiResult.Ok(AppJson.decodeFromJsonElement(SystemStatus.serializer(), raw.data), raw.message, raw.root) as ApiResult<SystemStatus> }
            .getOrElse { ApiResult.Err("解析站点状态失败: ${it.message}") }
    }

    suspend fun login(baseUrl: String, username: String, password: String): LoginOutcome {
        val raw = try {
            val body = client.withPassword(mapOf("username" to JsonPrimitive(username)), password, baseUrl)
            client.executeRaw("POST", "/api/user/login", body = body, auth = false, base = baseUrl)
        } catch (e: Exception) {
            return LoginOutcome.Failure(e.message ?: "连接失败")
        }
        if (!raw.success) return LoginOutcome.Failure(raw.message.ifBlank { "登录失败 (HTTP ${raw.httpStatus})" })
        return parseLoginData(raw.data)
    }

    suspend fun login2fa(baseUrl: String, flowToken: String, code: String): LoginOutcome {
        val body = buildJsonObject { put("code", code); put("flow_token", flowToken) }
        val raw = try {
            client.executeRaw("POST", "/api/user/login/2fa", body = body, auth = false, base = baseUrl)
        } catch (e: Exception) {
            return LoginOutcome.Failure(e.message ?: "连接失败")
        }
        if (!raw.success) return LoginOutcome.Failure(raw.message.ifBlank { "验证失败" })
        return parseLoginData(raw.data)
    }

    private fun parseLoginData(data: JsonElement?): LoginOutcome {
        val obj = data as? JsonObject ?: return LoginOutcome.Failure("服务器未返回登录数据")
        val token = obj["access_token"]?.jsonPrimitive?.contentOrNull
        if (!token.isNullOrBlank()) {
            val bundle = runCatching { AppJson.decodeFromJsonElement(AuthBundle.serializer(), obj) }.getOrNull()
                ?: return LoginOutcome.Failure("解析登录数据失败")
            return LoginOutcome.Success(bundle)
        }
        val flow = obj["flow_token"]?.jsonPrimitive?.contentOrNull
        if (!flow.isNullOrBlank()) {
            // rc.41 challenges list the factors the account can use; the app can only complete TOTP / backup codes.
            val methods = (obj["methods"] as? JsonArray)?.mapNotNull { runCatching { AppJson.decodeFromJsonElement(VerificationMethodOption.serializer(), it) }.getOrNull() }
            if (methods != null && methods.isNotEmpty() && methods.none { it.method == "2fa" && it.available }) {
                val passkey = methods.any { it.method == "passkey" }
                return LoginOutcome.Failure(
                    if (passkey) "该账号登录需要 Passkey 验证，App 暂不支持 Passkey。请为账号开启两步验证（2FA），或改用访问令牌登录。"
                    else methods.firstOrNull { it.reason.isNotBlank() }?.reason ?: "该账号当前没有可用的二次验证方式"
                )
            }
            return LoginOutcome.TwoFactorRequired(flow)
        }
        return LoginOutcome.Failure("服务器返回了无法识别的登录响应")
    }

    /** Creates the OAuth `state` (flow token) used as CSRF protection. */
    suspend fun oauthState(baseUrl: String, provider: String): ApiResult<String> {
        val body = buildJsonObject { put("provider", provider); put("intent", "login") }
        val raw = try {
            client.executeRaw("POST", "/api/oauth/state", body = body, auth = false, base = baseUrl)
        } catch (e: Exception) {
            return ApiResult.Err(e.message ?: "连接失败", cause = e)
        }
        if (!raw.success) return ApiResult.Err(raw.message.ifBlank { "无法创建 OAuth 会话" }, raw.code, raw.httpStatus)
        val token = when (val d = raw.data) {
            is JsonPrimitive -> d.contentOrNull
            is JsonObject -> d["flow_token"]?.jsonPrimitive?.contentOrNull
            else -> null
        }
        return if (token.isNullOrBlank()) ApiResult.Err("服务器未返回 OAuth state") else ApiResult.Ok(token)
    }

    /** Completes the OAuth login by exchanging the provider callback code. */
    suspend fun oauthCallback(baseUrl: String, provider: String, code: String, state: String): LoginOutcome {
        val raw = try {
            client.executeRaw("GET", "/api/oauth/$provider", query = mapOf("code" to code, "state" to state), auth = false, base = baseUrl)
        } catch (e: Exception) {
            return LoginOutcome.Failure(e.message ?: "连接失败")
        }
        if (!raw.success) return LoginOutcome.Failure(raw.message.ifBlank { "OAuth 登录失败 (HTTP ${raw.httpStatus})" })
        return parseLoginData(raw.data)
    }

    /** Persists a successful login and switches the client into SESSION mode. */
    fun completeLogin(baseUrl: String, bundle: AuthBundle, rememberPassword: String?) {
        store.update { s ->
            s.copy(
                baseUrl = ApiClient.normalizeBaseUrl(baseUrl),
                mode = AuthMode.SESSION,
                accessToken = bundle.access_token,
                accessExpiresAt = bundle.access_expires_at,
                sid = bundle.session?.sid ?: "",
                user = bundle.user,
                username = bundle.user?.username ?: s.username,
                password = rememberPassword ?: "",
                pat = "",
            )
        }
    }

    fun completePatLogin(baseUrl: String, pat: String, user: SelfUser) {
        store.update { s ->
            s.copy(
                baseUrl = ApiClient.normalizeBaseUrl(baseUrl),
                mode = AuthMode.PAT,
                accessToken = "",
                accessExpiresAt = 0,
                sid = "",
                user = user,
                username = user.username,
                password = "",
                pat = pat,
            )
        }
    }

    /** Validates a PAT against `/api/user/self` without touching the stored session. */
    suspend fun probePat(baseUrl: String, pat: String): ApiResult<SelfUser> {
        val raw = try {
            client.executeRaw("GET", "/api/user/self", headers = mapOf("Authorization" to "Bearer $pat"), auth = false, base = baseUrl)
        } catch (e: Exception) {
            return ApiResult.Err(e.message ?: "连接失败", cause = e)
        }
        if (raw.httpStatus == 401) return ApiResult.Err(ApiClient.friendlyMessage(raw.code, "访问令牌无效"), raw.code, 401)
        if (raw.httpStatus == 403) return ApiResult.Err(ApiClient.friendlyMessage(raw.code, raw.message.ifBlank { "权限不足" }), raw.code, 403)
        if (!raw.success || raw.data == null) return ApiResult.Err(raw.message.ifBlank { "验证失败 (HTTP ${raw.httpStatus})" }, raw.code, raw.httpStatus)
        return runCatching { ApiResult.Ok(AppJson.decodeFromJsonElement(SelfUser.serializer(), raw.data)) as ApiResult<SelfUser> }
            .getOrElse { ApiResult.Err("解析用户信息失败") }
    }

    suspend fun self(): ApiResult<SelfUser> = client.get("/api/user/self", SelfUser.serializer()).also { r ->
        if (r is ApiResult.Ok) store.update { it.copy(user = r.data, username = r.data.username) }
    }

    suspend fun logout() {
        val s = store.current
        if (s.mode == AuthMode.SESSION) {
            val headers = if (s.sid.isBlank()) emptyMap() else mapOf("X-Auth-Session" to s.sid)
            runCatching { client.executeRaw("POST", "/api/user/auth/logout", headers = headers) }
        }
        client.cookieJar.clear()
        store.clearSession()
    }

    // ------------------------------------------------------------------ step-up verification (rc.41)

    /** Which factors the signed-in account may use for [scope]. */
    suspend fun verificationMethods(scope: String): ApiResult<VerificationRequirements> =
        client.get("/api/verify/methods", VerificationRequirements.serializer(), mapOf("scope" to scope))

    /**
     * Exchanges a TOTP / backup code (`method = "2fa"`) or the account password (`method = "password"`) for a
     * one-time proof bound to [scope] and [context]. The proof is valid for one minute and one request, and is
     * sent back as `X-Security-Proof`.
     */
    suspend fun verify(scope: String, context: JsonObject, method: String, secret: String, encryptPassword: Boolean): ApiResult<String> {
        val fields = mutableMapOf<String, JsonElement>("method" to JsonPrimitive(method), "scope" to JsonPrimitive(scope))
        if (context.isNotEmpty()) fields["context"] = context
        val body = when (method) {
            "password" -> if (encryptPassword) client.withPassword(fields, secret) else JsonObject(fields + ("password" to JsonPrimitive(secret)))
            else -> JsonObject(fields + ("code" to JsonPrimitive(secret.trim())))
        }
        return client.request("POST", "/api/verify", body = body).map { d ->
            (d as? JsonObject)?.get("proof_token")?.jsonPrimitive?.contentOrNull ?: ""
        }
    }

    // ------------------------------------------------------------------ scoped access tokens (rc.41, session login only)

    suspend fun accessTokens(): ApiResult<AccessTokenList> = client.get("/api/user/access_tokens", AccessTokenList.serializer())

    suspend fun accessTokenCatalog(): ApiResult<AccessTokenCatalog> = client.get("/api/user/access_tokens/catalog", AccessTokenCatalog.serializer())

    /** `expiresAt` 0 = never; otherwise at least one hour ahead. Requires an `access_token.generate` proof. */
    suspend fun createAccessToken(name: String, scopes: List<String>, expiresAt: Long, proof: String?): ApiResult<CreatedAccessToken> {
        val body = buildJsonObject {
            put("name", name)
            put("scopes", JsonArray(scopes.map { JsonPrimitive(it) }))
            put("expires_at", expiresAt)
        }
        return client.post("/api/user/access_tokens", CreatedAccessToken.serializer(), body, headers = proofHeader(proof))
    }

    suspend fun revokeAccessToken(id: Int, proof: String?): ApiResult<Unit> =
        client.delete("/api/user/access_tokens/$id", headers = proofHeader(proof)).map { }

    suspend fun revokeLegacyAccessToken(proof: String?): ApiResult<Unit> =
        client.delete("/api/user/access_tokens/legacy", headers = proofHeader(proof)).map { }

    private fun proofHeader(proof: String?): Map<String, String> =
        if (proof.isNullOrBlank()) emptyMap() else mapOf("X-Security-Proof" to proof)

    // ------------------------------------------------------------------ channels

    suspend fun channels(
        page: Int,
        pageSize: Int,
        status: String? = null,
        type: Int? = null,
        group: String? = null,
        sortBy: String? = null,
        sortOrder: String? = null,
        tagMode: Boolean = false,
    ): ApiResult<Paged<Channel>> = client.get(
        "/api/channel/", Paged.serializer(Channel.serializer()),
        mapOf(
            "p" to page, "page_size" to pageSize, "status" to status, "type" to type, "group" to group,
            "sort_by" to sortBy, "sort_order" to sortOrder, "tag_mode" to if (tagMode) "true" else null,
        ),
    )

    suspend fun searchChannels(
        keyword: String,
        page: Int,
        pageSize: Int,
        status: String? = null,
        type: Int? = null,
        group: String? = null,
        model: String? = null,
        sortBy: String? = null,
        sortOrder: String? = null,
    ): ApiResult<Paged<Channel>> = client.get(
        "/api/channel/search", Paged.serializer(Channel.serializer()),
        mapOf(
            "keyword" to keyword, "group" to group, "model" to model, "status" to status, "type" to type, "p" to page, "page_size" to pageSize,
            "sort_by" to sortBy, "sort_order" to sortOrder,
        ),
    )

    suspend fun channel(id: Int): ApiResult<Channel> = client.get("/api/channel/$id", Channel.serializer())

    /** `channel` is a JSON object with the editable fields; unknown fields are ignored server side. */
    suspend fun createChannel(channel: JsonObject, mode: String = "single", multiKeyMode: String? = null): ApiResult<Unit> {
        val body = buildJsonObject {
            put("mode", mode)
            if (multiKeyMode != null) put("multi_key_mode", multiKeyMode)
            put("channel", channel)
        }
        return client.postUnit("/api/channel/", body)
    }

    suspend fun updateChannel(channel: JsonObject): ApiResult<Unit> = client.putUnit("/api/channel/", channel)

    suspend fun updateChannelStatus(id: Int, status: Int): ApiResult<Unit> =
        client.postUnit("/api/channel/$id/status", buildJsonObject { put("status", status) })

    suspend fun deleteChannel(id: Int): ApiResult<Unit> = client.delete("/api/channel/$id").map { }

    suspend fun deleteDisabledChannels(): ApiResult<Int> = client.delete("/api/channel/disabled").map { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0 }

    suspend fun testChannel(id: Int, model: String? = null): ApiResult<ChannelTestResult> {
        val raw = try {
            client.executeRaw("GET", "/api/channel/test/$id", query = mapOf("model" to model))
        } catch (e: Exception) {
            return ApiResult.Err(e.message ?: "连接失败", cause = e)
        }
        if (raw.httpStatus == 401) return ApiResult.Err("登录已过期", raw.code, 401)
        val time = raw.root.double("time") ?: 0.0
        return ApiResult.Ok(ChannelTestResult(raw.success, raw.message, time))
    }

    suspend fun updateChannelBalance(id: Int): ApiResult<Double> {
        val raw = try {
            client.executeRaw("GET", "/api/channel/update_balance/$id")
        } catch (e: Exception) {
            return ApiResult.Err(e.message ?: "连接失败", cause = e)
        }
        if (!raw.success) return ApiResult.Err(raw.message.ifBlank { "更新余额失败" }, raw.code, raw.httpStatus)
        return ApiResult.Ok(raw.root.double("balance") ?: 0.0)
    }

    suspend fun fetchUpstreamModels(id: Int): ApiResult<List<String>> =
        client.get("/api/channel/fetch_models/$id", ListSerializer(String.serializer()))

    /** Fetch upstream models for a channel that is not saved yet. */
    suspend fun fetchModelsForDraft(type: Int, baseUrl: String, key: String): ApiResult<List<String>> {
        val body = buildJsonObject { put("type", type); put("base_url", baseUrl); put("key", key) }
        return client.post("/api/channel/fetch_models", ListSerializer(String.serializer()), body)
    }

    suspend fun copyChannel(id: Int, suffix: String = "_copy"): ApiResult<Int> =
        client.request("POST", "/api/channel/copy/$id", query = mapOf("suffix" to suffix, "reset_balance" to "true"))
            .map { (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0 }

    suspend fun channelKey(id: Int, proofToken: String?): ApiResult<String> {
        return client.request("POST", "/api/channel/$id/key", headers = proofHeader(proofToken)).map { d ->
            (d as? JsonObject)?.get("key")?.jsonPrimitive?.contentOrNull ?: (d as? JsonPrimitive)?.contentOrNull ?: ""
        }
    }

    /** Every model new-api knows of, whether or not this site serves it (used when setting up channels). */
    suspend fun knownModelNames(): ApiResult<List<String>> = client.request("GET", "/api/channel/models").map { d ->
        val arr = d as? JsonArray ?: return@map emptyList()
        arr.mapNotNull { e ->
            when (e) {
                is JsonPrimitive -> e.contentOrNull
                is JsonObject -> e["id"]?.jsonPrimitive?.contentOrNull
                else -> null
            }
        }.distinct().sorted()
    }

    /** Models the enabled channels serve right now. */
    suspend fun enabledModelNames(): ApiResult<List<String>> =
        client.get("/api/channel/models_enabled", ListSerializer(String.serializer())).map { it.filter(String::isNotBlank).distinct().sorted() }

    suspend fun groups(): ApiResult<List<String>> = client.get("/api/group/", ListSerializer(String.serializer()))

    /** Every billing group with vendor, ratio and served models (fork, admin). */
    suspend fun groupDetails(): ApiResult<List<GroupDetail>> = client.get("/api/group/details", ListSerializer(GroupDetail.serializer()))

    /** Groups the signed-in account may pick for its own API keys, with the ratio it pays. */
    suspend fun selfGroups(): ApiResult<List<SelfGroup>> = client.request("GET", "/api/user/self/groups").map { d ->
        (d as? JsonObject)?.entries?.map { (name, v) ->
            val o = v as? JsonObject
            SelfGroup(
                name = name,
                description = o.string("desc").orEmpty(),
                ratio = o.double("ratio"),
                ratioSource = o.string("ratio_source").orEmpty(),
                baseRatio = o.double("base_ratio"),
                provider = o.string("provider").orEmpty(),
            )
        }.orEmpty().sortedWith(compareBy({ it.ratio == null }, { it.ratio ?: 0.0 }, { it.name }))
    }

    // ------------------------------------------------------------------ channel cost & profit control (fork)

    suspend fun upstreamRate(channelId: Int): ApiResult<UpstreamRateDetail> =
        client.get("/api/channel/$channelId/upstream_rate", UpstreamRateDetail.serializer())

    suspend fun saveUpstreamRate(channelId: Int, config: JsonObject): ApiResult<UpstreamRateDetail> =
        client.put("/api/channel/$channelId/upstream_rate", UpstreamRateDetail.serializer(), config)

    suspend fun probeUpstreamRate(channelId: Int): ApiResult<UpstreamRateDetail> =
        client.post("/api/channel/$channelId/upstream_rate/probe", UpstreamRateDetail.serializer())

    /** Cost basis per channel plus the groups each one fails the margin floor for. */
    suspend fun upstreamRateSummaries(): ApiResult<List<UpstreamRateSummary>> =
        client.get("/api/channel/upstream_rate", ListSerializer(UpstreamRateSummary.serializer()))

    // ------------------------------------------------------------------ supplier balances & reconciliation (fork, root only)

    suspend fun upstreamOverview(days: Int): ApiResult<BillingOverview> =
        client.get("/api/upstream-billing/overview", BillingOverview.serializer(), mapOf("days" to days))

    suspend fun upstreamDayDetail(keyId: Int, day: String): ApiResult<BillingDayDetail> =
        client.get("/api/upstream-billing/detail", BillingDayDetail.serializer(), mapOf("key_id" to keyId, "day" to day))

    /** Queues a sync on the server; the overview reports `syncing` until it is done. Session logins only, as are the writes below. */
    suspend fun startUpstreamSync(): ApiResult<Unit> = client.postUnit("/api/upstream-billing/sync")

    /** Accepts the day's difference as it stands, or withdraws that. */
    suspend fun acceptUpstreamDay(keyId: Int, day: String, accepted: Boolean, note: String): ApiResult<Unit> =
        client.putUnit("/api/upstream-billing/ack", buildJsonObject { put("key_id", keyId); put("day", day); put("accepted", accepted); put("note", note) })

    /** Stores the supplier's price of [model] on that day as the known price ratio of every channel on the key. */
    suspend fun adoptUpstreamPrice(keyId: Int, day: String, model: String): ApiResult<Unit> =
        client.putUnit("/api/upstream-billing/price-ratio", buildJsonObject { put("key_id", keyId); put("day", day); put("model", model) })

    suspend fun renameUpstreamAccount(id: Int, name: String): ApiResult<Unit> =
        client.putUnit("/api/upstream-billing/account/$id", buildJsonObject { put("name", name) })

    // ------------------------------------------------------------------ logs & stats

    data class LogQuery(
        val type: Int = 0,
        val username: String = "",
        val tokenName: String = "",
        val modelName: String = "",
        val channel: Int = 0,
        val group: String = "",
        val startTimestamp: Long = 0,
        val endTimestamp: Long = 0,
        val requestId: String = "",
    ) {
        fun toParams(): Map<String, Any?> = mapOf(
            "type" to type.takeIf { it != 0 },
            "username" to username,
            "token_name" to tokenName,
            "model_name" to modelName,
            "channel" to channel.takeIf { it != 0 },
            "group" to group,
            "start_timestamp" to startTimestamp.takeIf { it > 0 },
            "end_timestamp" to endTimestamp.takeIf { it > 0 },
            "request_id" to requestId,
        )
    }

    suspend fun logs(query: LogQuery, page: Int, pageSize: Int): ApiResult<Paged<LogEntry>> =
        client.get("/api/log/", Paged.serializer(LogEntry.serializer()), query.toParams() + mapOf("p" to page, "page_size" to pageSize))

    suspend fun logStat(query: LogQuery): ApiResult<LogStat> = client.get("/api/log/stat", LogStat.serializer(), query.toParams())

    /**
     * Login / security / management events (rc.41 moved them out of `/api/log/`).
     * category: login | security | operation | access_token
     */
    suspend fun auditLogs(category: String, username: String, start: Long, end: Long, requestId: String, page: Int, pageSize: Int): ApiResult<Paged<AuditLog>> =
        client.get(
            "/api/audit", Paged.serializer(AuditLog.serializer()),
            mapOf(
                "category" to category, "username" to username, "request_id" to requestId,
                "start_timestamp" to start.takeIf { it > 0 }, "end_timestamp" to end.takeIf { it > 0 },
                "p" to page, "page_size" to pageSize,
            ),
        )

    /** Hourly usage aggregates (fork); available when `/api/status` reports `usage_stats_enabled`. */
    suspend fun analyticsSummary(start: Long, end: Long, granularity: String): ApiResult<AnalyticsSummary> {
        val tz = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        return client.get(
            "/api/analytics/summary/all", AnalyticsSummary.serializer(),
            mapOf("start_timestamp" to start, "end_timestamp" to end, "granularity" to granularity, "tz_offset" to tz),
        )
    }

    /** window: 90m | 24h | 7d | 30d */
    suspend fun groupMonitor(window: String): ApiResult<GroupMonitorStatus> =
        client.get("/api/group-monitor/status", GroupMonitorStatus.serializer(), mapOf("window" to window))

    /** Success rate of real requests over the last [hours] clock hours, the running one included. */
    suspend fun perfSummary(hours: Int): ApiResult<PerfSummaryAll> =
        client.get("/api/perf-metrics/summary", PerfSummaryAll.serializer(), mapOf("hours" to hours))

    /** Per-channel health from real traffic (fork, root only). */
    suspend fun channelHealth(): ApiResult<ChannelHealthStatus> =
        client.get("/api/group-monitor/channel-health", ChannelHealthStatus.serializer())

    /**
     * Hourly usage per user. `/api/data/` without a username groups by model only, so rankings and anything else
     * per user have to come from here; rows carry `username` but no model.
     */
    suspend fun usageByUser(start: Long, end: Long): ApiResult<List<QuotaDataItem>> =
        client.get("/api/data/users", ListSerializer(QuotaDataItem.serializer()), mapOf("start_timestamp" to start, "end_timestamp" to end))

    suspend fun quotaData(start: Long, end: Long, username: String? = null, defaultTime: String = "day"): ApiResult<List<QuotaDataItem>> =
        client.get(
            "/api/data/", ListSerializer(QuotaDataItem.serializer()),
            mapOf("start_timestamp" to start, "end_timestamp" to end, "username" to username, "default_time" to defaultTime),
        )

    suspend fun flowUsage(start: Long, end: Long, username: String): ApiResult<List<FlowUsage>> =
        client.get("/api/data/flow", ListSerializer(FlowUsage.serializer()), mapOf("start_timestamp" to start, "end_timestamp" to end, "username" to username))

    // ------------------------------------------------------------------ users

    suspend fun users(page: Int, pageSize: Int, sortBy: String? = null, sortOrder: String? = null): ApiResult<Paged<AdminUser>> =
        client.get("/api/user/", Paged.serializer(AdminUser.serializer()), mapOf("p" to page, "page_size" to pageSize, "sort_by" to sortBy, "sort_order" to sortOrder))

    suspend fun searchUsers(keyword: String, page: Int, pageSize: Int, group: String = "", role: String = "", status: String = ""): ApiResult<Paged<AdminUser>> =
        client.get(
            "/api/user/search", Paged.serializer(AdminUser.serializer()),
            mapOf("keyword" to keyword, "group" to group, "role" to role, "status" to status, "p" to page, "page_size" to pageSize),
        )

    suspend fun user(id: Int): ApiResult<AdminUser> = client.get("/api/user/$id", AdminUser.serializer())

    /** Creating an administrator (role >= 10) needs an `admin.user.create` proof. */
    suspend fun createUser(username: String, displayName: String, password: String, role: Int, proof: String? = null): ApiResult<Unit> {
        val body = buildJsonObject {
            put("username", username); put("display_name", displayName); put("password", password); put("role", role)
        }
        return client.postUnit("/api/user/", body, headers = proofHeader(proof))
    }

    /** A body carrying `password` needs an `admin.user.update` proof; `quota` is ignored by the server. */
    suspend fun updateUser(user: JsonObject, proof: String? = null): ApiResult<Unit> = client.putUnit("/api/user/", user, headers = proofHeader(proof))

    /** action: promote | demote | enable | disable (proof `admin.user.manage`) | delete (proof `admin.user.delete`) */
    suspend fun manageUser(id: Int, action: String, proof: String? = null): ApiResult<Unit> =
        client.postUnit("/api/user/manage", buildJsonObject { put("id", id); put("action", action) }, headers = proofHeader(proof))

    suspend fun userGroupOverrides(id: Int): ApiResult<UserGroupOverridesData> =
        client.get("/api/user/$id/group_overrides", UserGroupOverridesData.serializer())

    /** Replaces every override of the user; `force` confirms a save that breaks a group's margin floor. */
    suspend fun saveUserGroupOverrides(id: Int, overrides: List<UserGroupOverride>, force: Boolean): ApiResult<UserGroupOverridesData> {
        val body = buildJsonObject {
            put("overrides", JsonArray(overrides.map { AppJson.encodeToJsonElement(UserGroupOverride.serializer(), it) }))
        }
        return client.put("/api/user/$id/group_overrides", UserGroupOverridesData.serializer(), body, query = mapOf("force" to if (force) "1" else null))
    }

    /** mode: add | subtract | override ; value in raw quota units */
    suspend fun adjustUserQuota(id: Int, mode: String, value: Long): ApiResult<Unit> =
        client.postUnit("/api/user/manage", buildJsonObject { put("id", id); put("action", "add_quota"); put("mode", mode); put("value", value) })

    suspend fun deleteUser(id: Int): ApiResult<Unit> = client.delete("/api/user/$id").map { }

    // ------------------------------------------------------------------ tokens (API keys of the signed-in account)

    suspend fun tokens(page: Int, pageSize: Int): ApiResult<Paged<ApiToken>> =
        client.get("/api/token/", Paged.serializer(ApiToken.serializer()), mapOf("p" to page, "page_size" to pageSize))

    suspend fun searchTokens(keyword: String, page: Int, pageSize: Int): ApiResult<Paged<ApiToken>> =
        client.get("/api/token/search", Paged.serializer(ApiToken.serializer()), mapOf("keyword" to keyword, "p" to page, "page_size" to pageSize))

    suspend fun createToken(token: JsonObject): ApiResult<Unit> = client.postUnit("/api/token/", token)

    suspend fun updateToken(token: JsonObject): ApiResult<Unit> = client.putUnit("/api/token/", token)

    suspend fun setTokenStatus(id: Int, status: Int): ApiResult<Unit> =
        client.putUnit("/api/token/", buildJsonObject { put("id", id); put("status", status) }, query = mapOf("status_only" to "true"))

    suspend fun deleteToken(id: Int): ApiResult<Unit> = client.delete("/api/token/$id").map { }

    suspend fun tokenKey(id: Int): ApiResult<String> = client.request("POST", "/api/token/$id/key").map { d ->
        (d as? JsonObject)?.get("key")?.jsonPrimitive?.contentOrNull ?: (d as? JsonPrimitive)?.contentOrNull ?: ""
    }

    // ------------------------------------------------------------------ redemptions

    suspend fun redemptions(page: Int, pageSize: Int): ApiResult<Paged<Redemption>> =
        client.get("/api/redemption/", Paged.serializer(Redemption.serializer()), mapOf("p" to page, "page_size" to pageSize))

    suspend fun searchRedemptions(keyword: String, page: Int, pageSize: Int): ApiResult<Paged<Redemption>> =
        client.get("/api/redemption/search", Paged.serializer(Redemption.serializer()), mapOf("keyword" to keyword, "p" to page, "page_size" to pageSize))

    /** Returns the generated keys. */
    suspend fun createRedemptions(name: String, quota: Long, count: Int, expiredTime: Long = 0): ApiResult<List<String>> {
        val body = buildJsonObject { put("name", name); put("quota", quota); put("count", count); put("expired_time", expiredTime) }
        return client.post("/api/redemption/", ListSerializer(String.serializer()), body)
    }

    suspend fun setRedemptionStatus(id: Int, status: Int): ApiResult<Unit> =
        client.putUnit("/api/redemption/", buildJsonObject { put("id", id); put("status", status) }, query = mapOf("status_only" to "true"))

    suspend fun deleteRedemption(id: Int): ApiResult<Unit> = client.delete("/api/redemption/$id").map { }

    suspend fun deleteInvalidRedemptions(): ApiResult<Int> = client.delete("/api/redemption/invalid").map { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0 }

    // ------------------------------------------------------------------ system options (root only)

    suspend fun options(): ApiResult<List<OptionItem>> = client.get("/api/option/", ListSerializer(OptionItem.serializer()))

    /**
     * Saving `GroupRatio` / `GroupGroupRatio` may fail with code `MARGIN_BELOW_FLOOR` (warnings in `data`);
     * the save is then confirmed with `force`. A successful save can still carry `margin_warnings`.
     */
    suspend fun updateOption(key: String, value: String, force: Boolean = false): ApiResult<List<MarginWarning>> =
        client.request("PUT", "/api/option/", query = mapOf("force" to if (force) "1" else null), body = buildJsonObject { put("key", key); put("value", value) })
            .let { r ->
                when (r) {
                    is ApiResult.Ok -> ApiResult.Ok(marginWarnings(r.root?.get("margin_warnings")), r.message, r.root)
                    is ApiResult.Err -> r
                }
            }

    fun marginWarnings(element: JsonElement?): List<MarginWarning> =
        (element as? JsonArray)?.mapNotNull { runCatching { AppJson.decodeFromJsonElement(MarginWarning.serializer(), it) }.getOrNull() }.orEmpty()

    // ------------------------------------------------------------------ pricing

    /**
     * Models plus the group ratios the signed-in account pays. The endpoint puts `group_ratio`,
     * `group_base_ratio` (fork: the list ratio an exclusive ratio replaces) and `usable_group` next to `data`.
     */
    suspend fun pricing(): ApiResult<PricingPage> = when (val r = client.request("GET", "/api/pricing")) {
        is ApiResult.Err -> r
        is ApiResult.Ok -> runCatching {
            val models = AppJson.decodeFromJsonElement(ListSerializer(PricingModel.serializer()), r.data ?: JsonArray(emptyList()))
            val ratios = r.root?.get("group_ratio") as? JsonObject
            val base = r.root?.get("group_base_ratio") as? JsonObject
            val usable = r.root?.get("usable_group") as? JsonObject
            val groups = ratios?.entries?.mapNotNull { (name, v) ->
                val ratio = (v as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                PricingGroup(name, ratio, base.double(name), usable.string(name).orEmpty())
            }.orEmpty().sortedWith(compareBy({ it.ratio }, { it.name }))
            ApiResult.Ok(PricingPage(models, groups)) as ApiResult<PricingPage>
        }.getOrElse { ApiResult.Err("解析定价失败: ${it.message}") }
    }

    companion object {
        fun jsonOf(vararg pairs: Pair<String, Any?>): JsonObject = buildJsonObject {
            pairs.forEach { (k, v) ->
                when (v) {
                    null -> {}
                    is String -> put(k, v)
                    is Int -> put(k, v)
                    is Long -> put(k, v)
                    is Double -> put(k, v)
                    is Boolean -> put(k, v)
                    is JsonElement -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }
    }
}
