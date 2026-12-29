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
    fun hasCookie(name: String, url: HttpUrl): Boolean =
        cookies.any { it.name == name && it.expiresAt > System.currentTimeMillis() && it.servesHost(url.host) }

    /**
     * Offers [to] the cookies that [from] gets: the same site under another address. A cookie that needs TLS is not
     * handed to a plain-text address.
     */
    @Synchronized
    fun copyHost(from: HttpUrl, to: HttpUrl) {
        cookies.filter { it.servesHost(from.host) }.mapNotNull { it.forHost(to) }.forEach { copy ->
            cookies.removeAll { it.name == copy.name && it.domain == copy.domain && it.path == copy.path }
            cookies.add(copy)
        }
        persist()
    }

    /** Forgets the cookies of [host] that [keep] does not get as well. */
    @Synchronized
    fun dropHost(host: HttpUrl, keep: HttpUrl) {
        cookies.removeAll { it.servesHost(host.host) && !it.servesHost(keep.host) }
        persist()
    }

    @Synchronized
    fun clear() {
        cookies.clear()
        store.clearCookies()
    }
}

internal fun Cookie.servesHost(host: String): Boolean = if (hostOnly) domain == host else host == domain || host.endsWith(".$domain")

/** This cookie for [to] alone, or null when it may only travel over TLS and [to] is not. */
internal fun Cookie.forHost(to: HttpUrl): Cookie? {
    if (secure && !to.isHttps) return null
    val copy = Cookie.Builder().name(name).value(value).hostOnlyDomain(to.host).path(path)
    if (persistent) copy.expiresAt(expiresAt)
    if (secure) copy.secure()
    if (httpOnly) copy.httpOnly()
    return copy.build()
}
