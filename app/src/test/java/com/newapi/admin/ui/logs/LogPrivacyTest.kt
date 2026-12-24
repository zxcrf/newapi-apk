package com.newapi.admin.ui.logs

import com.newapi.admin.data.model.LogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LogPrivacyTest {
    private val entry = LogEntry(
        id = 7, user_id = 42, username = "alice", token_id = 9, token_name = "prod-key", group = "vip", channel = 12,
        channel_name = "Main upstream", ip = "10.0.0.1", model_name = "gpt-x", quota = 500,
        content = "alice moved bob to vip", other = """{"admin_info":{"target_username":"bob"},"upstream_model_name":"gpt-x"}""",
    )

    @Test fun `hides names everywhere but keeps what is needed to diagnose`() {
        val m = entry.masked()
        listOf(m.username, m.token_name, m.group, m.channel_name, m.ip).forEach { assertEquals(MASK, it) }
        assertEquals(0, m.user_id)
        assertEquals("$MASK moved $MASK to $MASK", m.content)
        assertEquals(12, m.channel)
        assertEquals("gpt-x", m.model_name)
        assertEquals(500L, m.quota)
    }

    @Test fun `blank fields stay blank and model names stay readable`() {
        val m = LogEntry(content = "gpt-x failed", other = """{"upstream_model_name":"gpt-x"}""").masked()
        assertEquals("", m.username)
        assertEquals("gpt-x failed", m.content)
        assertFalse(m.channel_name.orEmpty().contains(MASK))
    }

    @Test fun `first token pace changes right after 10 and 30 seconds`() {
        assertEquals(FirstTokenPace.UNKNOWN, FirstTokenPace.of(0.0))
        assertEquals(FirstTokenPace.FINE, FirstTokenPace.of(10.0))
        assertEquals(FirstTokenPace.SLOW, FirstTokenPace.of(10.1))
        assertEquals(FirstTokenPace.SLOW, FirstTokenPace.of(30.0))
        assertEquals(FirstTokenPace.BAD, FirstTokenPace.of(30.1))
    }
}
