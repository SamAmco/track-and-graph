package com.samco.trackandgraph.graphstatview

import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.storage.CachedFile
import com.samco.trackandgraph.storage.FileCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GraphHeightCacheTest {
    private val key = GraphHeightKey(7, GraphStatType.LUA_SCRIPT, 800, 2f, 1f, "en-GB")

    @Test
    fun `exact match wins and nearest same graph precedes type fallback`() = runTest {
        val cache = GraphHeightCache(MemoryFiles(), backgroundScope)
        cache.record(key, 380f)
        cache.record(key.copy(widthPx = 1600), 210f)
        assertEquals(380f, cache.estimate(key), 0f)
        assertEquals(380f, cache.estimate(key.copy(widthPx = 810)), 0f)
        assertEquals(380f, cache.estimate(key.copy(density = 3f)), 0f)
        assertEquals(240f, cache.estimate(key.copy(graphId = 8)), 0f)
        assertEquals(125f, cache.estimate(key.copy(type = GraphStatType.LAST_VALUE)), 0f)
    }

    @Test
    fun `native type fallback uses median with one closest measurement per graph`() = runTest {
        val cache = GraphHeightCache(MemoryFiles(), backgroundScope)
        val target = key.copy(type = GraphStatType.LINE_GRAPH)
        cache.record(target.copy(graphId = 10), 200f)
        cache.record(target.copy(graphId = 10, widthPx = 810), 220f)
        cache.record(target.copy(graphId = 11), 300f)
        cache.record(target.copy(graphId = 12), 1000f)
        assertEquals(300f, cache.estimate(target), 0f)
        cache.record(target.copy(graphId = 13), 400f)
        assertEquals(350f, cache.estimate(target), 0f)
    }

    @Test
    fun `same graph takes priority over other graphs even in a different context`() = runTest {
        val cache = GraphHeightCache(MemoryFiles(), backgroundScope)
        val target = key.copy(type = GraphStatType.LINE_GRAPH)
        cache.record(target.copy(graphId = 10), 200f)
        cache.record(target.copy(widthPx = 1600), 450f)
        assertEquals(450f, cache.estimate(target), 0f)
        cache.record(target, 500f)
        assertEquals(500f, cache.estimate(target), 0f)
    }

    @Test
    fun `type fallback excludes different types and dissimilar contexts`() = runTest {
        val cache = GraphHeightCache(MemoryFiles(), backgroundScope)
        val target = key.copy(type = GraphStatType.LINE_GRAPH)
        cache.record(target.copy(graphId = 10, widthPx = 1200), 800f)
        cache.record(target.copy(graphId = 11, fontScale = 1.5f), 800f)
        cache.record(target.copy(graphId = 12, locale = "de"), 800f)
        cache.record(target.copy(graphId = 13, type = GraphStatType.PIE_CHART), 800f)
        assertEquals(240f, cache.estimate(target), 0f)
        // A different pixel density with the same dp width is a similar context.
        cache.record(target.copy(graphId = 14, widthPx = 1200, density = 3f), 320f)
        assertEquals(320f, cache.estimate(target), 0f)
    }

    @Test
    fun `zero and negative graph IDs are cached and restored independently`() = runTest {
        val files = MemoryFiles()
        val cache = GraphHeightCache(files, backgroundScope)
        runCurrent()
        cache.record(key.copy(graphId = 0), 310f)
        cache.record(key.copy(graphId = -1), 420f)
        assertEquals(310f, cache.estimate(key.copy(graphId = 0)), 0f)
        assertEquals(420f, cache.estimate(key.copy(graphId = -1)), 0f)
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        val restored = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertEquals(310f, restored.estimate(key.copy(graphId = 0)), 0f)
        assertEquals(420f, restored.estimate(key.copy(graphId = -1)), 0f)
    }

    @Test
    fun `writes debounce and measurements survive restart`() = runTest {
        val files = MemoryFiles()
        val cache = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertTrue(cache.loaded.value)
        cache.record(key, 380f)
        runCurrent()
        advanceTimeBy(700)
        cache.record(key, 410f)
        runCurrent()
        advanceTimeBy(700)
        runCurrent()
        assertEquals(0, files.writeCount)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, files.writeCount)
        val restored = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertEquals(410f, restored.estimate(key), 0f)
        // Repeated layout callbacks at the same height should not trigger disk writes.
        cache.record(key, 410f)
        advanceTimeBy(2000)
        runCurrent()
        assertEquals(1, files.writeCount)
    }

    @Test
    fun `startup merge keeps fresh measurements and restores other contexts`() = runTest {
        val files = MemoryFiles()
        val original = GraphHeightCache(files, backgroundScope)
        runCurrent()
        original.record(key, 380f)
        original.record(key.copy(widthPx = 1600), 210f)
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        files.readGate = CompletableDeferred()
        val restored = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertFalse(restored.loaded.value)
        restored.record(key, 450f)
        files.readGate!!.complete(Unit)
        runCurrent()
        assertTrue(restored.loaded.value)
        assertEquals(450f, restored.estimate(key), 0f)
        assertEquals(210f, restored.estimate(key.copy(widthPx = 1600)), 0f)
    }

    @Test
    fun `corrupt snapshot and invalid measurements are harmless`() = runTest {
        val files = MemoryFiles().apply { bytes = byteArrayOf(1, 2, 3) }
        val cache = GraphHeightCache(files, backgroundScope)
        cache.record(key, Float.NaN)
        cache.record(key, 0f)
        cache.record(key.copy(density = 0f), 100f)
        runCurrent()
        assertTrue(cache.loaded.value)
        assertEquals(240f, cache.estimate(key), 0f)
        cache.record(key, 400f)
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        val restored = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertEquals(400f, restored.estimate(key), 0f)
    }

    @Test
    fun `cache evicts oldest measurements and persists a bounded snapshot`() = runTest {
        val files = MemoryFiles()
        val cache = GraphHeightCache(files, backgroundScope)
        runCurrent()
        repeat(4_097) { cache.record(key.copy(graphId = it + 1L), 500f) }
        assertEquals(240f, cache.estimate(key.copy(graphId = 1)), 0f)
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        val restored = GraphHeightCache(files, backgroundScope)
        runCurrent()
        assertEquals(500f, restored.estimate(key.copy(graphId = 4_097)), 0f)
        assertEquals(240f, restored.estimate(key.copy(graphId = 1)), 0f)
    }

    private class MemoryFiles : FileCache {
        var bytes: ByteArray? = null
        var writeCount = 0
        var readGate: CompletableDeferred<Unit>? = null
        override suspend fun getFile(key: String): CachedFile? {
            readGate?.await()
            return bytes?.let { CachedFile(it, null) }
        }
        override suspend fun storeFile(key: String, data: ByteArray, etag: String?) {
            bytes = data
            writeCount++
        }
        override suspend fun getETag(key: String): String? = null
        override suspend fun removeFile(key: String) { bytes = null }
        override suspend fun clearAll() { bytes = null }
    }
}
