package com.samco.trackandgraph.graphstatinput

import androidx.lifecycle.ViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalog
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogRepository
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogParser
import com.samco.trackandgraph.data.interactor.DataInteractor
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.di.DefaultDispatcher
import com.samco.trackandgraph.lua.callLuaFunctionWithLock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import io.github.z4kn4fein.semver.toVersion

sealed interface GraphTypeSelectionState {
    data object Loading : GraphTypeSelectionState
    data class Ready(val graphs: List<CatalogGraph>, val loadFailed: Boolean = false) : GraphTypeSelectionState
}

@HiltViewModel
class GraphTypeSelectionViewModel internal constructor(
    private val catalogGraphs: Flow<List<CatalogGraph>>,
    private val luaEngine: LuaEngine,
    private val defaultDispatcher: CoroutineDispatcher,
    private val loadStoredGraphs: suspend () -> List<CatalogGraph>,
) : ViewModel() {
    @Inject constructor(
        repository: GraphCatalogRepository,
        luaEngine: LuaEngine,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
        dataInteractor: DataInteractor,
        parser: GraphCatalogParser,
    ) : this(
        repository.catalogs().map { catalog -> parser.parsePackages(catalog.latestPackages()) },
        luaEngine,
        defaultDispatcher,
        { parser.parsePackages(dataInteractor.getLuaGraphPackages()) },
    )

    private val _state = MutableStateFlow<GraphTypeSelectionState>(GraphTypeSelectionState.Loading)
    val state = _state.asStateFlow()

    var selectedCatalogGraph: CatalogGraph? by mutableStateOf(null)
        private set

    /** Updates the catalog choice used for the selector label and highlight; does not load its configuration. */
    fun updateSelectedCatalogGraph(graph: CatalogGraph?) {
        selectedCatalogGraph = graph
    }

    /** Called by the shared measured canvas; acquiring by affinity preserves package-local closures. */
    suspend fun callIconCanvas(function: LuaValueHandle, context: LuaValueAccessor): LuaValueHandle = withContext(defaultDispatcher) {
        luaEngine.callLuaFunctionWithLock(function, context)
    }

    init {
        viewModelScope.launch {
            val storedGraphs = try {
                loadStoredGraphs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not load stored graph packages")
                emptyList()
            }
            if (storedGraphs.isNotEmpty()) {
                _state.value = GraphTypeSelectionState.Ready(mergeGraphOptions(storedGraphs, emptyList()))
            }
            try {
                catalogGraphs.collect {
                    _state.value = GraphTypeSelectionState.Ready(mergeGraphOptions(storedGraphs, it))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not load graph catalog")
                // Keep local choices usable offline; a failed refresh must not discard cached choices.
                val current = _state.value as? GraphTypeSelectionState.Ready
                _state.value = GraphTypeSelectionState.Ready(current?.graphs.orEmpty(), loadFailed = true)
            }
        }
    }
}

/** The selector needs one version per ID, even when several minor versions still receive patches. */
internal suspend fun GraphCatalog.latestPackages() = readPackages(
    supportedEntries.groupBy { it.id }.values.map { versions -> versions.maxBy { it.version.toVersion() } }
).values.toList()

/** Highest supported semantic version per ID; stored bytes win equal-version ties, as on save. */
internal fun mergeGraphOptions(stored: List<CatalogGraph>, catalog: List<CatalogGraph>): List<CatalogGraph> =
    (stored + catalog).groupBy { it.packageData.packageId }.values.map { versions ->
        versions.maxBy { it.packageData.version.toVersion() }
    }
