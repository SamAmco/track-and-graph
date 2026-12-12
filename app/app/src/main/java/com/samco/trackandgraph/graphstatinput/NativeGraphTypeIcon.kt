package com.samco.trackandgraph.graphstatinput

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.samco.trackandgraph.R
import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.ui.ui.largeIconSize

/** Shared 24-unit silhouettes, tinted by the surrounding theme like the app's action icons. */
@Composable
internal fun NativeGraphTypeIcon(type: GraphStatType) {
    val resource = when (type) {
        GraphStatType.LINE_GRAPH -> R.drawable.graph_type_line
        GraphStatType.BAR_CHART -> R.drawable.graph_type_bar
        GraphStatType.PIE_CHART -> R.drawable.graph_type_pie
        GraphStatType.AVERAGE_TIME_BETWEEN -> R.drawable.graph_type_average_time_between
        GraphStatType.TIME_HISTOGRAM -> R.drawable.graph_type_histogram
        GraphStatType.LAST_VALUE -> R.drawable.graph_type_last_value
        GraphStatType.LUA_SCRIPT -> R.drawable.graph_type_lua
    }
    Icon(painterResource(resource), contentDescription = null, modifier = Modifier.size(largeIconSize))
}
