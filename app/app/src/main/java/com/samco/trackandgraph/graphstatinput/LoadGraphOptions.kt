package com.samco.trackandgraph.graphstatinput

import com.samco.trackandgraph.data.interactor.DataInteractor
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalog
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogParser
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogRepository
import io.github.z4kn4fein.semver.toVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject

/** Show local imports immediately, then merge each verified catalog with the same local snapshot. */
class LoadGraphOptions @Inject constructor(
    private val dataInteractor: DataInteractor,
    private val repository: GraphCatalogRepository,
    private val parser: GraphCatalogParser,
) {
    operator fun invoke(): Flow<GraphTypeSelectionState.Ready> = flow {
        val stored = try {
            parser.parsePackages(dataInteractor.getLuaGraphPackages())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Could not load stored graph packages")
            emptyList()
        }

        var options = mergeGraphOptions(stored, emptyList())
        if (options.isNotEmpty()) emit(GraphTypeSelectionState.Ready(options))

        val updates = repository.catalogs()
            .map { catalog ->
                val latest = parser.parsePackages(catalog.latestPackages())
                options = mergeGraphOptions(stored, latest)
                GraphTypeSelectionState.Ready(options)
            }
            .catch { error ->
                if (error is CancellationException || error !is Exception) throw error
                Timber.w(error, "Could not load graph catalog")
                emit(GraphTypeSelectionState.Ready(options, loadFailed = true))
            }
        emitAll(updates)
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
