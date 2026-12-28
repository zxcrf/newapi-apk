package com.newapi.admin.data.auth

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieMoveTest {
    private val old = "https://token.a.example.com/".toHttpUrl()
    private val refresh = Cookie.parse(old, "new_api_refresh=secret; Path=/api/user/auth; Max-Age=2592000; HttpOnly; Secure; SameSite=Strict")!!

    @Test
    fun `a copy for the new host is sent there and only there`() {
        val copy = refresh.forHost("https://b.example.org/".toHttpUrl())!!
        assertEquals("secret", copy.value)
        assertEquals(refresh.expiresAt, copy.expiresAt)
        assertTrue(copy.secure && copy.httpOnly && copy.hostOnly)
        assertTrue(copy.matches("https://b.example.org/api/user/auth/refresh".toHttpUrl()))
        assertFalse(copy.matches("https://b.example.org/api/status".toHttpUrl()))
        assertFalse(copy.matches("https://x.b.example.org/api/user/auth/refresh".toHttpUrl()))
        assertFalse(copy.matches("http://b.example.org/api/user/auth/refresh".toHttpUrl()))
    }

    @Test
    fun `a cookie that needs TLS is not handed to a plain address`() {
        assertNull(refresh.forHost("http://b.example.org/".toHttpUrl()))
        val plain = Cookie.parse("http://10.0.0.2:3000/".toHttpUrl(), "new_api_refresh=secret; Path=/")!!
        assertTrue(plain.forHost("http://10.0.0.3:3000/".toHttpUrl())!!.matches("http://10.0.0.3:3000/api/user/auth/refresh".toHttpUrl()))
    }

    @Test
    fun `a host is served by its own cookies and by those of a parent domain`() {
        assertTrue(refresh.servesHost("token.a.example.com"))
        assertFalse(refresh.servesHost("a.example.com"))
        val wide = Cookie.parse(old, "theme=dark; Domain=a.example.com")!!
        assertTrue(wide.servesHost("token.a.example.com") && wide.servesHost("a.example.com"))
        assertFalse(wide.servesHost("b.example.org") || wide.servesHost("nota.example.com"))
    }
}
