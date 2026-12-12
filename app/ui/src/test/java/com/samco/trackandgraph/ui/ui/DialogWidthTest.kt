package com.samco.trackandgraph.ui.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DialogWidthTest {
    @Test
    fun `standard leaves width to the platform`() {
        assertNull(DialogWidth.Standard.widthFor(400.dp))
    }

    @Test
    fun `expanded uses ninety percent of the available width on phones and small windows`() {
        assertEquals(360.dp, DialogWidth.Expanded.widthFor(400.dp))
        assertEquals(180.dp, DialogWidth.Expanded.widthFor(200.dp))
    }

    @Test
    fun `expanded caps width on tablets and landscape windows`() {
        assertEquals(540.dp, DialogWidth.Expanded.widthFor(600.dp))
        assertEquals(560.dp, DialogWidth.Expanded.widthFor(1000.dp))
    }

    @Test
    fun `unavailable window dimensions cannot produce a negative width`() {
        assertEquals(0.dp, DialogWidth.Expanded.widthFor(0.dp))
        assertEquals(0.dp, DialogWidth.Expanded.widthFor((-10).dp))
    }
}
