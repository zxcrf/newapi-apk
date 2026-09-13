package com.newapi.admin.data.auth

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Keeps the `new_api_refresh` HttpOnly refresh cookie (and anything else the server sets) across
 * process restarts. Cookies are persisted in their Set-Cookie form and re-parsed on load.
 */
class PersistentCookieJar(private val store: SessionStore) : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    init {
        load()
    }

    @Synchronized
    private fun load() {
        cookies.clear()
        val raw = store.loadCookies()
        if (raw.isBlank()) return
        raw.lineSequence().forEach { line ->
            val sep = line.indexOf('\t')
            if (sep <= 0) return@forEach
            val url = line.substring(0, sep).toHttpUrlOrNull() ?: return@forEach
            Cookie.parse(url, line.substring(sep + 1))?.let { cookies.add(it) }
        }
        purgeExpired()
    }

    @Synchronized
    private fun persist() {
        purgeExpired()
        val sb = StringBuilder()
        cookies.forEach { c ->
            val scheme = if (c.secure) "https" else "http"
            sb.append(scheme).append("://").append(c.domain).append('/').append('\t').append(c.toString()).append('\n')
        }
        store.saveCookies(sb.toString())
    }

    private fun purgeExpired() {
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt < now }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { incoming ->
            this.cookies.removeAll { it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path }
            if (incoming.expiresAt > System.currentTimeMillis()) this.cookies.add(incoming)
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        purgeExpired()
        return cookies.filter { it.matches(url) }
    }

    @Synchronized
    fun hasCookie(name: String): Boolean = cookies.any { it.name == name && it.expiresAt > System.currentTimeMillis() }

    @Synchronized
    fun clear() {
        cookies.clear()
        store.clearCookies()
    }
}
