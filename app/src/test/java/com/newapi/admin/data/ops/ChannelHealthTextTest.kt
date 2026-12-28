package com.newapi.admin.data.ops

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelHealthTextTest {
    @Test
    fun `server verdicts are put in words`() {
        assertEquals("连续失败 29 次", ejectReasonText("29 consecutive failures"))
        assertEquals("失败 6/20", ejectReasonText("error rate 6/20"))
        assertEquals("首字 P90 31.00s（12 次请求）", ejectReasonText("ttft p90 31000ms over 12 requests"))
        assertEquals("探测首字 P90 9.50s（3 次探测）", ejectReasonText("probe ttft p90 9500ms over 3 probes"))
        assertEquals("something new", ejectReasonText("something new"))
        assertEquals("", ejectReasonText(""))
    }
}
