package com.samco.trackandgraph.graphstatview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.samco.trackandgraph.data.database.dto.GraphOrStat
import com.samco.trackandgraph.graphstatview.GraphHeightCache
import com.samco.trackandgraph.graphstatview.GraphHeightKey

/** Shares cache keys and measurement without deciding when a renderer is ready. */
@Composable
internal fun GraphHeightCacheLayout(
    modifier: Modifier,
    graphOrStat: GraphOrStat,
    graphViewMode: GraphViewMode,
    content: @Composable (loadingHeight: Dp, measurementModifier: Modifier) -> Unit,
) {
    if (graphViewMode != GraphViewMode.ListMode) {
        Box(modifier) { content(GraphHeightCache.fallbackHeight(graphOrStat.type).dp, Modifier) }
        return
    }

    val cache = LocalGraphHeightCache.current
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales.toLanguageTags()
    BoxWithConstraints(modifier) {
        val key = GraphHeightKey(
            graphId = graphOrStat.id,
            type = graphOrStat.type,
            widthPx = constraints.maxWidth,
            density = density.density,
            fontScale = density.fontScale,
            locale = locale,
        )
        // Refresh once startup IO completes, without subscribing to every measurement.
        val loaded = cache?.loaded?.collectAsState()?.value
        val loadingHeight = remember(cache, key, loaded) {
            (cache?.estimate(key) ?: GraphHeightCache.fallbackHeight(key.type)).dp
        }
        val measurementModifier = if (cache != null) Modifier.onSizeChanged { size ->
            cache.record(key, with(density) { size.height.toDp().value })
        } else Modifier
        content(loadingHeight, measurementModifier)
    }
}

/** For synchronous renderers: measure their complete body, including legends and wrapping text. */
@Composable
internal fun MeasuredGraphBody(
    modifier: Modifier,
    graphOrStat: GraphOrStat,
    graphViewMode: GraphViewMode,
    content: @Composable () -> Unit,
) = GraphHeightCacheLayout(modifier, graphOrStat, graphViewMode) { _, measurementModifier ->
    Box(modifier = Modifier.fillMaxWidth().then(measurementModifier)) { content() }
}

@Composable
internal fun GraphLoadingView(modifier: Modifier, height: Dp) = Box(
    modifier = modifier.heightIn(min = height),
    contentAlignment = Alignment.Center,
) {
    CircularProgressIndicator(modifier = Modifier.testTag("loadingIndicator"))
}
