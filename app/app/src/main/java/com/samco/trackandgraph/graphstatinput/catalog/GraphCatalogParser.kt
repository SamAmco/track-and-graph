package com.samco.trackandgraph.graphstatinput.catalog

import android.content.Context
import com.samco.trackandgraph.catalog.CatalogSignatureVerifier
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.LuaVMLock
import com.samco.trackandgraph.data.lua.ZipLuaScriptAccessor
import com.samco.trackandgraph.data.lua.LuaScriptAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import io.github.z4kn4fein.semver.toVersion
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject

@Serializable
internal data class GraphCatalogIndex(val graphs: List<GraphCatalogEntry>)

@Serializable
data class GraphCatalogEntry(
    val id: String,
    val version: String,
    val deprecated: Int? = null,
    val archive: String,
)

/** All signed versions are retained. Consumers choose which compatible entries to inflate. */
class GraphCatalog internal constructor(
    val entries: List<GraphCatalogEntry>,
    private val apiLevel: Int,
    private val readArchives: suspend (Set<String>) -> Map<String, ByteArray>,
) {
    val supportedEntries = entries.filter { entry ->
        val version = entry.version.toVersion()
        require(entry.id.isNotBlank() && version.major >= 1)
        require(entry.deprecated == null || entry.deprecated >= 1)
        version.major <= apiLevel && (entry.deprecated == null || entry.deprecated > apiLevel)
    }

    suspend fun readPackages(selected: Collection<GraphCatalogEntry>): Map<GraphCatalogEntry, LuaGraphPackage> {
        if (selected.isEmpty()) return emptyMap()
        require(supportedEntries.containsAll(selected))
        val archives = readArchives(selected.map { it.archive }.toSet())
        return selected.mapNotNull { entry ->
            val bytes = archives[entry.archive]
            if (bytes == null) {
                Timber.w("Missing graph package: ${entry.archive}")
                return@mapNotNull null
            }
            entry to LuaGraphPackage(entry.id, entry.version, bytes)
        }.toMap()
    }
}
class GraphCatalogParser @Inject constructor(
    private val verifier: CatalogSignatureVerifier,
    private val luaEngine: LuaEngine,
    private val json: Json,
    @IODispatcher val io: CoroutineDispatcher,
    @ApplicationContext private val context: Context,
) {
    /** Verify the complete index without evaluating any graph scripts. */
    suspend fun parse(archive: ByteArray, signature: SignatureData): GraphCatalog = withContext(io) {
        verifier.verify(archive, signature)
        val indexBytes = requireNotNull(readEntries(archive, setOf("catalog.json"))["catalog.json"]) {
            "Graph catalog is missing catalog.json"
        }
        val index = json.decodeFromString<GraphCatalogIndex>(indexBytes.toString(Charsets.UTF_8))
        val lock = luaEngine.acquireVM()
        val apiLevel = try {
            luaEngine.getMaxApiLevel(lock)
        } finally {
            luaEngine.releaseVM(lock)
        }
        GraphCatalog(index.graphs, apiLevel) { names ->
            withContext(io) { readEntries(archive, names) }
        }
    }

    /** Only the selector needs Lua descriptors, for both local and catalog packages. */
    suspend fun parsePackages(packages: List<LuaGraphPackage>): List<CatalogGraph> = withContext(io) {
        if (packages.isEmpty()) return@withContext emptyList()
        val lock = luaEngine.acquireVM()
        try {
            val apiLevel = luaEngine.getMaxApiLevel(lock)
            packages.mapNotNull { readPackage(lock, it, apiLevel) }
        } finally {
            luaEngine.releaseVM(lock)
        }
    }

    private fun readPackage(lock: LuaVMLock, packageData: LuaGraphPackage, apiLevel: Int): CatalogGraph? {
        return try {
            val version = packageData.version.toVersion()
            require(packageData.packageId.isNotBlank() && version.major >= 1)
            if (version.major > apiLevel) return null
            val accessor = ZipLuaScriptAccessor(packageData.archive)
            val descriptor = luaEngine.runLuaScript(lock, accessor)
            require(descriptor["purpose"]?.asString() == "GRAPH")
            require(descriptor["id"]?.asString() == packageData.packageId &&
                descriptor["version"]?.asString() == packageData.version) {
                "Graph package identity differs from its stored or catalog identity"
            }
            val deprecated = descriptor["deprecated"]?.asDouble()
            require(deprecated == null || (deprecated.isFinite() && deprecated >= 1 && deprecated % 1 == 0.0))
            if (deprecated != null && deprecated <= apiLevel) return null
            val title = descriptor["title"]
            val translatedTitle = title?.asString()?.let(TranslatedString::Simple)
                ?: title?.asStringMap()?.takeIf { it.isNotEmpty() }?.let(TranslatedString::Translations)
                ?: error("Graph package has no title: ${packageData.packageId}")
            CatalogGraph(
                packageData = packageData,
                title = translatedTitle,
                icon = readIcon(descriptor["icon"], accessor),
                // Snapshot access is type-strict; live handles also coerce numeric strings.
                sortPriority = descriptor["sort_priority"]?.snapshot()?.asDouble()?.takeIf { it.isFinite() },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Skipping invalid graph package ${packageData.packageId} ${packageData.version}")
            null
        }
    }

    /**
     * Descriptor `icon` is either a package-relative image path or a `canvas.create` function.
     * Canvas callbacks are retained on their originating VM, not executed during catalog parsing.
     * The host invokes them under an affinity lock once their actual pixel bounds are measured.
     * Icons have no graph inputs or configuration; a missing/broken icon uses the native fallback.
     */
    private fun readIcon(icon: LuaValueHandle?, accessor: LuaScriptAccessor): CatalogGraphIcon? {
        if (icon == null) return null
        return try {
            icon.asString()?.let { path ->
                return CatalogGraphIcon.Image(requireNotNull(accessor.readAsset(path)) { "Missing icon asset: $path" })
            }
            val draw = requireNotNull(icon.asFunction()) { "Graph icon must be a canvas function or asset path" }
            CatalogGraphIcon.Canvas(draw)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Could not load graph icon")
            null
        }
    }

    // Indexed access also handles STORED entries with descriptors. No open file is retained
    // across flow emissions, including when a consumer needs only the index.
    private fun readEntries(archive: ByteArray, names: Set<String>): Map<String, ByteArray> {
        val file = File.createTempFile("graph-catalog-", ".zip", context.cacheDir)
        try {
            file.writeBytes(archive)
            return ZipFile(file).use { readEntries(it, names) }
        } finally {
            file.delete()
        }
    }

    private fun readEntries(zip: ZipFile, names: Set<String>): Map<String, ByteArray> = buildMap {
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (!entry.isDirectory && entry.name in names) {
                require(!containsKey(entry.name)) { "Duplicate catalog entry: ${entry.name}" }
                put(entry.name, zip.getInputStream(entry).use { it.readBytes() })
            }
        }
    }
}
