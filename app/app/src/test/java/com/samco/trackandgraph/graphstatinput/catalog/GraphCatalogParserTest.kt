package com.samco.trackandgraph.graphstatinput.catalog

import android.content.Context
import com.samco.trackandgraph.catalog.CatalogSignatureVerifier
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.TestLuaVMFixtures
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.encoding.Base64

class GraphCatalogParserTest {
    private val verifier = mock<CatalogSignatureVerifier>()
    private val engine = mock<LuaEngine>()
    private val lock = TestLuaVMFixtures.createTestLuaVMLock()
    private val json = Json { ignoreUnknownKeys = true }
    private val signature = SignatureData("fixture", "ECDSA-P256-SHA256", "fixture")
    private val context = mock<Context>()
    @get:Rule val temporaryFolder = TemporaryFolder()

    private fun TestScope.parser(): GraphCatalogParser {
        whenever(context.cacheDir).thenReturn(temporaryFolder.root)
        return GraphCatalogParser(
            verifier = verifier,
            luaEngine = engine,
            json = json,
            io = StandardTestDispatcher(testScheduler),
            context = context,
        )
    }

    @Test
    fun `canvas icons retain a stable callback without executing during catalog parsing`() = runTest {
        val icon = mock<LuaValueHandle>()
        whenever(icon.asFunction()).thenReturn(icon)
        val graph = parseWithIcon(icon)
        assertSame(icon, (graph.icon as CatalogGraphIcon.Canvas).draw)
        verify(engine, never()).callLuaFunction(any(), any(), any())
        verify(engine).releaseVM(lock)
    }

    @Test
    fun `image icons read package-relative binary assets`() = runTest {
        val icon = mock<LuaValueHandle>()
        whenever(icon.asString()).thenReturn("icons/calendar.webp")
        val bytes = byteArrayOf(0, -1, -2, 42)
        val graph = parseWithIcon(icon, mapOf("icons/calendar.webp" to bytes))
        assertArrayEquals(bytes, (graph.icon as CatalogGraphIcon.Image).bytes)
        verify(engine, never()).callLuaFunction(any(), any(), any())
    }

    @Test
    fun `invalid or missing icons keep the graph available with its fallback`() = runTest {
        val missing = mock<LuaValueHandle>()
        whenever(missing.asString()).thenReturn("missing.png")
        assertNull(parseWithIcon(missing).icon)
        val traversal = mock<LuaValueHandle>()
        whenever(traversal.asString()).thenReturn("../outside.png")
        assertNull(parseWithIcon(traversal).icon)
        assertNull(parseWithIcon(mock<LuaValueHandle>()).icon)
    }

    private suspend fun TestScope.parseWithIcon(icon: LuaValueHandle, assets: Map<String, ByteArray> = emptyMap()): CatalogGraph {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val descriptor = descriptor("fixture", "5.0.0")
        whenever(descriptor["icon"]).thenReturn(icon)
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        val index = GraphCatalogIndex(listOf(GraphCatalogEntry("fixture", "5.0.0", archive = "graph.zip")))
        return parser().parse(zip(mapOf(
            "catalog.json" to json.encodeToString(index).toByteArray(),
            "graph.zip" to zip(mapOf("main.lua" to "return {}".toByteArray()) + assets),
        )), signature).single()
    }

    @Test
    fun `index filters unsupported and deprecated graphs before running packages and picks latest compatible version`() = runTest {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val descriptor = descriptor("supported", "5.1.0")
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        val index = GraphCatalogIndex(listOf(
            GraphCatalogEntry("supported", "5.0.0", archive = "old.zip"),
            GraphCatalogEntry("supported", "5.1.0", deprecated = 6, archive = "current.zip"),
            GraphCatalogEntry("supported", "6.0.0", archive = "future.zip"),
            GraphCatalogEntry("deprecated", "4.0.0", deprecated = 5, archive = "deprecated.zip"),
            GraphCatalogEntry("already-deprecated", "3.0.0", deprecated = 4, archive = "older.zip"),
        ))
        // Deliberately omit the unsupported packages: they must never be loaded.
        val packageBytes = zip(mapOf("main.lua" to "return {}".toByteArray()))
        val archive = zip(mapOf("catalog.json" to json.encodeToString(index).toByteArray(), "current.zip" to packageBytes))
        val graphs = parser().parse(archive, signature)
        assertEquals(1, graphs.size)
        assertEquals("5.1.0", graphs.single().packageData.version)
        assertArrayEquals(packageBytes, graphs.single().packageData.archive)
        assertEquals(TranslatedString.Translations(mapOf("en" to "Title", "de" to "Titel")), graphs.single().title)
        verify(engine, times(1)).runLuaScript(eq(lock), scriptAccessor = any())
        verify(engine).releaseVM(lock)
        inOrder(verifier, engine) {
            verify(verifier).verify(archive, signature)
            verify(engine).acquireVM()
        }
    }

    @Test
    fun `indexed reader supports STORED data descriptors and removes temporary files`() = runTest {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        // Captured from bsdtar's STORED output before the packer switched to fast DEFLATE.
        // Java ZipOutputStream fixtures do not exercise libarchive's STORED data descriptors.
        val archive = Base64.decode(
            "UEsDBAoACAAAAAAAIQAAAAAAAAAAAAAAAAAMABgAY2F0YWxvZy5qc29udXgLAAEEAAAAAAQAAAAAVVQFAAEAps4S" +
                "eyJncmFwaHMiOltdfVBLBwgu5GiaDQAAAA0AAABQSwECCgMKAAgAAAAAACEALuRomg0AAAANAAAADAAYAAAA" +
                "AAAAAAAApIEAAAAAY2F0YWxvZy5qc29udXgLAAEEAAAAAAQAAAAAVVQFAAEAps4SUEsFBgAAAAABAAEAUgAAAF8AAAAAAA=="
        )
        assertTrue(parser().parse(archive, signature).isEmpty())
        assertTrue(temporaryFolder.root.listFiles().orEmpty().isEmpty())
        verify(engine).releaseVM(lock)
    }

    @Test
    fun `invalid signature prevents any Lua execution`() = runTest {
        val archive = byteArrayOf(1)
        doThrow(IllegalArgumentException("Bad signature")).whenever(verifier).verify(archive, signature)
        try {
            parser().parse(archive, signature)
            fail("Expected failure")
        } catch (_: IllegalArgumentException) {
            verifyNoInteractions(engine)
        }
    }

    @Test
    fun `broken package is skipped and lock released`() = runTest {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val descriptor = descriptor("wrong-id", "5.0.0")
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        val index = GraphCatalogIndex(listOf(GraphCatalogEntry("expected", "5.0.0", archive = "graph.zip")))
        val archive = zip(mapOf(
            "catalog.json" to json.encodeToString(index).toByteArray(),
            "graph.zip" to zip(mapOf("main.lua" to "return {}".toByteArray())),
        ))
        assertTrue(parser().parse(archive, signature).isEmpty())
        verify(engine).releaseVM(lock)
    }

    private fun descriptor(id: String, version: String): LuaValueHandle {
        val result = mock<LuaValueHandle>()
        fun field(name: String, text: String) {
            val value = mock<LuaValueHandle>()
            whenever(value.asString()).thenReturn(text)
            whenever(result[name]).thenReturn(value)
        }
        field("purpose", "GRAPH")
        field("id", id)
        field("version", version)
        val title = mock<LuaValueHandle>()
        whenever(title.asStringMap()).thenReturn(mapOf("en" to "Title", "de" to "Titel"))
        whenever(result["title"]).thenReturn(title)
        return result
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()
}
