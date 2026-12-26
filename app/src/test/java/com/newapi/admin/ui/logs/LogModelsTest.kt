package com.newapi.admin.ui.logs

import com.newapi.admin.data.api.NewApiService.LogQuery
import com.newapi.admin.data.model.FlowUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogModelsTest {
    private val rows = listOf(
        FlowUsage(use_group = "vip", channel_id = 1, token_name = "a", model_name = "m1"),
        FlowUsage(use_group = "vip", channel_id = 2, token_name = "b", model_name = "m2"),
        FlowUsage(use_group = "free", channel_id = 1, token_name = "a", model_name = "m3"),
    )

    private fun models(q: LogQuery) = rows.matching(q).map { it.model_name }

    @Test fun `usage rows have to meet every condition`() {
        assertEquals(listOf("m1", "m2", "m3"), models(LogQuery()))
        assertEquals(listOf("m1", "m3"), models(LogQuery(channel = 1)))
        assertEquals(listOf("m1"), models(LogQuery(channel = 1, group = "vip")))
        assertEquals(listOf("m2"), models(LogQuery(tokenName = "b")))
        assertEquals(emptyList<String>(), models(LogQuery(tokenName = "b", group = "free")))
    }

    @Test fun `the default and the unlimited range are no condition, everything else is`() {
        assertTrue(LogFilter().isUnconditional())
        assertTrue(LogFilter(range = TimeRange.ALL).isUnconditional())
        assertFalse(LogFilter(range = TimeRange.HOUR).isUnconditional())
        assertFalse(LogFilter(username = "x").isUnconditional())
        assertFalse(LogFilter(type = 5).isUnconditional())
    }
}
