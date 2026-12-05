package com.samco.trackandgraph.graphstatinput.catalog

import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.downloader.DownloadResult
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.remoteconfig.FakeRemoteConfigProvider
import com.samco.trackandgraph.remoteconfig.testEndpoints
import com.samco.trackandgraph.storage.CachedFile
import com.samco.trackandgraph.storage.FileCache
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.*
import java.net.URI
import kotlin.io.encoding.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class ProductionGraphCatalogRepositoryTest {
    private val downloader = mock<FileDownloader>()
    private val cache = mock<FileCache>()
    private val parser = mock<GraphCatalogParser>()
    private val json = Json { ignoreUnknownKeys = true }
    private val signature = SignatureData("fixture.pub", "ECDSA-P256-SHA256", "fixture")
    private val catalogUrl = URI(testEndpoints.graphCatalogueLocation)
    private val signatureUrl = URI(testEndpoints.graphCatalogueSignature)
    private val key = ProductionGraphCatalogRepository.CACHE_KEY
    private val oldGraphs = listOf(graph("old"))
    private val newGraphs = listOf(graph("new"))

    private fun graph(id: String) = CatalogGraph(
        LuaGraphPackage(id, "5.0.0", byteArrayOf()), TranslatedString.Simple(id),
    )

    private fun record(bytes: String, url: String = testEndpoints.graphCatalogueLocation) = json.encodeToString(
        CachedGraphCatalog(Base64.encode(bytes.toByteArray()), signature, url)
    ).toByteArray()

    @Test
    fun `cached catalog is emitted before conditional download and 304 avoids signature fetch`() = runTest {
        val emitted = mutableListOf<List<CatalogGraph>>()
        val finishRefresh = CompletableDeferred<Unit>()
        whenever(cache.getFile(key)).thenReturn(CachedFile(record("old"), "old-etag"))
        whenever(parser.parse(any(), any())).thenReturn(oldGraphs)
        val downloads = object : FileDownloader by downloader {
            override suspend fun downloadFileWithETag(url: URI, ifNoneMatch: String?): DownloadResult {
                assertEquals(catalogUrl, url)
                assertEquals("old-etag", ifNoneMatch)
                finishRefresh.await()
                return DownloadResult.UseCache
            }
        }
        val loading = launch {
            repository(StandardTestDispatcher(testScheduler), downloads).graphs().onEach { emitted += it }.toList()
        }
        runCurrent()
        assertEquals(listOf(oldGraphs), emitted)
        finishRefresh.complete(Unit)
        loading.join()
        assertEquals(listOf(oldGraphs), emitted)
        verify(downloader, never()).downloadFileToBytes(any())
        verify(cache, never()).storeFile(any(), any(), anyOrNull())
    }

    @Test
    fun `changed catalog emits again and stores archive signature and new etag together`() = runTest {
        whenever(cache.getFile(key)).thenReturn(CachedFile(record("old"), "old-etag"))
        whenever(parser.parse(any(), any())).thenReturn(oldGraphs, newGraphs)
        whenever(downloader.downloadFileWithETag(catalogUrl, "old-etag"))
            .thenReturn(DownloadResult.Downloaded("new".toByteArray(), "new-etag"))
        whenever(downloader.downloadFileToBytes(signatureUrl)).thenReturn(json.encodeToString(signature).toByteArray())
        val result = repository(StandardTestDispatcher(testScheduler)).graphs().toList()
        assertEquals(listOf(oldGraphs, newGraphs), result)
        val stored = argumentCaptor<ByteArray>()
        verify(cache).storeFile(eq(key), stored.capture(), eq("new-etag"))
        assertArrayEquals(record("new"), stored.firstValue)
    }

    @Test
    fun `changed endpoint can display cached graphs but does not reuse another URLs etag`() = runTest {
        whenever(cache.getFile(key)).thenReturn(CachedFile(record("old", "https://old.example/catalog.zip"), "old-etag"))
        whenever(parser.parse(any(), any())).thenReturn(oldGraphs, newGraphs)
        whenever(downloader.downloadFileWithETag(catalogUrl, null))
            .thenReturn(DownloadResult.Downloaded("new".toByteArray(), "new-etag"))
        whenever(downloader.downloadFileToBytes(signatureUrl)).thenReturn(json.encodeToString(signature).toByteArray())
        assertEquals(listOf(oldGraphs, newGraphs), repository(StandardTestDispatcher(testScheduler)).graphs().toList())
        verify(downloader).downloadFileWithETag(catalogUrl, null)
    }

    @Test
    fun `offline refresh preserves cached catalog`() = runTest {
        whenever(cache.getFile(key)).thenReturn(CachedFile(record("old"), "etag"))
        whenever(parser.parse(any(), any())).thenReturn(oldGraphs)
        assertEquals(listOf(oldGraphs), repository(StandardTestDispatcher(testScheduler)).graphs().toList())
        verify(cache, never()).storeFile(any(), any(), anyOrNull())
    }

    @Test
    fun `invalid update does not replace usable cache`() = runTest {
        whenever(cache.getFile(key)).thenReturn(CachedFile(record("old"), "etag"))
        whenever(parser.parse(any(), any())).thenReturn(oldGraphs).thenThrow(IllegalArgumentException("Bad signature"))
        whenever(downloader.downloadFileWithETag(catalogUrl, "etag"))
            .thenReturn(DownloadResult.Downloaded("new".toByteArray(), "new-etag"))
        whenever(downloader.downloadFileToBytes(signatureUrl)).thenReturn(json.encodeToString(signature).toByteArray())
        assertEquals(listOf(oldGraphs), repository(StandardTestDispatcher(testScheduler)).graphs().toList())
        verify(cache, never()).storeFile(any(), any(), anyOrNull())
    }

    @Test
    fun `invalid cached data does not send its etag and fresh catalog can recover`() = runTest {
        whenever(cache.getFile(key)).thenReturn(CachedFile("bad json".toByteArray(), "bad-etag"))
        whenever(parser.parse(any(), any())).thenReturn(newGraphs)
        whenever(downloader.downloadFileWithETag(catalogUrl, null))
            .thenReturn(DownloadResult.Downloaded("new".toByteArray(), null))
        whenever(downloader.downloadFileToBytes(signatureUrl)).thenReturn(json.encodeToString(signature).toByteArray())
        assertEquals(listOf(newGraphs), repository(StandardTestDispatcher(testScheduler)).graphs().toList())
        verify(downloader).downloadFileWithETag(catalogUrl, null)
    }

    @Test
    fun `first load failure is reported rather than an empty successful catalog`() = runTest {
        try {
            repository(StandardTestDispatcher(testScheduler)).graphs().toList()
            fail("Expected failure")
        } catch (_: IllegalStateException) {
            verify(cache, never()).storeFile(any(), any(), anyOrNull())
        }
    }

    private fun repository(dispatcher: CoroutineDispatcher, downloads: FileDownloader = downloader) = ProductionGraphCatalogRepository(
        FakeRemoteConfigProvider(), downloads, cache, parser, json, dispatcher,
    )
}
