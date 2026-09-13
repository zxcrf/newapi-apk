package com.newapi.admin.data.api

import android.util.Log
import com.newapi.admin.data.AppJson
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.auth.AuthState
import com.newapi.admin.data.auth.PersistentCookieJar
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AuthBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T, val message: String = "", val root: JsonObject? = null) : ApiResult<T>()
    data class Err(
        val message: String,
        val code: String? = null,
        val httpStatus: Int = 0,
        val cause: Throwable? = null,
    ) : ApiResult<Nothing>()

    val isOk: Boolean get() = this is Ok
    fun getOrNull(): T? = (this as? Ok)?.data
    fun errorMessage(): String = (this as? Err)?.message ?: ""
    inline fun <R> map(f: (T) -> R): ApiResult<R> = when (this) {
        is Ok -> Ok(f(data), message, root)
        is Err -> this
    }
}

/** Parsed server envelope: `{success, message, code?, data?}` plus the raw root for ad-hoc fields. */
class RawResponse(
    val httpStatus: Int,
    val success: Boolean,
    val message: String,
    val code: String?,
    val data: JsonElement?,
    val root: JsonObject?,
)

/**
 * HTTP client for the new-api dashboard API.
 *
 * Auth model (new-api >= 1.0.0-rc):
 *  - SESSION mode: short-lived JWT in `Authorization: Bearer`, rotated through
 *    `POST /api/user/auth/refresh` using the HttpOnly `new_api_refresh` cookie held in [PersistentCookieJar].
 *    The refresh endpoint validates `Origin` in secure mode, so we send the site's own origin.
 *  - PAT mode: a long-lived personal access token (`/api/user/token`) sent as a Bearer token.
 */
