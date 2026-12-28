package com.newapi.admin.data.auth

import com.newapi.admin.data.AppJson
import com.newapi.admin.data.FollowStore
import com.newapi.admin.data.Format
import com.newapi.admin.data.addressesAfterMove
import com.newapi.admin.data.alerts.AlertStore
import com.newapi.admin.data.alerts.UpstreamWatch
import com.newapi.admin.data.api.ApiClient
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.api.RawResponse
import com.newapi.admin.data.model.AuthBundle
import com.newapi.admin.data.model.SelfUser
import com.newapi.admin.data.otherAddresses
import com.newapi.admin.data.sameAccount
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

sealed class SiteMoveResult {
    data class Moved(val address: String) : SiteMoveResult()

    /** The app keeps using the address it had. */
    data class Failed(val message: String) : SiteMoveResult()
}

/**
 * Changes the address the signed-in site is reached under, for a site with several domains when one of them is
 * down. The sign-in stays, and so does what the device keeps for the site. Nothing here needs the old address
 * to answer.
 */
class SiteAddress(
    private val store: SessionStore,
    private val client: ApiClient,
    private val service: NewApiService,
    private val follows: FollowStore,
    private val alerts: AlertStore,
    private val watch: UpstreamWatch,
) {
    /** Other addresses this site was reached under before, newest first. */
    val others: List<String> get() = otherAddresses(known(), store.current.baseUrl)

    private fun known(): List<String> = store.getPref(PREF_ADDRESSES).lines()

    /**
     * Moves to [input] once that address has accepted the present sign-in and reported the same account. The
     * credential is sent there only after the address has answered as a new-api site. Runs to the end even when
     * the caller goes away, so a session renewed at the new address is never left behind unsaved.
     */
    suspend fun moveTo(input: String): SiteMoveResult = withContext(NonCancellable) {
        val from = store.current
        val to = ApiClient.normalizeBaseUrl(input)
        val fromUrl = from.baseUrl.toHttpUrlOrNull()
        val toUrl = to.toHttpUrlOrNull()
        if (!from.isLoggedIn || fromUrl == null) return@withContext SiteMoveResult.Failed("当前没有登录")
        if (toUrl == null) return@withContext SiteMoveResult.Failed("地址格式不正确")
        if (to == from.baseUrl) return@withContext SiteMoveResult.Failed("这就是当前地址")

        val status = when (val r = service.status(to)) {
            is ApiResult.Ok -> r.data
            is ApiResult.Err -> return@withContext SiteMoveResult.Failed(
                when {
                    r.cause is IOException -> client.networkMessage(r.cause)
                    r.httpStatus in 200..299 -> "这个地址上不是 new-api 站点"
                    else -> "新地址没有正常响应：${r.message}"
                }
            )
        }
        val result = when (from.mode) {
            AuthMode.PAT -> when (val r = service.probePat(to, from.pat)) {
                is ApiResult.Ok -> accept(from, fromUrl, to, toUrl, r.data, null)
                is ApiResult.Err -> SiteMoveResult.Failed(refusal(r, "访问令牌"))
            }
            AuthMode.SESSION -> moveSession(from, fromUrl, to, toUrl)
            AuthMode.NONE -> SiteMoveResult.Failed("当前没有登录")
        }
        if (result is SiteMoveResult.Moved) Format.applyStatus(status)
        result
    }

    /** The session lives in a cookie of the old host, so the new host gets a copy and has to renew the session with it. */
    private suspend fun moveSession(from: AuthState, fromUrl: HttpUrl, to: String, toUrl: HttpUrl): SiteMoveResult {
        val jar = client.cookieJar
        jar.copyHost(fromUrl, toUrl)
        if (!jar.hasCookie(ApiClient.REFRESH_COOKIE, toUrl)) {
            return SiteMoveResult.Failed(
                if (jar.hasCookie(ApiClient.REFRESH_COOKIE, fromUrl)) "登录会话只能经 https 传输，新地址请用 https"
                else "登录会话已过期，请重新登录后再更换地址"
            )
        }
        val result = try {
            client.renewSessionAt(to) { raw ->
                val bundle = bundleOf(raw) ?: return@renewSessionAt SiteMoveResult.Failed(refusal(ApiResult.Err(raw.message, raw.code, raw.httpStatus), "登录会话"))
                val user = bundle.user ?: service.probePat(to, bundle.access_token).getOrNull()
                    ?: return@renewSessionAt SiteMoveResult.Failed("新地址没有返回账号信息")
                accept(from, fromUrl, to, toUrl, user, bundle)
            }
        } catch (e: IOException) {
            SiteMoveResult.Failed(client.networkMessage(e))
        } catch (e: Exception) {
            SiteMoveResult.Failed(e.message ?: "请求失败")
        }
        if (result is SiteMoveResult.Failed) jar.dropHost(toUrl, keep = fromUrl)
        return result
    }

    private fun bundleOf(raw: RawResponse): AuthBundle? {
        val data = raw.data?.takeIf { raw.success } ?: return null
        return runCatching { AppJson.decodeFromJsonElement(AuthBundle.serializer(), data) }.getOrNull()?.takeIf { it.access_token.isNotBlank() }
    }

    private fun refusal(e: ApiResult.Err, credential: String): String = when {
        e.cause is IOException -> client.networkMessage(e.cause)
        e.httpStatus == 401 || e.httpStatus == 403 -> "新地址不接受当前的$credential，它可能不是同一个站点"
        else -> "新地址没有通过验证：${e.message.ifBlank { "HTTP ${e.httpStatus}" }}"
    }

    /** Switches over when [user], as the new address reports it, is the account signed in here. */
    private fun accept(from: AuthState, fromUrl: HttpUrl, to: String, toUrl: HttpUrl, user: SelfUser, bundle: AuthBundle?): SiteMoveResult {
        if (!sameAccount(from, user)) {
            val signedIn = "@${from.user?.username ?: from.username}" + (from.user?.let { "（ID ${it.id}）" } ?: "")
            return SiteMoveResult.Failed("新地址上的账号是 @${user.username}（ID ${user.id}），不是当前登录的 $signedIn")
        }
        val old = from.baseUrl
        val addresses = addressesAfterMove(known(), old, to)
        // Copy, switch, then drop: whoever watches the site's data sees it stay as it is, not vanish and come back.
        follows.copySite(old, to)
        alerts.copySite(old, to)
        watch.siteMoved(to)
        store.update { s ->
            val moved = s.copy(baseUrl = to, user = user, username = user.username)
            if (bundle == null) moved
            else moved.copy(accessToken = bundle.access_token, accessExpiresAt = bundle.access_expires_at, sid = bundle.session?.sid ?: s.sid)
        }
        follows.dropSite(old)
        alerts.dropSite(old)
        if (from.mode == AuthMode.SESSION) client.cookieJar.dropHost(fromUrl, keep = toUrl)
        store.putPref(PREF_ADDRESSES, addresses.joinToString("\n"))
        return SiteMoveResult.Moved(to)
    }

    private companion object {
        const val PREF_ADDRESSES = "site_addresses"
    }
}
