package com.samco.trackandgraph.graphstatinput

import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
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

@OptIn(ExperimentalCoroutinesApi::class)
class GraphTypeSelectionViewModelTest {
    private val dispatcher = StandardTestDispatcher()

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
        model = GraphTypeSelectionViewModel(repository)
        assertEquals(GraphTypeSelectionState.Loading, model.state.value)
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(updated), model.state.value)
    }

    @Test
    fun `first load failure unblocks native options with an error state`() = runTest(dispatcher) {
        val model = GraphTypeSelectionViewModel(object : GraphCatalogRepository {
            override fun graphs() = flow<List<CatalogGraph>> { error("offline") }
        })
        advanceUntilIdle()
        assertEquals(GraphTypeSelectionState.Ready(emptyList(), loadFailed = true), model.state.value)
    }

    @Test
    fun `selection retains only the graph used for the selector label`() = runTest(dispatcher) {
        val model = GraphTypeSelectionViewModel(object : GraphCatalogRepository {
            override fun graphs() = flow { emit(emptyList<CatalogGraph>()) }
        })
        val graph = graph("selected")
        model.updateSelectedCatalogGraph(graph)
        assertSame(graph, model.selectedCatalogGraph)
        model.updateSelectedCatalogGraph(graph)
        assertSame(graph, model.selectedCatalogGraph)
        model.updateSelectedCatalogGraph(null)
        assertNull(model.selectedCatalogGraph)
    }

    private fun graph(id: String) = CatalogGraph(
        LuaGraphPackage(id, "5.0.0", byteArrayOf()), TranslatedString.Simple(id),
    )
}
