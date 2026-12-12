package com.samco.trackandgraph.lua.ui

import com.samco.trackandgraph.ui.ui.DialogWidth
import org.junit.Assert.assertEquals
import org.junit.Test

class LuaDialogTest {
    @Test
    fun `dialog width follows shared policy and defaults safely`() {
        assertEquals(DialogWidth.Standard, luaDialogWidth(null))
        assertEquals(DialogWidth.Standard, luaDialogWidth("STANDARD"))
        assertEquals(DialogWidth.Standard, luaDialogWidth("UNKNOWN"))
        assertEquals(DialogWidth.Expanded, luaDialogWidth("EXPANDED"))
    }
}
