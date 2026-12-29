package com.newapi.admin.ui.logs

import com.newapi.admin.data.model.LogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogExtraTest {
    private fun extra(prompt: Long, other: String) = LogExtra.from(LogEntry(prompt_tokens = prompt, other = other))

    @Test fun `claude counts cached tokens apart from the prompt`() {
        val e = extra(2, """{"claude":true,"cache_tokens":626807,"cache_creation_tokens":811}""")
        assertEquals(627_620, e.totalInput)
        assertEquals(2, e.uncachedInput)
        assertEquals(99.87, e.cacheHit!!, 0.01)
    }

    @Test fun `other providers include cached tokens in the prompt`() {
        val e = extra(1000, """{"cache_tokens":900}""")
        assertEquals(1000, e.totalInput)
        assertEquals(100, e.uncachedInput)
        assertEquals(90.0, e.cacheHit!!, 0.001)
    }

    @Test fun `the hit rate never exceeds 100 percent, even without the claude mark`() {
        assertTrue(extra(2, """{"cache_tokens":627000}""").cacheHit!! <= 100)
        assertNull(extra(80, "{}").cacheHit)
        assertNull(extra(0, "").cacheHit)
    }

    @Test fun `a stream that broke off is told apart from one that ended well`() {
        assertFalse(extra(1, """{"stream_status":{"status":"ok","end_reason":"done"}}""").streamFailed)
        val gone = extra(1, """{"stream_status":{"status":"error","end_reason":"client_gone"}}""")
        assertTrue(gone.streamFailed)
        assertEquals("客户端断开", gone.streamFailure())
    }
}
