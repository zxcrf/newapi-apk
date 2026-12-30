package com.newapi.admin.ui.logs

import com.newapi.admin.data.model.LogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogTimingTest {
    private fun log(tokens: Long, stream: Boolean, useTime: Long, frt: Int?, useTimeMs: Int?): LogEntry {
        val other = listOfNotNull(frt?.let { "\"frt\":$it" }, useTimeMs?.let { "\"use_time_ms\":$it" }).joinToString(",", "{", "}")
        return LogEntry(completion_tokens = tokens, is_stream = stream, use_time = useTime, other = other)
    }

    /** Total seconds and the rate as it is shown, null for "—". */
    private fun check(log: LogEntry, seconds: Double, rate: Long?) {
        val extra = LogExtra.from(log)
        assertEquals(seconds, log.totalSeconds(extra), 1e-9)
        assertEquals(rate?.let { "$it t/s" } ?: "—", fmtTokensPerSecond(log.tokensPerSecond(extra)))
    }

    @Test fun `the precise duration is used as it is, however short the generating`() =
        check(log(38, true, 3, 3863, 3910), 3.91, 809)

    @Test fun `a stream leaves out the wait for its first token`() =
        check(log(300, true, 5, 2000, 5000), 5.0, 100)

    @Test fun `without streaming the first token time is not taken off`() =
        check(log(300, false, 5, 2000, 5000), 5.0, 60)

    @Test fun `a first token time below zero counts as none`() =
        check(log(300, true, 5, -1000, 5000), 5.0, 60)

    @Test fun `an old log falls back to whole seconds`() =
        check(log(300, true, 5, 2000, null), 5.0, 100)

    @Test fun `an old log with less than a second of generating has no rate`() =
        check(log(100, true, 5, 4900, null), 5.0, null)

    @Test fun `an old stream is never shorter than its first token`() =
        check(log(38, true, 3, 3863, null), 3.863, null)

    @Test fun `no output has no rate`() =
        check(log(0, true, 5, 2000, 5000), 5.0, null)

    @Test fun `an old log without streaming uses whole seconds`() =
        check(log(300, false, 6, -1000, null), 6.0, 50)

    @Test fun `a log without other fields does not break`() {
        for (other in listOf("", "   ", "not json", "[]", "null", """{"frt":"x","use_time_ms":null}""")) {
            val log = LogEntry(completion_tokens = 300, is_stream = true, use_time = 5, other = other)
            val extra = LogExtra.from(log)
            assertEquals(other, 5.0, log.totalSeconds(extra), 1e-9)
            assertEquals(other, 60.0, log.tokensPerSecond(extra)!!, 1e-9)
            assertEquals(other, "5.0s", fmtDuration(log.totalSeconds(extra)))
        }
        val empty = LogEntry(other = "")
        assertNull(empty.tokensPerSecond(LogExtra.from(empty)))
        assertEquals("0.0s", fmtDuration(empty.totalSeconds(LogExtra.from(empty))))
    }

    @Test fun `durations keep one decimal and turn to minutes at sixty seconds`() {
        assertEquals("3.9s", fmtDuration(3.91))
        assertEquals("3.9s", fmtDuration(3.863))
        assertEquals("5.0s", fmtDuration(5.0))
        assertEquals("0.4s", fmtDuration(0.447))
        assertEquals("59.9s", fmtDuration(59.94))
        assertEquals("1m 0s", fmtDuration(59.96))
        assertEquals("2m 4s", fmtDuration(124.0))
        assertEquals("2m 0s", fmtDuration(119.6))
        assertEquals("12m 34s", fmtDuration(754.2))
    }
}
