package com.samco.trackandgraph.data.lua

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LuaScriptAccessorTest {
    @Test
    fun `package assets preserve arbitrary binary bytes without UTF-8 decoding`() {
        val binary = byteArrayOf(0, -1, -2, 42)
        val accessor = accessor("icons/calendar.webp", binary)
        assertArrayEquals(binary, accessor.readAsset("icons/calendar.webp"))
        assertEquals("return {}", accessor.mainScript())
        assertNull(accessor.readAsset("missing.png"))
        assertNull(InlineLuaScriptAccessor("return {}").readAsset("icons/calendar.webp"))
    }

    @Test
    fun `asset requests reject absolute and traversal paths`() {
        val accessor = accessor("icon.png", byteArrayOf(1))
        for (path in listOf("/icon.png", "../icon.png", "icons/../icon.png", "icons\\icon.png", "./icon.png")) {
            assertThrows(IllegalArgumentException::class.java) { accessor.readAsset(path) }
        }
    }

    @Test
    fun `Lua modules still reject invalid UTF-8 even though assets can be binary`() {
        val accessor = accessor("invalid.lua", byteArrayOf(-1))
        assertArrayEquals(byteArrayOf(-1), accessor.readAsset("invalid.lua"))
        assertThrows(IllegalArgumentException::class.java) { accessor.moduleScript("invalid") }
    }

    private fun accessor(path: String, bytes: ByteArray): ZipLuaScriptAccessor {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, data) in mapOf("main.lua" to "return {}".toByteArray(), path to bytes)) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return ZipLuaScriptAccessor(output.toByteArray())
    }
}
