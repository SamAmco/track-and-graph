package com.samco.trackandgraph.graphstatview

import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.storage.FileCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Measurements cover only the graph body: the heading is laid out normally while loading. */
data class GraphHeightKey(
    val graphId: Long,
    val type: GraphStatType,
    val widthPx: Int,
    val density: Float,
    val fontScale: Float,
    val locale: String,
)

/** App-wide, bounded cache for list-mode graphs. All disk access and serialization run on the IO scope. */
@Singleton
class GraphHeightCache internal constructor(
    private val fileCache: FileCache,
    scope: CoroutineScope,
) {
    @Inject
    constructor(fileCache: FileCache, @IODispatcher dispatcher: CoroutineDispatcher) :
        this(fileCache, CoroutineScope(SupervisorJob() + dispatcher))

    private val lock = Any()
    // Insertion order doubles as measurement recency, including after a disk round trip.
    private val heights = LinkedHashMap<GraphHeightKey, Float>()
    private val writes = Channel<Unit>(Channel.CONFLATED)
    private val _loaded = MutableStateFlow(false)
    val loaded = _loaded.asStateFlow()

    init {
        scope.launch { runPersistence() }
    }

    /** Synchronous memory lookup; heights are stored in dp to keep fallback density safe. */
    fun estimate(key: GraphHeightKey): Float = synchronized(lock) {
        (heights[key]
            ?: sameGraphHeight(key)
            ?: sameTypeHeight(key)
            ?: fallbackHeight(key.type)).also { height ->
            Timber.tag(LOG_TAG).d(
                "estimate graph=%d widthPx=%d heightDp=%.2f exact=%s",
                key.graphId, key.widthPx, height, heights.containsKey(key),
            )
        }
    }

    private fun sameGraphHeight(key: GraphHeightKey): Float? =
        heights.entries.toList().asReversed()
            .filter { (candidate, _) -> isSameGraph(candidate, key) }
            .minByOrNull { (candidate, _) -> distance(candidate, key) }
            ?.value

    private fun sameTypeHeight(key: GraphHeightKey): Float? {
        if (key.type == GraphStatType.LUA_SCRIPT) return null
        val samples = heights.entries.toList().asReversed()
            .filter { (candidate, _) -> canBorrowHeight(candidate, key) }
            .groupBy { (candidate, _) -> candidate.graphId }
            .values
            // Each graph gets one vote, using its closest context (most recent on ties).
            .map { measurements ->
                measurements.minBy { (candidate, _) -> distance(candidate, key) }.value
            }
        return medianHeight(samples)
    }

    private fun isSameGraph(candidate: GraphHeightKey, key: GraphHeightKey): Boolean =
        candidate.graphId == key.graphId && candidate.type == key.type

    private fun canBorrowHeight(candidate: GraphHeightKey, key: GraphHeightKey): Boolean =
        candidate.type == key.type && hasSimilarContext(candidate, key)

    private fun hasSimilarContext(candidate: GraphHeightKey, key: GraphHeightKey): Boolean =
        candidate.locale == key.locale &&
            abs(candidate.fontScale - key.fontScale) <= MAX_FONT_SCALE_DIFFERENCE &&
            relativeWidthDifference(candidate, key) <= MAX_RELATIVE_WIDTH_DIFFERENCE

    private fun relativeWidthDifference(a: GraphHeightKey, b: GraphHeightKey): Float =
        abs(a.widthPx / a.density - b.widthPx / b.density) /
            (b.widthPx / b.density).coerceAtLeast(1f)

    private fun medianHeight(samples: List<Float>): Float? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else sorted[middle - 1] / 2f + sorted[middle] / 2f
    }

    fun record(key: GraphHeightKey, heightDp: Float) {
        if (!valid(key, heightDp)) return
        synchronized(lock) {
            if (heights[key] == heightDp) return
            heights.remove(key)
            heights[key] = heightDp
            trim()
        }
        Timber.tag(LOG_TAG).d(
            "record graph=%d widthPx=%d heightDp=%.2f", key.graphId, key.widthPx, heightDp,
        )
        writes.trySend(Unit)
    }

    private fun trim() {
        while (heights.size > MAX_ENTRIES) heights.remove(heights.keys.first())
    }

    @OptIn(FlowPreview::class)
    private suspend fun runPersistence() {
        try {
            val restored = fileCache.getFile(FILE_KEY)?.data?.let(::decode).orEmpty()
            Timber.tag(LOG_TAG).d("restored %d measurements", restored.size)
            synchronized(lock) {
                // A graph may finish rendering before startup IO finishes. Fresh values win.
                val fresh = heights.toMap()
                heights.clear()
                heights.putAll(restored)
                fresh.forEach { (key, value) ->
                    heights.remove(key)
                    heights[key] = value
                }
                trim()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Ignoring unreadable graph height cache")
        } finally {
            _loaded.value = true
        }
        // One writer, after loading: an older snapshot can never overwrite a newer one.
        writes.receiveAsFlow().debounce(WRITE_DELAY_MS).collect {
            try {
                val snapshot = synchronized(lock) { heights.toMap() }
                fileCache.storeFile(FILE_KEY, encode(snapshot), null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Unable to persist graph height cache")
            }
        }
    }

    private fun distance(a: GraphHeightKey, b: GraphHeightKey): Float =
        relativeWidthDifference(a, b) +
            abs(a.fontScale - b.fontScale) * 2f +
            (if (a.locale == b.locale) 0f else 1f)

    private fun encode(entries: Map<GraphHeightKey, Float>): ByteArray =
        ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(VERSION)
                out.writeInt(entries.size)
                entries.forEach { (key, height) ->
                    out.writeLong(key.graphId)
                    out.writeUTF(key.type.name)
                    out.writeInt(key.widthPx)
                    out.writeFloat(key.density)
                    out.writeFloat(key.fontScale)
                    out.writeUTF(key.locale)
                    out.writeFloat(height)
                }
            }
        }.toByteArray()

    private fun decode(bytes: ByteArray): Map<GraphHeightKey, Float> =
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == VERSION)
            val count = input.readInt()
            require(count in 0..MAX_ENTRIES)
            val result = LinkedHashMap<GraphHeightKey, Float>()
            repeat(count) {
                val key = GraphHeightKey(
                    graphId = input.readLong(),
                    type = GraphStatType.valueOf(input.readUTF()),
                    widthPx = input.readInt(),
                    density = input.readFloat(),
                    fontScale = input.readFloat(),
                    locale = input.readUTF(),
                )
                val height = input.readFloat()
                require(valid(key, height))
                result[key] = height
            }
            require(input.available() == 0)
            result
        }

    private fun valid(key: GraphHeightKey, height: Float) =
        key.widthPx > 0 &&
            key.density.isFinite() && key.density > 0 &&
            key.fontScale.isFinite() && key.fontScale > 0 &&
            height.isFinite() && height > 0

    companion object {
        internal fun fallbackHeight(type: GraphStatType): Float = when (type) {
            GraphStatType.AVERAGE_TIME_BETWEEN, GraphStatType.LAST_VALUE -> 125f
            GraphStatType.LINE_GRAPH,
            GraphStatType.PIE_CHART,
            GraphStatType.TIME_HISTOGRAM,
            GraphStatType.BAR_CHART,
            GraphStatType.LUA_SCRIPT -> 240f
        }

        private const val LOG_TAG = "GraphHeightCache"
        private const val FILE_KEY = "graph-heights"
        private const val VERSION = 1
        private const val MAX_RELATIVE_WIDTH_DIFFERENCE = 0.1f
        private const val MAX_FONT_SCALE_DIFFERENCE = 0.05f
        private const val MAX_ENTRIES = 4_096
        private const val WRITE_DELAY_MS = 1_000L
    }
}
