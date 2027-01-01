package com.samco.trackandgraph.graphstatinput.configviews.viewmodel

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.viewModelScope
import com.samco.trackandgraph.data.database.dto.Group
import com.samco.trackandgraph.data.database.dto.GroupGraph
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.database.dto.LuaGraphSource
import com.samco.trackandgraph.data.interactor.DataInteractor
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.TestLuaVMFixtures
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import com.samco.trackandgraph.deeplinkhandler.DeepLinkHandler
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.graphstatinput.GraphTypeSelectionState.Ready
import com.samco.trackandgraph.graphstatinput.LoadGraphOptions
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalog
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogEntry
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogParser
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogRepository
import com.samco.trackandgraph.lua.ui.LuaGraphConfigurationProvider
import com.samco.trackandgraph.lua.ui.LuaUiContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class LuaGraphSelectionTest {
    private val dispatcher = StandardTestDispatcher()
    private val dataInteractor = mock<DataInteractor>()
    private val engine = mock<LuaEngine>()
    private val downloader = mock<FileDownloader>()
    private val provider = mock<LuaGraphConfigurationProvider>()
    private val content = mock<LuaUiContent>()
    private lateinit var model: LuaGraphConfigViewModel

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() {
        if (::model.isInitialized) model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun graph(id: String, version: String = "5.0.0") = CatalogGraph(
        LuaGraphPackage(id, version, byteArrayOf()), TranslatedString.Simple(id),
    )

    private fun catalog(graph: CatalogGraph): GraphCatalog {
        val data = graph.packageData
        val entry = GraphCatalogEntry(data.packageId, data.version, archive = "graph.zip")
        return GraphCatalog(listOf(entry), apiLevel = 5) { mapOf(entry.archive to data.archive) }
    }

    private suspend fun options(catalogs: Flow<GraphCatalog>, vararg graphs: CatalogGraph): Flow<Ready> {
        val repository = mock<GraphCatalogRepository>()
        whenever(repository.catalogs()).thenReturn(catalogs)
        val parser = mock<GraphCatalogParser>()
        whenever(parser.parsePackages(any())).thenAnswer { call ->
            call.getArgument<List<LuaGraphPackage>>(0).map { data -> graphs.single { it.packageData == data } }
        }
        return LoadGraphOptions(dataInteractor, repository, parser)()
    }

    @Test
    fun `first load failure unblocks native options with an error state`() = runTest {
        whenever(dataInteractor.getLuaGraphPackages()).thenReturn(emptyList())
        val states = options(flow { error("offline") }).toList()
        assertEquals(listOf(Ready(emptyList(), loadFailed = true)), states)
    }

    @Test
    fun `stored graphs appear before network responds and survive a catalog failure`() = runTest {
        val local = graph("local")
        whenever(dataInteractor.getLuaGraphPackages()).thenReturn(listOf(local.packageData))
        val states = mutableListOf<Ready>()
        val offline = flow<GraphCatalog> {
            assertEquals(listOf(Ready(listOf(local))), states)
            error("offline")
        }
        options(offline, local).toList(states)
        assertEquals(Ready(listOf(local), loadFailed = true), states.last())
    }

    @Test
    fun `catalog refresh replaces older stored versions without removing local-only graphs`() = runTest {
        val local = graph("local")
        val stored = graph("shared", "5.2.0")
        val cached = graph("shared", "5.1.0")
        val updated = graph("shared", "5.10.0")
        whenever(dataInteractor.getLuaGraphPackages()).thenReturn(listOf(local.packageData, stored.packageData))
        val catalogs = flowOf(catalog(cached), catalog(updated))
        val states = options(catalogs, local, stored, cached, updated).toList()
        val initial = Ready(listOf(local, stored))
        assertEquals(listOf(initial, initial, Ready(listOf(local, updated))), states)
        verify(dataInteractor).getLuaGraphPackages()
    }

    @Test
    fun `database failure still allows cached options and a failed refresh retains them`() = runTest {
        whenever(dataInteractor.getLuaGraphPackages()).thenThrow(IllegalStateException("unavailable"))
        val cached = graph("cached")
        val catalogs = flow {
            emit(catalog(cached))
            error("refresh failed")
        }
        val states = options(catalogs, cached).toList()
        assertEquals(listOf(Ready(listOf(cached)), Ready(listOf(cached), loadFailed = true)), states)
    }

    @Test
    fun `cancelling the catalog load propagates to the collector`() = runTest {
        whenever(dataInteractor.getLuaGraphPackages()).thenReturn(emptyList())
        val cancelled = CancellationException("closed")
        val result = runCatching { options(flow { throw cancelled }).toList() }
        assertSame(cancelled, result.exceptionOrNull())
    }

    private suspend fun createModel(): LuaGraphConfigViewModel {
        whenever(dataInteractor.getGroupGraphSync()).thenReturn(
            GroupGraph(Group(0, "Root", 0, true), emptyList())
        )
        val links = mock<DeepLinkHandler>()
        whenever(links.onLuaDeepLink).thenReturn(MutableSharedFlow<URI>())
        whenever(links.onLuaScript).thenReturn(MutableSharedFlow<String>())
        val lock = TestLuaVMFixtures.createTestLuaVMLock()
        whenever(engine.acquireVM()).thenReturn(lock)
        val descriptor = mock<LuaValueHandle>()
        for ((key, text) in mapOf("purpose" to "GRAPH", "id" to "fixture", "version" to "5.0.0")) {
            val value = mock<LuaValueHandle>()
            whenever(value.asString()).thenReturn(text)
            whenever(descriptor[key]).thenReturn(value)
        }
        whenever(engine.runLuaScript(eq(lock), scriptAccessor = any())).thenReturn(descriptor)
        whenever(provider.invoke(any(), anyOrNull(), any())).thenReturn(content)
        return LuaGraphConfigViewModel(
            context = mock(), io = dispatcher, default = dispatcher, ui = dispatcher,
            deepLinkHandler = links, fileDownloader = downloader, remoteConfigProvider = mock(),
            gsiProvider = mock(), dataInteractor = dataInteractor, dataSampler = mock(),
            luaEngine = engine, luaGraphConfigurationProvider = provider,
        ).also { model = it }
    }

    @Test
    fun `selection immediately after init is not cancelled by the initial update`() = runTest(dispatcher) {
        val model = createModel()
        val graph = graphPackage()
        model.init()
        model.selectPackage(graph)
        advanceUntilIdle()

        assertEquals(graph, (model.getConfig().config.source as LuaGraphSource.Package).packageData)
        assertEquals(LuaGraphConfigurationUiState.Rendered(content), model.configurationUiState)

        // A recreated composition calls init again but does not replay a selection action.
        val state = LuaValueSnapshot.TableValue(mapOf("edited" to LuaValueSnapshot.BooleanValue(true)))
        whenever(content.state).thenReturn(state)
        model.onConfigurationRendered(LuaValueSnapshot.TableValue(mapOf("state" to state)))
        advanceUntilIdle()
        model.init()
        advanceUntilIdle()
        assertSame(state, model.getConfig().config.configuration?.value)
        verify(provider, times(1)).invoke(any(), anyOrNull(), any())
    }

    @Test
    fun `omitted state saves current live edits even after a previous snapshot`() = runTest(dispatcher) {
        val model = createModel()
        model.init()
        model.selectPackage(graphPackage())
        advanceUntilIdle()

        val live = mock<LuaValueHandle>()
        val before = LuaValueSnapshot.StringValue("before")
        val after = LuaValueSnapshot.StringValue("after")
        whenever(content.state).thenReturn(live)
        whenever(live.snapshot()).thenReturn(before, after)
        val response = LuaValueSnapshot.TableValue(emptyMap())
        model.onConfigurationRendered(response)
        assertSame(before, model.getConfig().config.configuration?.value)
        model.onConfigurationRendered(response)
        assertSame(after, model.getConfig().config.configuration?.value)
    }

    @Test
    fun `reselecting the identical package resets configuration and renders a fresh session`() = runTest(dispatcher) {
        val model = createModel()
        val graph = graphPackage()
        model.init()
        model.selectPackage(graph)
        advanceUntilIdle()
        val edited = LuaValueSnapshot.StringValue("edited")
        whenever(content.state).thenReturn(edited)
        model.onConfigurationRendered(LuaValueSnapshot.TableValue(mapOf("state" to edited)))
        advanceUntilIdle()

        model.selectPackage(graph)
        advanceUntilIdle()
        assertNull(model.getConfig().config.configuration)
        assertEquals(graph, (model.getConfig().config.source as LuaGraphSource.Package).packageData)
        verify(provider, times(2)).invoke(any(), anyOrNull(), any())
    }

    @Test
    fun `manual Lua selection always resets to empty tools even when selected repeatedly`() = runTest(dispatcher) {
        val model = createModel()
        model.init()
        advanceUntilIdle()
        repeat(2) {
            model.setScriptText(TextFieldValue("return function() end"))
            advanceUntilIdle()
            model.selectPackage(null)
            advanceUntilIdle()
            assertEquals(LuaGraphSource.Inline(""), model.getConfig().config.source)
            assertTrue(model.script.text.isEmpty())
            assertEquals(LuaGraphConfigurationUiState.SourceEditor, model.configurationUiState)
        }
    }

    @Test
    fun `invalid package reports a source independent import error without network activity`() = runTest(dispatcher) {
        val model = createModel()
        model.init()
        val error = async { model.importErrors.receive() }
        model.selectPackage(LuaGraphPackage("invalid", "5.0.0", byteArrayOf(0x50, 0x4b, 3, 4)))
        advanceUntilIdle()
        assertEquals(LuaGraphConfigViewModel.LuaGraphImportError.InvalidPackage, error.await())
        assertEquals(LuaGraphConfigurationUiState.SourceEditor, model.configurationUiState)
        verifyNoInteractions(engine, downloader)
    }

    private fun graphPackage(): LuaGraphPackage {
        val archive = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("main.lua"))
                zip.write("return {}".toByteArray())
                zip.closeEntry()
            }
        }.toByteArray()
        return LuaGraphPackage("fixture", "5.0.0", archive)
    }
}
