package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.database.dto.LuaGraphPackageVersion
import com.samco.trackandgraph.data.interactor.GraphHelper
import com.samco.trackandgraph.data.lua.LuaEngine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.eq
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GraphPackageUpdaterTest {
    private val graphs = mock<GraphHelper>()
    private val repository = mock<GraphCatalogRepository>()
    private val engine = mock<LuaEngine>().apply { whenever(enabled).thenReturn(true) }
    private val updater = GraphPackageUpdater(repository, engine)

    private fun entry(version: String, id: String = "calendar", deprecated: Int? = null) =
        GraphCatalogEntry(id, version, deprecated, "$id-$version.zip")

    private fun installed(version: String) = LuaGraphPackageVersion("calendar", version)

    @Test
    fun `no network or cache access without installed packages or when Lua is disabled`() = runTest {
        whenever(engine.enabled).thenReturn(false)
        updater.checkOnce(graphs)
        verifyNoInteractions(graphs, repository)
        whenever(engine.enabled).thenReturn(true)
        whenever(graphs.getLuaGraphPackageVersions()).thenReturn(emptyList())
        updater.checkOnce(graphs)
        verify(graphs).getLuaGraphPackageVersions()
        verifyNoInteractions(repository)
    }

    @Test
    fun `highest stable patch per installed line without crossing API or minor versions`() {
        val catalog = GraphCatalog(listOf(
            entry("5.0.2"), entry("5.0.10"), entry("5.0.12", deprecated = 5), entry("5.0.13-beta.1"),
            entry("5.1.2"), entry("5.2.0"), entry("6.0.1"), entry("4.0.5"), entry("5.0.3", "other"),
        ), 5) { error("Planning should not read archives") }
        assertEquals(
            mapOf(entry("5.0.10") to listOf("5.0.0", "5.0.2"), entry("5.1.2") to listOf("5.1.1")),
            catalog.patchUpdates(listOf(
                installed("5.0.0"), installed("5.0.2"), installed("5.0.10"), installed("5.0.11"),
                installed("5.1.1"), installed("6.0.0"), installed("4.1.0"), installed("invalid"),
            )),
        )
    }

    @Test
    fun `refresh reads only the selected patch and checks once per process`() = runTest {
        val bytes = archive()
        val cached = GraphCatalog(listOf(entry("5.0.1")), 5) { error("Superseded cache") }
        val fresh = GraphCatalog(listOf(entry("5.0.2"), entry("5.1.0"), entry("5.0.5", "other")), 5) { names ->
            assertEquals(setOf("calendar-5.0.2.zip"), names)
            mapOf("calendar-5.0.2.zip" to bytes)
        }
        whenever(graphs.getLuaGraphPackageVersions()).thenReturn(listOf(installed("5.0.0")))
        whenever(repository.catalogs()).thenReturn(flowOf(cached, fresh))
        updater.checkOnce(graphs)
        updater.checkOnce(graphs)
        verify(graphs).getLuaGraphPackageVersions()
        verify(repository).catalogs()
        verify(graphs).upgradeLuaGraphPackage(LuaGraphPackage("calendar", "5.0.2", bytes), listOf("5.0.0"))
    }

    @Test
    fun `cache alone can patch a restored graph and a broken archive cannot replace a working one`() = runTest {
        val bytes = archive()
        val catalog = GraphCatalog(listOf(entry("5.0.2"), entry("5.1.3")), 5) {
            mapOf("calendar-5.0.2.zip" to byteArrayOf(1), "calendar-5.1.3.zip" to bytes)
        }
        whenever(graphs.getLuaGraphPackageVersions()).thenReturn(listOf(installed("5.0.0"), installed("5.1.0")))
        whenever(repository.catalogs()).thenReturn(flowOf(catalog))
        updater.checkOnce(graphs)
        verify(graphs, never()).upgradeLuaGraphPackage(any(), eq(listOf("5.0.0")))
        verify(graphs).upgradeLuaGraphPackage(LuaGraphPackage("calendar", "5.1.3", bytes), listOf("5.1.0"))
    }

    @Test
    fun `startup survives unavailable catalog`() = runTest {
        whenever(graphs.getLuaGraphPackageVersions()).thenReturn(listOf(installed("5.0.0")))
        whenever(repository.catalogs()).thenReturn(flow { error("offline") })
        updater.checkOnce(graphs)
        verify(graphs, never()).upgradeLuaGraphPackage(any(), any())
    }

    private fun archive() = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("main.lua"))
            zip.write("error('must never execute at startup')".toByteArray())
        }
    }.toByteArray()
}
