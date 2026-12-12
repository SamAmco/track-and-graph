package com.samco.trackandgraph.graphstatview.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.samco.trackandgraph.R
import com.samco.trackandgraph.data.database.dto.GraphOrStat
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import com.samco.trackandgraph.graphstatview.factories.viewdto.ILuaCustomGraphViewData
import com.samco.trackandgraph.graphstatview.factories.viewdto.ILuaGraphViewData
import com.samco.trackandgraph.graphstatview.factories.viewdto.ITextViewData
import com.samco.trackandgraph.lua.ui.LuaUiHost
import org.threeten.bp.OffsetDateTime

@Composable
internal fun LuaGraphView(
    modifier: Modifier,
    graphStatViewData: ILuaGraphViewData,
    graphViewMode: GraphViewMode,
    graphBackgroundColor: Color,
    timeMarker: OffsetDateTime? = null,
) {
    if (!graphStatViewData.hasData) {
        GraphErrorView(
            modifier = modifier,
            error = R.string.graph_stat_view_not_enough_data_graph,
        )
        return
    }

    val unwrapped = graphStatViewData.wrapped ?: return
    // Cache using the saved Lua graph's identity, even when it produces a native graph type.
    val graphOrStat = graphStatViewData.graphOrStat
    when (unwrapped) {
        is ILuaCustomGraphViewData -> LuaCustomGraphView(
            modifier = modifier,
            graphOrStat = graphOrStat,
            viewData = unwrapped,
            graphViewMode = graphViewMode,
        )
        is ITextViewData -> MeasuredGraphBody(modifier, graphOrStat, graphViewMode) {
            LuaTextView(textData = unwrapped)
        }
        else -> MeasuredGraphBody(modifier, graphOrStat, graphViewMode) {
            NativeGraphStatView(
                modifier = Modifier.fillMaxWidth(),
                graphStatViewData = unwrapped,
                graphViewMode = graphViewMode,
                graphBackgroundColor = graphBackgroundColor,
                timeMarker = timeMarker,
            )
        }
    }
}

/** Owns both the internal Lua render placeholder and measurement of the completed UI. */
@Composable
private fun LuaCustomGraphView(
    modifier: Modifier,
    graphOrStat: GraphOrStat,
    viewData: ILuaCustomGraphViewData,
    graphViewMode: GraphViewMode,
) = GraphHeightCacheLayout(modifier, graphOrStat, graphViewMode) { loadingHeight, measurementModifier ->
    LuaUiHost(
        modifier = Modifier.fillMaxWidth(),
        content = viewData.content,
        errorContent = { GraphThrowableError(error = it) },
        loadingContent = {
            if (graphViewMode == GraphViewMode.ListMode) {
                GraphLoadingView(Modifier.fillMaxWidth(), loadingHeight)
            }
        },
        contentModifier = measurementModifier,
        additionalParams = mapOf(
            "view_mode" to LuaValueSnapshot.StringValue(when (graphViewMode) {
                GraphViewMode.ListMode -> "LIST"
                is GraphViewMode.FullScreenMode -> "FULL_SCREEN"
            }),
        ),
    )
}