class ApiClient(
    private val store: SessionStore,
    val cookieJar: PersistentCookieJar,
) {
    /** Emits a human-readable reason whenever the session became unusable and the UI must show the login screen. */
    val sessionLost = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val refreshMutex = Mutex()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    val auth: AuthState get() = store.current

    fun baseUrl(): String = store.current.baseUrl

    fun origin(): String {
        val url = store.current.baseUrl.toHttpUrlOrNull() ?: return ""
        val defaultPort = (url.scheme == "https" && url.port == 443) || (url.scheme == "http" && url.port == 80)
        return if (defaultPort) "${url.scheme}://${url.host}" else "${url.scheme}://${url.host}:${url.port}"
    }

    fun buildUrl(path: String, query: Map<String, Any?> = emptyMap(), base: String = baseUrl()): HttpUrl {
        val root = normalizeBaseUrl(base).toHttpUrlOrNull() ?: throw IOException("站点地址无效: $base")
        val b = root.newBuilder().encodedPath(path.let { if (it.startsWith("/")) it else "/$it" })
        query.forEach { (k, v) ->
            if (v == null) return@forEach
            val s = v.toString()
            if (s.isEmpty()) return@forEach
            b.addQueryParameter(k, s)
        }
        return b.build()
    }

    // ---------------------------------------------------------------- typed helpers

    suspend fun <T> get(
        path: String,
        deserializer: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        auth: Boolean = true,
    ): ApiResult<T> = decode(request("GET", path, query, null, auth = auth), deserializer)

    suspend fun <T> post(
        path: String,
        deserializer: DeserializationStrategy<T>,
        body: JsonElement? = JsonObject(emptyMap()),
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        auth: Boolean = true,
    ): ApiResult<T> = decode(request("POST", path, query, body, headers, auth), deserializer)

    suspend fun <T> put(
        path: String,
        deserializer: DeserializationStrategy<T>,
        body: JsonElement? = JsonObject(emptyMap()),
        query: Map<String, Any?> = emptyMap(),
        auth: Boolean = true,
    ): ApiResult<T> = decode(request("PUT", path, query, body, auth = auth), deserializer)

    suspend fun delete(path: String, query: Map<String, Any?> = emptyMap()): ApiResult<JsonElement?> =
        request("DELETE", path, query, null)

    /** Requests where only success/message matter. */
    suspend fun postUnit(path: String, body: JsonElement? = JsonObject(emptyMap()), query: Map<String, Any?> = emptyMap(), headers: Map<String, String> = emptyMap()): ApiResult<Unit> =
        request("POST", path, query, body, headers).map { }

    suspend fun putUnit(path: String, body: JsonElement? = JsonObject(emptyMap()), query: Map<String, Any?> = emptyMap()): ApiResult<Unit> =
        request("PUT", path, query, body).map { }

    private fun <T> decode(res: ApiResult<JsonElement?>, deserializer: DeserializationStrategy<T>): ApiResult<T> = when (res) {
        is ApiResult.Err -> res
        is ApiResult.Ok -> try {
            val element = res.data ?: JsonNull
            ApiResult.Ok(AppJson.decodeFromJsonElement(deserializer, element), res.message, res.root)
        } catch (e: Exception) {
            Log.w(TAG, "decode failed", e)
            ApiResult.Err("解析服务器响应失败: ${e.message}", cause = e)
        }
    }

    // ---------------------------------------------------------------- core request

    /**
     * Executes an authenticated request, transparently refreshing the access token when it is about to expire
     * or when the server answers 401. Returns the envelope `data` on success.
     */
    suspend fun request(
        method: String,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        headers: Map<String, String> = emptyMap(),
        auth: Boolean = true,
        allowRetry: Boolean = true,
    ): ApiResult<JsonElement?> = withContext(Dispatchers.IO) {
        if (auth) ensureFreshToken()
        val raw = try {
            executeRaw(method, path, query, body, headers, auth)
        } catch (e: IOException) {
            return@withContext ApiResult.Err(networkMessage(e), cause = e)
        } catch (e: Exception) {
            return@withContext ApiResult.Err(e.message ?: "请求失败", cause = e)
        }

        if (raw.httpStatus == 401 && auth) {
            if (allowRetry && recoverSession()) {
                return@withContext request(method, path, query, body, headers, auth, allowRetry = false)
            }
            val msg = raw.message.ifBlank { "登录已过期，请重新登录" }
            if (allowRetry) sessionLost.tryEmit(msg)
            return@withContext ApiResult.Err(msg, raw.code, raw.httpStatus)
        }
        if (raw.httpStatus == 403) {
            return@withContext ApiResult.Err(raw.message.ifBlank { "权限不足" }, raw.code, raw.httpStatus)
        }
        if (raw.success) {
            ApiResult.Ok(raw.data, raw.message, raw.root)
        } else {
            ApiResult.Err(raw.message.ifBlank { "请求失败 (HTTP ${raw.httpStatus})" }, raw.code, raw.httpStatus)
        }
    }

    /** Low level call that returns the parsed envelope without any auth recovery. */
    suspend fun executeRaw(
        method: String,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        headers: Map<String, String> = emptyMap(),
        auth: Boolean = true,
        base: String = baseUrl(),
    ): RawResponse = withContext(Dispatchers.IO) {
        val url = buildUrl(path, query, base)
        val reqBody: RequestBody? = when {
            body != null -> AppJson.encodeToString(JsonElement.serializer(), body).toRequestBody(jsonMedia)
            method == "POST" || method == "PUT" || method == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        val builder = Request.Builder().url(url).method(method, reqBody)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .header("User-Agent", USER_AGENT)
        val origin = originOf(base)
        if (origin.isNotEmpty()) {
            builder.header("Origin", origin)
            builder.header("Referer", "$origin/")
        }
        if (auth) {
            bearer()?.let { builder.header("Authorization", "Bearer $it") }
        }
        headers.forEach { (k, v) -> builder.header(k, v) }
        http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            parseEnvelope(resp.code, text)
        }
    }

    private fun bearer(): String? {
        val s = store.current
        return when (s.mode) {
            AuthMode.SESSION -> s.accessToken.ifBlank { null }
            AuthMode.PAT -> s.pat.ifBlank { null }
            AuthMode.NONE -> null
        }
    }

    private fun parseEnvelope(status: Int, text: String): RawResponse {
        val element = try {
            if (text.isBlank()) null else AppJson.parseToJsonElement(text)
        } catch (e: Exception) {
            null
        }
        val obj = element as? JsonObject
        if (obj == null) {
            val msg = if (status in 200..299) "" else "HTTP $status: ${text.take(200)}"
            return RawResponse(status, status in 200..299 && text.isBlank(), msg, null, element, null)
        }
        val success = (obj["success"] as? JsonPrimitive)?.booleanOrNull ?: (status in 200..299)
        val message = (obj["message"] as? JsonPrimitive)?.contentOrNull ?: ""
        val code = (obj["code"] as? JsonPrimitive)?.contentOrNull
        return RawResponse(status, success, message, code, obj["data"], obj)
    }

    // ---------------------------------------------------------------- session maintenance

    /** Refresh proactively when fewer than 60 s of validity remain. */
    private suspend fun ensureFreshToken() {
        val s = store.current
        if (s.mode != AuthMode.SESSION) return
        val now = System.currentTimeMillis() / 1000
        if (s.accessToken.isBlank() || s.accessExpiresAt - now < 60) {
            refreshSession()
        }
    }

    /** Try refresh, then password re-login. Returns true when a usable credential is in place again. */
    private suspend fun recoverSession(): Boolean {
        val s = store.current
        return when (s.mode) {
            AuthMode.SESSION -> {
                when (refreshSession()) {
                    RefreshOutcome.AUTHENTICATED -> true
                    RefreshOutcome.TRANSIENT -> false
                    RefreshOutcome.ANONYMOUS -> reloginWithPassword()
                }
            }
            AuthMode.PAT -> false
            AuthMode.NONE -> false
        }
    }

    enum class RefreshOutcome { AUTHENTICATED, ANONYMOUS, TRANSIENT }

    suspend fun refreshSession(): RefreshOutcome = refreshMutex.withLock {
        val before = store.current
        if (before.mode != AuthMode.SESSION) return RefreshOutcome.ANONYMOUS
        // Another caller may have refreshed while we waited on the lock.
        val now = System.currentTimeMillis() / 1000
        if (before.accessToken.isNotBlank() && before.accessExpiresAt - now >= 60) return RefreshOutcome.AUTHENTICATED
        if (!cookieJar.hasCookie(REFRESH_COOKIE)) return RefreshOutcome.ANONYMOUS

        suspend fun call(sid: String?): RawResponse {
            val headers = if (sid.isNullOrBlank()) emptyMap() else mapOf("X-Auth-Session" to sid)
            return executeRaw("POST", "/api/user/auth/refresh", headers = headers, auth = false)
        }

        var raw = try { call(before.sid) } catch (e: Exception) {
            Log.w(TAG, "refresh failed: ${e.message}")
            return RefreshOutcome.TRANSIENT
        }
        if (raw.httpStatus == 409 && raw.code == "AUTH_SESSION_MISMATCH") {
            raw = try { call(null) } catch (e: Exception) { return RefreshOutcome.TRANSIENT }
        }
        if (raw.httpStatus == 409 && raw.code == "AUTH_REFRESH_RACE") {
            kotlinx.coroutines.delay(300)
            raw = try { call(store.current.sid) } catch (e: Exception) { return RefreshOutcome.TRANSIENT }
        }
        if (raw.success && raw.data != null) {
            val bundle = runCatching { AppJson.decodeFromJsonElement(AuthBundle.serializer(), raw.data) }.getOrNull()
            if (bundle != null && bundle.access_token.isNotBlank()) {
                applyBundle(bundle)
                return RefreshOutcome.AUTHENTICATED
            }
        }
        return when {
            raw.httpStatus == 401 -> RefreshOutcome.ANONYMOUS
            raw.httpStatus == 0 || raw.httpStatus >= 500 || raw.httpStatus == 429 -> RefreshOutcome.TRANSIENT
            else -> RefreshOutcome.ANONYMOUS
        }
    }

    fun applyBundle(bundle: AuthBundle) {
        store.update { s ->
            s.copy(
                mode = AuthMode.SESSION,
                accessToken = bundle.access_token,
                accessExpiresAt = bundle.access_expires_at,
                sid = bundle.session?.sid ?: s.sid,
                user = bundle.user ?: s.user,
                username = bundle.user?.username ?: s.username,
            )
        }
    }

    private suspend fun reloginWithPassword(): Boolean {
        val s = store.current
        if (s.username.isBlank() || s.password.isBlank()) return false
        val body = JsonObject(mapOf("username" to JsonPrimitive(s.username), "password" to JsonPrimitive(s.password)))
        val raw = try {
            executeRaw("POST", "/api/user/login", body = body, auth = false)
        } catch (e: Exception) {
            return false
        }
        if (!raw.success || raw.data == null) return false
        val obj = raw.data as? JsonObject ?: return false
        if (obj["access_token"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) return false // e.g. 2FA challenge
        val bundle = runCatching { AppJson.decodeFromJsonElement(AuthBundle.serializer(), obj) }.getOrNull() ?: return false
        applyBundle(bundle)
        return true
    }

    // ---------------------------------------------------------------- misc

    private fun networkMessage(e: IOException): String {
        val m = e.message ?: e.javaClass.simpleName
        return when {
            e is java.net.UnknownHostException -> "无法解析站点域名，请检查地址和网络"
            e is java.net.SocketTimeoutException -> "请求超时"
            e is javax.net.ssl.SSLException -> "TLS 握手失败: $m"
            e is java.net.ConnectException -> "无法连接到服务器: $m"
            else -> "网络错误: $m"
        }
    }

    companion object {
        private const val TAG = "ApiClient"
        const val REFRESH_COOKIE = "new_api_refresh"
        const val USER_AGENT = "NewApiAdmin-Android/1.0"

        fun normalizeBaseUrl(input: String): String {
            var s = input.trim()
            if (s.isEmpty()) return s
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
            // Drop any path (e.g. a pasted dashboard URL) and trailing slashes.
            val url = s.toHttpUrlOrNull() ?: return s.trimEnd('/')
            val defaultPort = (url.scheme == "https" && url.port == 443) || (url.scheme == "http" && url.port == 80)
            return if (defaultPort) "${url.scheme}://${url.host}" else "${url.scheme}://${url.host}:${url.port}"
        }

        fun originOf(base: String): String = normalizeBaseUrl(base)
    }
}

/** Convenience for reading optional primitives from ad-hoc JSON roots. */
fun JsonObject?.string(key: String): String? = (this?.get(key) as? JsonPrimitive)?.contentOrNull
fun JsonObject?.double(key: String): Double? = (this?.get(key) as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
fun JsonElement?.asObjectOrNull(): JsonObject? = try { this?.jsonObject } catch (e: Exception) { null }
