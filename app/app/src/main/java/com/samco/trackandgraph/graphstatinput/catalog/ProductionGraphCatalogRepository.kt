package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.downloader.DownloadResult
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.remoteconfig.RemoteConfigProvider
import com.samco.trackandgraph.storage.FileCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.net.URI
import javax.inject.Inject
import kotlin.io.encoding.Base64

/** One cache record keeps the verified archive and its signature together, along with its ETag. */
@Serializable
internal data class CachedGraphCatalog(val archive: String, val signature: SignatureData, val catalogUrl: String)

class ProductionGraphCatalogRepository @Inject constructor(
    private val remoteConfigProvider: RemoteConfigProvider,
    private val fileDownloader: FileDownloader,
    private val fileCache: FileCache,
    private val parser: GraphCatalogParser,
    private val json: Json,
    @IODispatcher private val io: CoroutineDispatcher,
) : GraphCatalogRepository {
    override fun catalogs() = flow {
        var cachedCatalog: GraphCatalog? = null
        var etag: String? = null
        var cachedUrl: String? = null
        try {
            fileCache.getFile(CACHE_KEY)?.let { cached ->
                val record = json.decodeFromString<CachedGraphCatalog>(cached.data.toString(Charsets.UTF_8))
                cachedCatalog = parser.parse(Base64.decode(record.archive), record.signature)
                etag = cached.etag
                cachedUrl = record.catalogUrl
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Ignoring invalid cached graph catalog")
        }
        cachedCatalog?.let { emit(it) }

        try {
            val endpoints = requireNotNull(remoteConfigProvider.getRemoteConfiguration()).endpoints
            // An ETag identifies a representation at one URL, not every future configured endpoint.
            val requestETag = etag.takeIf { cachedUrl == endpoints.graphCatalogueLocation }
            when (val result = fileDownloader.downloadFileWithETag(URI(endpoints.graphCatalogueLocation), requestETag)) {
                is DownloadResult.Downloaded -> {
                    val signatureBytes = requireNotNull(
                        fileDownloader.downloadFileToBytes(URI(endpoints.graphCatalogueSignature))
                    ) { "Could not download graph catalog signature" }
                    val signature = json.decodeFromString<SignatureData>(signatureBytes.toString(Charsets.UTF_8))
                    val catalog = parser.parse(result.data, signature)
                    // Never replace a usable cache with unsigned, invalid, or mismatched content.
                    val record = CachedGraphCatalog(Base64.encode(result.data), signature, endpoints.graphCatalogueLocation)
                    try {
                        fileCache.storeFile(CACHE_KEY, json.encodeToString(record).toByteArray(), result.etag)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.w(e, "Could not cache graph catalog")
                    }
                    emit(catalog)
                }
                DownloadResult.UseCache -> check(cachedCatalog != null) { "No valid graph catalog for HTTP 304" }
                null -> error("Could not download graph catalog")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cachedCatalog == null) throw e
            Timber.w(e, "Graph catalog refresh failed; keeping cached graphs")
        }
    }.flowOn(io)

    internal companion object {
        const val CACHE_KEY = "graph_catalogue"
    }
}
