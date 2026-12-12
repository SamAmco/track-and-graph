package com.samco.trackandgraph.graphstatinput.catalog

import android.content.Context
import com.samco.trackandgraph.catalog.CatalogSignatureVerifier
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.data.lua.LuaEngine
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
internal data class GraphCatalogEntry(
    val id: String,
    val version: String,
    val deprecated: Int? = null,
    val archive: String,
)

/** Verify first, filter the JSON index, then evaluate only supported package entry points. */
class GraphCatalogParser @Inject constructor(
    private val verifier: CatalogSignatureVerifier,
    private val luaEngine: LuaEngine,
    private val json: Json,
    @IODispatcher val io: CoroutineDispatcher,
    @ApplicationContext private val context: Context,
) {
    suspend fun parse(archive: ByteArray, signature: SignatureData): List<CatalogGraph> = withContext(io){
        verifier.verify(archive, signature)
        // Use indexed access to selected entries. ZipFile also supports STORED data descriptors
        // from other ZIP writers, although our packer now uses stream-compatible DEFLATE.
        val file = File.createTempFile("graph-catalog-", ".zip", context.cacheDir)
        try {
            file.writeBytes(archive)
            return@withContext ZipFile(file).use { zip -> parseVerifiedCatalog(zip) }
        } finally {
            file.delete()
        }
    }

    private suspend fun parseVerifiedCatalog(zip: ZipFile): List<CatalogGraph> {
        val indexBytes = requireNotNull(readEntries(zip, setOf("catalog.json"))["catalog.json"]) {
            "Graph catalog is missing catalog.json"
        }
        val index = json.decodeFromString<GraphCatalogIndex>(indexBytes.toString(Charsets.UTF_8))
        val lock = luaEngine.acquireVM()
        try {
            val apiLevel = luaEngine.getMaxApiLevel(lock)
            val supported = index.graphs.filter { entry ->
                val version = entry.version.toVersion()
                require(entry.id.isNotBlank() && version.major >= 1)
                require(entry.deprecated == null || entry.deprecated >= 1)
                version.major <= apiLevel && (entry.deprecated == null || entry.deprecated > apiLevel)
            }.groupBy { it.id }.values.map { versions -> versions.maxBy { it.version.toVersion() } }
            val packages = readEntries(zip, supported.map { it.archive }.toSet())
            return supported.mapNotNull { entry ->
                try {
                    val bytes = requireNotNull(packages[entry.archive]) { "Missing graph package: ${entry.archive}" }
                    val accessor = ZipLuaScriptAccessor(bytes)
                    val descriptor = luaEngine.runLuaScript(lock, accessor)
                    require(descriptor["purpose"]?.asString() == "GRAPH")
                    require(descriptor["id"]?.asString() == entry.id && descriptor["version"]?.asString() == entry.version) {
                        "Graph package identity differs from its catalog index"
                    }
                    val title = descriptor["title"]
                    val translatedTitle = title?.asString()?.let(TranslatedString::Simple)
                        ?: title?.asStringMap()?.takeIf { it.isNotEmpty() }?.let(TranslatedString::Translations)
                        ?: error("Graph package has no title: ${entry.id}")
                    CatalogGraph(
                        packageData = LuaGraphPackage(entry.id, entry.version, bytes),
                        title = translatedTitle,
                        icon = readIcon(descriptor["icon"], accessor),
                        // Snapshot access is type-strict; live handles also coerce numeric strings.
                        sortPriority = descriptor["sort_priority"]?.snapshot()?.asDouble()?.takeIf { it.isFinite() },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Skipping invalid catalog graph ${entry.id}")
                    null
                }
            }
        } finally {
            luaEngine.releaseVM(lock)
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
