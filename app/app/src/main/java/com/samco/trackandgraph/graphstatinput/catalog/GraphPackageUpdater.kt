package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.data.database.dto.LuaGraphPackageVersion
import com.samco.trackandgraph.data.interactor.GraphHelper
import com.samco.trackandgraph.data.lua.LuaEngineSwitch
import com.samco.trackandgraph.data.lua.ZipLuaScriptAccessor
import io.github.z4kn4fein.semver.toVersion
import io.github.z4kn4fein.semver.toVersionOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** One background check per process. Package IDs are global, including local imports. */
@Singleton
class GraphPackageUpdater @Inject constructor(
    private val repository: GraphCatalogRepository,
    private val luaEngineSwitch: LuaEngineSwitch,
) {
    private val mutex = Mutex()
    private var checked = false

    suspend fun checkOnce(graphs: GraphHelper) = mutex.withLock {
        if (checked || !luaEngineSwitch.enabled) return
        try {
            val installed = graphs.getLuaGraphPackageVersions()
            if (installed.isNotEmpty()) applyPatches(graphs, installed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Could not check for graph package updates")
        }
        checked = true
    }

    private suspend fun applyPatches(graphs: GraphHelper, installed: List<LuaGraphPackageVersion>) {
        // Use the freshest verified index, including the cached one on 304 or offline.
        // Applying both emissions could install a patch withdrawn in the fresh catalog.
        val catalog = repository.catalogs().last()
        val updates = catalog.patchUpdates(installed)
        for ((entry, target) in catalog.readPackages(updates.keys)) {
            try {
                // Check archive structure and UTF-8 without executing the graph.
                ZipLuaScriptAccessor(target.archive).mainScript()
                graphs.upgradeLuaGraphPackage(target, updates.getValue(entry))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Skipping graph patch ${entry.id} ${entry.version}")
            }
        }
    }
}

/** A patch must accept all saved configurations and input keys from its major/minor line. */
internal fun GraphCatalog.patchUpdates(
    installed: List<LuaGraphPackageVersion>,
): Map<GraphCatalogEntry, List<String>> {
    val byId = supportedEntries.groupBy { it.id }
    val updates = mutableMapOf<GraphCatalogEntry, MutableList<String>>()
    for ((id, version) in installed) {
        val current = version.toVersionOrNull() ?: continue
        val target = byId[id]?.filter { entry ->
            val candidate = entry.version.toVersion()
            candidate.isStable && candidate.major == current.major && candidate.minor == current.minor &&
                candidate.patch > current.patch
        }?.maxByOrNull { it.version.toVersion() } ?: continue
        updates.getOrPut(target) { mutableListOf() }.add(version)
    }
    return updates
}
