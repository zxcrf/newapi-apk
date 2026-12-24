package com.newapi.admin.ui.follows

import com.newapi.admin.data.FollowedUser
import com.newapi.admin.data.TopUpAgreement
import com.newapi.admin.data.model.AdminUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgreementTest {
    private val agreement = TopUpAgreement(floor = 10_000_000, topUp = 50_000_000)

    private fun card(id: Int, quota: Long?, agreement: TopUpAgreement? = null) =
        FollowCard(FollowedUser(id, "u$id"), user = quota?.let { AdminUser(id = id, quota = it) }, agreement = agreement)

    @Test
    fun `due only strictly below the agreed balance`() {
        assertNotNull(card(1, 9_999_999, agreement).due)
        assertNull(card(1, 10_000_000, agreement).due)
        assertNotNull(card(1, -5, agreement).due)
    }

    @Test
    fun `never due without an agreement or a loaded balance`() {
        assertNull(card(1, 0).due)
        assertNull(card(1, null, agreement).due)
    }

    @Test
    fun `users owed a top-up come first by default`() {
        val cards = listOf(card(1, 0), card(2, 60_000_000, agreement), card(3, 9_000_000, agreement), card(4, 5))
        assertEquals(3, FollowSort.URGENT.apply(cards).first().followed.id)
    }

    @Test
    fun `amounts survive a round trip`() {
        for (text in listOf("5", "100", "0.29", "19.99", "1000")) assertEquals(text, usdText(parseUsd(text)!!))
        for (text in listOf("", ".", "0", "1.2.3")) assertNull(parseUsd(text))
    }
}
