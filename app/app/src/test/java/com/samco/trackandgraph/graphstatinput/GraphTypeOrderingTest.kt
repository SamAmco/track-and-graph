package com.samco.trackandgraph.graphstatinput

import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.data.localisation.TranslatedString
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphTypeOrderingTest {
    @Test
    fun `native priorities preserve existing order with heatmap after line graph`() {
        val options = GraphStatType.entries.map { GraphTypeOption.Native(it) } + graph("calendar-heatmap", 1.5)
        assertEquals(listOf(
            "native:LINE_GRAPH", "calendar-heatmap", "native:BAR_CHART", "native:PIE_CHART",
            "native:AVERAGE_TIME_BETWEEN", "native:TIME_HISTOGRAM", "native:LAST_VALUE", "native:LUA_SCRIPT",
        ), options.reversed().sortedWith(graphTypeOptionComparator).map { it.sortId })
    }

    @Test
    fun `negative and fractional priorities interleave while ties and missing priorities use IDs`() {
        val options = listOf(
            graph("unprioritised-z", null), graph("z", 2.25, "First alphabetically"),
            GraphTypeOption.Native(GraphStatType.LINE_GRAPH), graph("a", 2.25, "ZZZ"),
            graph("first", -10.5), graph("unprioritised-a", null), graph("last-finite", Double.MAX_VALUE),
        )
        val expected = listOf("first", "native:LINE_GRAPH", "a", "z", "last-finite", "unprioritised-a", "unprioritised-z")
        assertEquals(expected, options.sortedWith(graphTypeOptionComparator).map { it.sortId })
        assertEquals(expected, options.reversed().sortedWith(graphTypeOptionComparator).map { it.sortId })
    }

    private fun graph(id: String, priority: Double?, title: String = id) = GraphTypeOption.Package(
        CatalogGraph(LuaGraphPackage(id, "5.0.0", byteArrayOf()), TranslatedString.Simple(title), sortPriority = priority),
    )
}
