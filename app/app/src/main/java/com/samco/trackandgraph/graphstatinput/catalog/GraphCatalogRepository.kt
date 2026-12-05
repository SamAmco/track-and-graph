package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import kotlinx.coroutines.flow.Flow

/** Detached metadata and package bytes; no live Lua values are retained by the selector. */
class CatalogGraph(val packageData: LuaGraphPackage, val title: TranslatedString)

interface GraphCatalogRepository {
    /** Emits cached graphs first, then any verified update. Refresh failure preserves cached graphs. */
    fun graphs(): Flow<List<CatalogGraph>>
}
