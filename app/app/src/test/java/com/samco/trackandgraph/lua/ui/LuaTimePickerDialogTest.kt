package com.samco.trackandgraph.lua.ui

import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.threeten.bp.LocalTime

class LuaTimePickerDialogTest {
    private val fallback = LocalTime.of(12, 34)

    @Test
    fun `initial time supports midnight and the last minute without a date or timezone`() {
        assertEquals(LocalTime.MIDNIGHT, luaPickerTime(time(0.0, 0.0), fallback))
        assertEquals(LocalTime.of(23, 59), luaPickerTime(time(23.0, 59.0), fallback))
        assertEquals(LocalTime.of(9, 41), luaPickerTime(time(9.0, 41.0), fallback))
    }

    @Test
    fun `missing malformed fractional or out of range times use the fallback`() {
        val invalid = listOf(null, LuaValueSnapshot.Nil, LuaValueSnapshot.StringValue("09:41"),
            LuaValueSnapshot.TableValue(emptyMap()), LuaValueSnapshot.TableValue(mapOf("hour" to number(9.0))),
            time(-1.0, 0.0), time(24.0, 0.0), time(9.0, -1.0), time(9.0, 60.0),
            time(1.5, 0.0), time(1.0, 2.5), time(Double.NaN, 0.0), time(0.0, Double.POSITIVE_INFINITY))
        invalid.forEach { assertEquals(fallback, luaPickerTime(it, fallback)) }
    }

    @Test
    fun `confirm batches selection then dismissal while cancel only dismisses`() {
        val node = mock<LuaValueHandle>()
        val selected = mock<LuaValueHandle>()
        val dismissed = mock<LuaValueHandle>()
        whenever(node["on_time_selected"]).thenReturn(selected)
        whenever(node["on_dismiss_request"]).thenReturn(dismissed)
        whenever(selected.asFunction()).thenReturn(selected)
        whenever(dismissed.asFunction()).thenReturn(dismissed)

        val confirmation = node.timePickerActions(LocalTime.of(23, 59))
        assertEquals(2, confirmation.size)
        assertSame(selected, confirmation[0].function)
        assertEquals(listOf(time(23.0, 59.0)), confirmation[0].arguments)
        assertSame(dismissed, confirmation[1].function)
        assertEquals(emptyList<Any>(), confirmation[1].arguments)
        val cancellation = node.timePickerActions(null)
        assertEquals(1, cancellation.size)
        assertSame(dismissed, cancellation.single().function)
    }

    private fun number(value: Double) = LuaValueSnapshot.NumberValue(value)
    private fun time(hour: Double, minute: Double) = LuaValueSnapshot.TableValue(mapOf(
        "hour" to number(hour), "minute" to number(minute),
    ))
}
