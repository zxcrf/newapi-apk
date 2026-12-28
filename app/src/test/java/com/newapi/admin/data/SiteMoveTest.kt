package com.newapi.admin.data

import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.auth.AuthState
import com.newapi.admin.data.model.SelfUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteMoveTest {
    private val old = "https://a.example.com"
    private val new = "https://b.example.com"

    @Test
    fun `the new address gets what the old one had, and the old keeps it until dropped`() {
        val moved = mapOf(old to listOf(1, 2), "https://other.site" to listOf(9)).withSiteCopied(old, new)
        assertEquals(mapOf(old to listOf(1, 2), "https://other.site" to listOf(9), new to listOf(1, 2)), moved)
    }

    @Test
    fun `what is in use wins over what the new address had, unless merged`() {
        val both = mapOf(old to listOf(1, 2), new to listOf(2, 3))
        assertEquals(listOf(1, 2), both.withSiteCopied(old, new)[new])
        assertEquals(listOf(1, 2, 3), both.withSiteCopied(old, new) { moving, there -> (moving + there).distinct() }[new])
    }

    @Test
    fun `nothing kept for the old address leaves the new one alone`() {
        val map = mapOf(new to listOf(3))
        assertSame(map, map.withSiteCopied(old, new))
        assertSame(map, map.withSiteCopied(new, new))
    }

    @Test
    fun `moving there and back loses nothing and leaves no stale copy`() {
        val there = mapOf(old to listOf(1)).withSiteCopied(old, new) - old
        val changed = there + (new to listOf(1, 2))
        assertEquals(mapOf(old to listOf(1, 2)), changed.withSiteCopied(new, old) - new)
    }

    @Test
    fun `addresses of the site are remembered newest first`() {
        val first = addressesAfterMove(emptyList(), old, new)
        assertEquals(listOf(new, old), first)
        assertEquals(listOf(old), otherAddresses(first, new))
        val back = addressesAfterMove(first, new, old)
        assertEquals(listOf(old, new), back)
        assertEquals(listOf("https://c.example.com", old, new), addressesAfterMove(back, old, "https://c.example.com"))
    }

    @Test
    fun `addresses of another site are not offered`() {
        val known = listOf(new, old)
        assertEquals(emptyList<String>(), otherAddresses(known, "https://other.site"))
        assertEquals(listOf("https://other2.site", "https://other.site"), addressesAfterMove(known, "https://other.site", "https://other2.site"))
        assertEquals(emptyList<String>(), otherAddresses(listOf(""), ""))
    }

    @Test
    fun `the same account needs the same id and name`() {
        val signedIn = AuthState(baseUrl = old, mode = AuthMode.PAT, user = SelfUser(id = 1, username = "root"), username = "root")
        assertTrue(sameAccount(signedIn, SelfUser(id = 1, username = "root", quota = 5)))
        assertFalse(sameAccount(signedIn, SelfUser(id = 2, username = "root")))
        assertFalse(sameAccount(signedIn, SelfUser(id = 1, username = "admin")))
    }

    @Test
    fun `without a stored account only a known name can match`() {
        assertTrue(sameAccount(AuthState(username = "root"), SelfUser(id = 7, username = "root")))
        assertFalse(sameAccount(AuthState(), SelfUser(id = 0, username = "")))
    }
}
