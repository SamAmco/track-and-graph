package com.samco.trackandgraph.graphstatinput

import androidx.lifecycle.ViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.di.DefaultDispatcher
import com.samco.trackandgraph.lua.callLuaFunctionWithLock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface GraphTypeSelectionState {
    data object Loading : GraphTypeSelectionState
    data class Ready(val graphs: List<CatalogGraph>, val loadFailed: Boolean = false) : GraphTypeSelectionState
}

@HiltViewModel
class GraphTypeSelectionViewModel @Inject constructor(
    loadGraphOptions: LoadGraphOptions,
    private val luaEngine: LuaEngine,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    val state = loadGraphOptions().stateIn(
        viewModelScope, SharingStarted.Eagerly, GraphTypeSelectionState.Loading,
    )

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
}
