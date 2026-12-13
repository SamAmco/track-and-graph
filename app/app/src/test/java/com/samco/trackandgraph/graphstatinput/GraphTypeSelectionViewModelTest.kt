package com.samco.trackandgraph.graphstatinput

import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.TestLuaVMFixtures
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.*

@OptIn(ExperimentalCoroutinesApi::class)
class GraphTypeSelectionViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = mock<LuaEngine>()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `shows loading until catalog is ready then updates all options on refresh`() = runTest(dispatcher) {
        val cached = listOf(graph("cached"))
        val updated = listOf(graph("updated"))
        lateinit var model: GraphTypeSelectionViewModel
        val repository = object : GraphCatalogRepository {
            override fun graphs() = flow {
                emit(cached)
                assertEquals(GraphTypeSelectionState.Ready(cached), model.state.value)
                emit(updated)
            }
        }
        model = GraphTypeSelectionViewModel(repository, engine, dispatcher, { emptyList() })
        assertEquals(GraphTypeSelectionState.Loading, model.state.value)
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(updated), model.state.value)
    }

    @Test
    fun `first load failure unblocks native options with an error state`() = runTest(dispatcher) {
        val model = GraphTypeSelectionViewModel(object : GraphCatalogRepository {
            override fun graphs() = flow<List<CatalogGraph>> { error("offline") }
        }, engine, dispatcher, { emptyList() })
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(emptyList(), loadFailed = true), model.state.value)
    }

    @Test
    fun `selection retains only the graph used for the selector label`() = runTest(dispatcher) {
        val model = GraphTypeSelectionViewModel(object : GraphCatalogRepository {
            override fun graphs() = flow { emit(emptyList<CatalogGraph>()) }
        }, engine, dispatcher, { emptyList() })
        val graph = graph("selected")
        model.updateSelectedCatalogGraph(graph)
        assertSame(graph, model.selectedCatalogGraph)
        model.updateSelectedCatalogGraph(graph)
        assertSame(graph, model.selectedCatalogGraph)
        model.updateSelectedCatalogGraph(null)
        assertNull(model.selectedCatalogGraph)
    }

    private fun graph(id: String, version: String = "5.0.0") = CatalogGraph(
        LuaGraphPackage(id, version, byteArrayOf()), TranslatedString.Simple(id),
    )

    @Test
    fun `icon calls forward measured context using the originating VM and release it on failure`() = runTest(dispatcher) {
        val model = GraphTypeSelectionViewModel(object : GraphCatalogRepository {
            override fun graphs() = flow { emit(emptyList<CatalogGraph>()) }
        }, engine, dispatcher, { emptyList() })
        val lock = TestLuaVMFixtures.createTestLuaVMLock()
        val draw = mock<LuaValueHandle>()
        whenever(draw.affinity).thenReturn(lock.affinity)
        whenever(engine.acquireVM(lock.affinity)).thenReturn(lock)
        val context = LuaValueSnapshot.TableValue(mapOf(
            "bounds" to LuaValueSnapshot.TableValue(mapOf(
                "width" to LuaValueSnapshot.NumberValue(84.0), "height" to LuaValueSnapshot.NumberValue(70.0),
            )),
            "density" to LuaValueSnapshot.NumberValue(3.0),
            "font_scale" to LuaValueSnapshot.NumberValue(1.15),
        ))
        val result = mock<LuaValueHandle>()
        whenever(engine.callLuaFunction(lock, draw, context)).thenReturn(result)
        assertSame(result, model.callIconCanvas(draw, context))
        verify(engine).releaseVM(lock)
        whenever(engine.callLuaFunction(lock, draw, context)).thenThrow(IllegalArgumentException("bad icon"))
        try {
            model.callIconCanvas(draw, context)
            fail("Expected failure")
        } catch (_: IllegalArgumentException) {
            verify(engine, times(2)).releaseVM(lock)
        }
    }

    @Test
    fun `stored graphs appear before network responds and survive a catalog failure`() = runTest(dispatcher) {
        val local = graph("local")
        lateinit var model: GraphTypeSelectionViewModel
        val repository = object : GraphCatalogRepository {
            override fun graphs() = flow<List<CatalogGraph>> {
                assertEquals(GraphTypeSelectionState.Ready(listOf(local)), model.state.value)
                error("offline")
            }
        }
        model = GraphTypeSelectionViewModel(repository, engine, dispatcher, { listOf(local) })
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(listOf(local), loadFailed = true), model.state.value)
    }

    @Test
    fun `catalog refresh replaces older stored versions without removing local-only graphs`() = runTest(dispatcher) {
        val local = graph("local")
        val stored = graph("shared", "5.2.0")
        val updated = graph("shared", "5.10.0")
        lateinit var model: GraphTypeSelectionViewModel
        val repository = object : GraphCatalogRepository {
            override fun graphs() = flow {
                emit(listOf(graph("shared", "5.1.0")))
                assertEquals(listOf(local, stored), (model.state.value as GraphTypeSelectionState.Ready).graphs)
                emit(listOf(updated))
            }
        }
        model = GraphTypeSelectionViewModel(repository, engine, dispatcher, { listOf(local, stored) })
        advanceUntilIdle()
        assertEquals(listOf(local, updated), (model.state.value as GraphTypeSelectionState.Ready).graphs)
    }

    @Test
    fun `merge deduplicates each source by semantic version and prefers stored bytes on ties`() {
        val local = graph("shared", "5.10.0")
        val catalogOnly = graph("catalog-only")
        val result = mergeGraphOptions(
            listOf(graph("shared", "5.2.0"), local),
            listOf(graph("shared", "5.9.0"), graph("shared", "5.10.0"), catalogOnly),
        )
        assertEquals(listOf(local, catalogOnly), result)
        assertSame(local, result.first())
        assertEquals("5.10.0", mergeGraphOptions(
            listOf(graph("shared", "5.10.0-beta.1")), listOf(local),
        ).single().packageData.version)
    }

    @Test
    fun `database failure does not prevent loading catalog options`() = runTest(dispatcher) {
        val catalog = listOf(graph("catalog"))
        val repository = object : GraphCatalogRepository {
            override fun graphs() = flow { emit(catalog) }
        }
        val model = GraphTypeSelectionViewModel(repository, engine, dispatcher, { error("database unavailable") })
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(catalog), model.state.value)
    }
}
