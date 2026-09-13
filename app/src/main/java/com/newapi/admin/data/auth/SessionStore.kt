package com.newapi.admin.data.auth

import android.content.Context
import android.content.SharedPreferences
import com.newapi.admin.data.AppJson
import com.newapi.admin.data.model.SelfUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString

enum class AuthMode { NONE, SESSION, PAT }

/** Snapshot of everything needed to talk to a site. Secrets are stored encrypted (see [KeystoreCrypto]). */
data class AuthState(
    val baseUrl: String = "",
    val mode: AuthMode = AuthMode.NONE,
    val accessToken: String = "",
    val accessExpiresAt: Long = 0,
    val sid: String = "",
    val user: SelfUser? = null,
    val username: String = "",
    /** Only kept when the user opted into "remember password" so the app can re-login silently. */
    val password: String = "",
    val pat: String = "",
) {
    val isLoggedIn: Boolean get() = mode != AuthMode.NONE && baseUrl.isNotBlank()
}

class SessionStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("newapi_session", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AuthState> = _state
    val current: AuthState get() = _state.value

    private fun secret(key: String): String = prefs.getString(key, null)?.let { KeystoreCrypto.decrypt(it) } ?: ""

    private fun load(): AuthState {
        val userJson = secret(K_USER)
        val user = runCatching { if (userJson.isBlank()) null else AppJson.decodeFromString(SelfUser.serializer(), userJson) }.getOrNull()
        return AuthState(
            baseUrl = prefs.getString(K_BASE_URL, "") ?: "",
            mode = runCatching { AuthMode.valueOf(prefs.getString(K_MODE, "NONE") ?: "NONE") }.getOrDefault(AuthMode.NONE),
            accessToken = secret(K_ACCESS_TOKEN),
            accessExpiresAt = prefs.getLong(K_ACCESS_EXPIRES, 0),
            sid = prefs.getString(K_SID, "") ?: "",
            user = user,
            username = prefs.getString(K_USERNAME, "") ?: "",
            password = secret(K_PASSWORD),
            pat = secret(K_PAT),
        )
    }

    @Synchronized
    fun update(transform: (AuthState) -> AuthState) {
        val next = transform(_state.value)
        prefs.edit()
            .putString(K_BASE_URL, next.baseUrl)
            .putString(K_MODE, next.mode.name)
            .putString(K_ACCESS_TOKEN, KeystoreCrypto.encrypt(next.accessToken))
            .putLong(K_ACCESS_EXPIRES, next.accessExpiresAt)
            .putString(K_SID, next.sid)
            .putString(K_USER, KeystoreCrypto.encrypt(next.user?.let { AppJson.encodeToString(it) } ?: ""))
            .putString(K_USERNAME, next.username)
            .putString(K_PASSWORD, KeystoreCrypto.encrypt(next.password))
            .putString(K_PAT, KeystoreCrypto.encrypt(next.pat))
            .apply()
        _state.value = next
    }

    /** Drops credentials but keeps the site URL and username to pre-fill the login form. */
    fun clearSession() = update {
        AuthState(baseUrl = it.baseUrl, username = it.username)
    }

    // ---- cookie persistence (used by PersistentCookieJar) ----
    fun saveCookies(serialized: String) {
        prefs.edit().putString(K_COOKIES, KeystoreCrypto.encrypt(serialized)).apply()
    }

    fun loadCookies(): String = secret(K_COOKIES)

    fun clearCookies() {
        prefs.edit().remove(K_COOKIES).apply()
    }

    // ---- lightweight app preferences ----
    fun getPref(key: String, default: String = ""): String = prefs.getString("pref_$key", default) ?: default
    fun putPref(key: String, value: String) = prefs.edit().putString("pref_$key", value).apply()

    private companion object {
        const val K_BASE_URL = "base_url"
        const val K_MODE = "mode"
        const val K_ACCESS_TOKEN = "access_token"
        const val K_ACCESS_EXPIRES = "access_expires_at"
        const val K_SID = "sid"
        const val K_USER = "user"
        const val K_USERNAME = "username"
        const val K_PASSWORD = "password"
        const val K_PAT = "pat"
        const val K_COOKIES = "cookies"
    }
}
