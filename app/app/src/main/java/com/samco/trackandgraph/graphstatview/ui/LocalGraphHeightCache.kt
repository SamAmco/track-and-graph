package com.samco.trackandgraph.graphstatview.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.samco.trackandgraph.graphstatview.GraphHeightCache

// Previews and standalone graph renders can use the type fallback without app dependencies.
val LocalGraphHeightCache = staticCompositionLocalOf<GraphHeightCache?> { null }
