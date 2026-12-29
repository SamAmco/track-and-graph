package com.samco.trackandgraph.graphstatinput.catalog

import android.content.Context
import com.samco.trackandgraph.graphstatinput.latestPackages
import com.samco.trackandgraph.catalog.CatalogSignatureVerifier
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.TestLuaVMFixtures
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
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
        val graph = parseGraph(icon)
        assertSame(icon, (graph.icon as CatalogGraphIcon.Canvas).draw)
        verify(engine, never()).callLuaFunction(any(), any(), any())
        verify(engine, times(2)).releaseVM(lock)
    }

    @Test
    fun `image icons read package-relative binary assets`() = runTest {
        val icon = mock<LuaValueHandle>()
        whenever(icon.asString()).thenReturn("icons/calendar.webp")
        val bytes = byteArrayOf(0, -1, -2, 42)
        val graph = parseGraph(icon, mapOf("icons/calendar.webp" to bytes))
        assertArrayEquals(bytes, (graph.icon as CatalogGraphIcon.Image).bytes)
        verify(engine, never()).callLuaFunction(any(), any(), any())
    }

    @Test
    fun `invalid or missing icons keep the graph available with its fallback`() = runTest {
        val missing = mock<LuaValueHandle>()
        whenever(missing.asString()).thenReturn("missing.png")
        assertNull(parseGraph(missing).icon)
        val traversal = mock<LuaValueHandle>()
        whenever(traversal.asString()).thenReturn("../outside.png")
        assertNull(parseGraph(traversal).icon)
        assertNull(parseGraph(mock<LuaValueHandle>()).icon)
    }

    @Test
    fun `sort priority accepts finite doubles and gracefully ignores missing or invalid values`() = runTest {
        assertNull(parseGraph().sortPriority)
        val invalid = mock<LuaValueHandle>()
        whenever(invalid.asString()).thenReturn("1.5")
        whenever(invalid.snapshot()).thenReturn(LuaValueSnapshot.StringValue("1.5"))
        assertNull(parseGraph(priority = invalid).sortPriority)
        for (number in listOf(-10.25, 0.0, 1.5, Double.MAX_VALUE, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val value = mock<LuaValueHandle>()
            whenever(value.asDouble()).thenReturn(number)
            whenever(value.snapshot()).thenReturn(LuaValueSnapshot.NumberValue(number))
            val graph = parseGraph(priority = value)
            if (number.isFinite()) assertEquals(number, graph.sortPriority!!, 0.0)
            else assertNull(graph.sortPriority)
        }
    }

    private suspend fun TestScope.parseGraph(
        icon: LuaValueHandle? = null,
        assets: Map<String, ByteArray> = emptyMap(),
        priority: LuaValueHandle? = null,
    ): CatalogGraph {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val descriptor = descriptor("fixture", "5.0.0")
        whenever(descriptor["icon"]).thenReturn(icon)
        whenever(descriptor["sort_priority"]).thenReturn(priority)
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        val index = GraphCatalogIndex(listOf(GraphCatalogEntry("fixture", "5.0.0", archive = "graph.zip")))
        val parser = parser()
        val catalog = parser.parse(zip(mapOf(
            "catalog.json" to json.encodeToString(index).toByteArray(),
            "graph.zip" to zip(mapOf("main.lua" to "return {}".toByteArray()) + assets),
        )), signature)
        return parser.parsePackages(catalog.latestPackages()).single()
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
        val parser = parser()
        val catalog = parser.parse(archive, signature)
        assertEquals(index.graphs, catalog.entries)
        assertEquals(listOf("5.0.0", "5.1.0"), catalog.supportedEntries.map { it.version })
        verify(engine, never()).runLuaScript(any(), scriptAccessor = any())
        val graphs = parser.parsePackages(catalog.latestPackages())
        assertEquals(1, graphs.size)
        assertEquals("5.1.0", graphs.single().packageData.version)
        assertArrayEquals(packageBytes, graphs.single().packageData.archive)
        assertEquals(TranslatedString.Translations(mapOf("en" to "Title", "de" to "Titel")), graphs.single().title)
        verify(engine, times(1)).runLuaScript(eq(lock), scriptAccessor = any())
        verify(engine, times(2)).releaseVM(lock)
        inOrder(verifier, engine) {
            verify(verifier).verify(archive, signature)
            verify(engine).runLuaScript(eq(lock), scriptAccessor = any())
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
        assertTrue(parser().parse(archive, signature).entries.isEmpty())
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
        val parser = parser()
        assertTrue(parser.parsePackages(parser.parse(archive, signature).latestPackages()).isEmpty())
        verify(engine, times(2)).releaseVM(lock)
    }

    private fun descriptor(id: String, version: String, deprecated: Int? = null): LuaValueHandle {
        val result = mock<LuaValueHandle>()
        fun field(name: String, text: String) {
            val value = mock<LuaValueHandle>()
            whenever(value.asString()).thenReturn(text)
            whenever(value.asDouble()).thenReturn(text.toDoubleOrNull())
            whenever(result[name]).thenReturn(value)
        }
        field("purpose", "GRAPH")
        field("id", id)
        field("version", version)
        deprecated?.let { field("deprecated", it.toString()) }
        val title = mock<LuaValueHandle>()
        whenever(title.asStringMap()).thenReturn(mapOf("en" to "Title", "de" to "Titel"))
        whenever(result["title"]).thenReturn(title)
        return result
    }

    @Test
    fun `stored packages use descriptor metadata and skip unsupported corrupt or mismatched packages`() = runTest {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val descriptor = descriptor("local", "5.0.0")
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        val bytes = zip(mapOf("main.lua" to "return {}".toByteArray()))
        val local = LuaGraphPackage("local", "5.0.0", bytes)
        val result = parser().parsePackages(listOf(
            LuaGraphPackage("corrupt", "5.0.0", byteArrayOf(1)),
            LuaGraphPackage("invalid-version", "not-semver", bytes),
            LuaGraphPackage("future", "6.0.0", bytes),
            LuaGraphPackage("wrong-identity", "5.0.0", bytes),
            local,
        ))
        assertEquals(listOf(local), result.map { it.packageData })
        assertEquals(TranslatedString.Translations(mapOf("en" to "Title", "de" to "Titel")), result.single().title)
        verify(engine, times(2)).runLuaScript(eq(lock), scriptAccessor = any())
        verify(engine).releaseVM(lock)
        verifyNoInteractions(verifier)
    }

    @Test
    fun `stored package deprecation is checked against the current API level`() = runTest {
        whenever(engine.acquireVM()).thenReturn(lock)
        whenever(engine.getMaxApiLevel(lock)).thenReturn(5)
        val bytes = zip(mapOf("main.lua" to "return {}".toByteArray()))
        val local = LuaGraphPackage("local", "5.0.0", bytes)
        val deprecated = descriptor("local", "5.0.0", deprecated = 5)
        val supported = descriptor("local", "5.0.0", deprecated = 6)
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(deprecated, supported)
        val parser = parser()
        assertTrue(parser.parsePackages(listOf(local)).isEmpty())
        assertEquals(local, parser.parsePackages(listOf(local)).single().packageData)
        verify(engine, times(2)).releaseVM(lock)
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
