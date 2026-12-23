package com.newapi.admin.data.api

import com.newapi.admin.data.AppJson
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.ApiToken
import com.newapi.admin.data.model.AuthBundle
import com.newapi.admin.data.model.Channel
import com.newapi.admin.data.model.LogEntry
import com.newapi.admin.data.model.LogStat
import com.newapi.admin.data.model.OptionItem
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.PricingModel
import com.newapi.admin.data.model.QuotaDataItem
import com.newapi.admin.data.model.Redemption
import com.newapi.admin.data.model.SelfUser
import com.newapi.admin.data.model.SystemStatus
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
        val body = buildJsonObject { put("username", username); put("password", password) }
        val raw = try {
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
        if (!flow.isNullOrBlank()) return LoginOutcome.TwoFactorRequired(flow)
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
        if (raw.httpStatus == 401) return ApiResult.Err("访问令牌无效", raw.code, 401)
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

    /** Generates (and rotates) the account's personal access token. */
    suspend fun generateAccessToken(): ApiResult<String> =
        client.request("GET", "/api/user/token").map { (it as? JsonPrimitive)?.contentOrNull ?: "" }

    /** Issues a short-lived security proof (2FA code) for sensitive reads such as channel keys. */
    suspend fun securityProof(scope: String, code: String): ApiResult<String> {
        val body = buildJsonObject { put("method", "2fa"); put("code", code); put("scope", scope) }
        return client.request("POST", "/api/verify", body = body).map { d ->
            (d as? JsonObject)?.get("proof_token")?.jsonPrimitive?.contentOrNull ?: ""
        }
    }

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
        val headers = if (proofToken.isNullOrBlank()) emptyMap() else mapOf("X-Security-Proof" to proofToken)
        return client.request("POST", "/api/channel/$id/key", headers = headers).map { d ->
            (d as? JsonObject)?.get("key")?.jsonPrimitive?.contentOrNull ?: (d as? JsonPrimitive)?.contentOrNull ?: ""
        }
    }

    /** Names of every model any channel currently serves (used for model pickers). */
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

    suspend fun groups(): ApiResult<List<String>> = client.get("/api/group/", ListSerializer(String.serializer()))

    // ------------------------------------------------------------------ logs & stats

    class LogQuery(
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

    suspend fun quotaData(start: Long, end: Long, username: String? = null, defaultTime: String = "day"): ApiResult<List<QuotaDataItem>> =
        client.get(
            "/api/data/", ListSerializer(QuotaDataItem.serializer()),
            mapOf("start_timestamp" to start, "end_timestamp" to end, "username" to username, "default_time" to defaultTime),
        )

    // ------------------------------------------------------------------ users

    suspend fun users(page: Int, pageSize: Int, sortBy: String? = null, sortOrder: String? = null): ApiResult<Paged<AdminUser>> =
        client.get("/api/user/", Paged.serializer(AdminUser.serializer()), mapOf("p" to page, "page_size" to pageSize, "sort_by" to sortBy, "sort_order" to sortOrder))

    suspend fun searchUsers(keyword: String, page: Int, pageSize: Int, group: String = "", role: String = "", status: String = ""): ApiResult<Paged<AdminUser>> =
        client.get(
            "/api/user/search", Paged.serializer(AdminUser.serializer()),
            mapOf("keyword" to keyword, "group" to group, "role" to role, "status" to status, "p" to page, "page_size" to pageSize),
        )

    suspend fun user(id: Int): ApiResult<AdminUser> = client.get("/api/user/$id", AdminUser.serializer())

    suspend fun createUser(username: String, displayName: String, password: String, role: Int? = null): ApiResult<Unit> {
        val body = buildJsonObject {
            put("username", username); put("display_name", displayName); put("password", password)
            if (role != null) put("role", role)
        }
        return client.postUnit("/api/user/", body)
    }

    suspend fun updateUser(user: JsonObject): ApiResult<Unit> = client.putUnit("/api/user/", user)

    /** action: promote | demote | enable | disable | delete */
    suspend fun manageUser(id: Int, action: String): ApiResult<Unit> =
        client.postUnit("/api/user/manage", buildJsonObject { put("id", id); put("action", action) })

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

    suspend fun updateOption(key: String, value: String): ApiResult<Unit> =
        client.putUnit("/api/option/", buildJsonObject { put("key", key); put("value", value) })

    // ------------------------------------------------------------------ pricing

    suspend fun pricing(): ApiResult<List<PricingModel>> = client.get("/api/pricing", ListSerializer(PricingModel.serializer()))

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
