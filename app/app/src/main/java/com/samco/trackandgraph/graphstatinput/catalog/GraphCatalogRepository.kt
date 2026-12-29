package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import kotlinx.coroutines.flow.Flow

/** Package metadata and bytes, with an optional VM-affine canvas callback retained for its icon. */
class CatalogGraph(
    val packageData: LuaGraphPackage,
    val title: TranslatedString,
    val icon: CatalogGraphIcon? = null,
    /** Finite descriptor priority; null sorts after explicitly prioritised graphs. */
    val sortPriority: Double? = null,
)

/** Canvas icons use the same measured drawing contract as ordinary Lua UI canvases. */
sealed interface CatalogGraphIcon {
    /** Stable callback handle; invoked under its VM lock once measured bounds are available. */
    data class Canvas(val draw: LuaValueHandle) : CatalogGraphIcon

    /** Encoded image bytes from this graph's package (e.g. PNG or WebP), not an external URI. */
    class Image(val bytes: ByteArray) : CatalogGraphIcon

}

interface GraphCatalogRepository {
    /** Emits the cached catalog first, then any verified update. Refresh failure preserves cached graphs. */
    fun catalogs(): Flow<GraphCatalog>
}
