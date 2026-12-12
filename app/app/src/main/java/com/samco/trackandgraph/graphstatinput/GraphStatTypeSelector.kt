/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Track & Graph is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Track & Graph. If not, see <https://www.gnu.org/licenses/>.
 */
package com.samco.trackandgraph.graphstatinput

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samco.trackandgraph.R
import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraph
import com.samco.trackandgraph.ui.theming.DialogTheme
import com.samco.trackandgraph.ui.theming.TnGComposeTheme
import com.samco.trackandgraph.ui.theming.tngColors
import com.samco.trackandgraph.ui.ui.ContinueCancelButtons
import com.samco.trackandgraph.ui.ui.CustomDialog
import com.samco.trackandgraph.ui.ui.DialogWidth
import com.samco.trackandgraph.ui.ui.DialogInputSpacing
import com.samco.trackandgraph.ui.ui.FadingScrollColumn
import com.samco.trackandgraph.ui.ui.InputSpacingLarge
import com.samco.trackandgraph.ui.ui.LabeledRow
import com.samco.trackandgraph.ui.ui.SelectorButton
import com.samco.trackandgraph.ui.ui.buttonSize
import com.samco.trackandgraph.ui.ui.cardElevation
import com.samco.trackandgraph.ui.ui.cardPadding
import com.samco.trackandgraph.ui.ui.dialogInputSpacing
import com.samco.trackandgraph.ui.ui.halfDialogInputSpacing
import com.samco.trackandgraph.ui.ui.inputSpacingLarge
import com.samco.trackandgraph.ui.ui.largeIconSize
import com.samco.trackandgraph.ui.ui.resolve

internal sealed interface GraphTypeOption {
    val sortPriority: Double
    val sortId: String

    data class Native(val type: GraphStatType) : GraphTypeOption {
        override val sortPriority: Double get() = when (type) {
            GraphStatType.LINE_GRAPH -> 1.0
            GraphStatType.BAR_CHART -> 2.0
            GraphStatType.PIE_CHART -> 3.0
            GraphStatType.AVERAGE_TIME_BETWEEN -> 4.0
            GraphStatType.TIME_HISTOGRAM -> 5.0
            GraphStatType.LAST_VALUE -> 6.0
            GraphStatType.LUA_SCRIPT -> 7.0
        }
        override val sortId: String get() = "native:${type.name}"
    }

    data class Package(val graph: CatalogGraph) : GraphTypeOption {
        override val sortPriority: Double get() = graph.sortPriority ?: Double.POSITIVE_INFINITY
        override val sortId: String get() = graph.packageData.packageId
    }
}

internal val graphTypeOptionComparator = compareBy<GraphTypeOption> { it.sortPriority }.thenBy { it.sortId }

@Composable
fun GraphStatTypeSelector(
    selectedItem: State<GraphStatType>,
    dialogMaxHeight: Dp,
    onSelectGraph: (GraphStatType, LuaGraphPackage?) -> Unit,
    viewModel: GraphTypeSelectionViewModel = hiltViewModel(),
) {
    var dialogVisible by rememberSaveable { mutableStateOf(false) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val options = graphTypeOptions((state as? GraphTypeSelectionState.Ready)?.graphs.orEmpty())
    val selectedCatalogGraph = viewModel.selectedCatalogGraph
    val selectedType = selectedItem.value
    val selectedOption = remember(options, selectedCatalogGraph, selectedType) {
        options.keys.firstOrNull { option ->
            when (option) {
                is GraphTypeOption.Native -> selectedCatalogGraph == null && option.type == selectedType
                is GraphTypeOption.Package -> option.graph.packageData.packageId == selectedCatalogGraph?.packageData?.packageId
            }
        } ?: GraphTypeOption.Native(selectedType)
    }

    GraphStatTypeSelectorButton(
        text = selectedCatalogGraph?.title.resolve() ?: options.getValue(selectedOption),
        onClick = { dialogVisible = true },
    )

    if (dialogVisible) {
        CustomDialog(
            onDismissRequest = { dialogVisible = false },
            scrollContent = false,
            width = DialogWidth.Expanded,
            modifier = Modifier
                .heightIn(max = dialogMaxHeight),
            paddingValues = PaddingValues(
                start = inputSpacingLarge,
                top = inputSpacingLarge,
                end = inputSpacingLarge,
                bottom = halfDialogInputSpacing,
            ),
        ) {
            GraphStatTypeDialogContent(
                selectedType = selectedOption,
                options = options,
                loading = state == GraphTypeSelectionState.Loading,
                loadFailed = (state as? GraphTypeSelectionState.Ready)?.loadFailed == true,
                onSelect = {
                    dialogVisible = false
                    when (it) {
                        is GraphTypeOption.Native -> {
                            viewModel.updateSelectedCatalogGraph(null)
                            onSelectGraph(it.type, null)
                        }

                        is GraphTypeOption.Package -> {
                            viewModel.updateSelectedCatalogGraph(it.graph)
                            onSelectGraph(GraphStatType.LUA_SCRIPT, it.graph.packageData)
                        }
                    }
                },
                onDismiss = { dialogVisible = false },
                icon = { option ->
                    when (option) {
                        is GraphTypeOption.Native -> NativeGraphTypeIcon(option.type)
                        is GraphTypeOption.Package -> GraphCatalogIcon(
                            icon = option.graph.icon,
                            modifier = Modifier.size(largeIconSize),
                            callCanvas = viewModel::callIconCanvas,
                        )
                    }
                },
            )
        }
    }
}

@Composable
internal fun GraphStatTypeSelectorButton(text: String, onClick: () -> Unit) {
    LabeledRow(
        label = stringResource(R.string.graph_type_label),
        paddingValues = PaddingValues(start = cardPadding),
    ) {
        SelectorButton(
            modifier = Modifier.fillMaxWidth(),
            text = text,
            onClick = onClick,
        )
    }
}

@Composable
private fun graphTypeOptions(graphs: List<CatalogGraph> = emptyList()): Map<GraphTypeOption, String> {
    val native = linkedMapOf(
        GraphStatType.LINE_GRAPH to stringResource(R.string.graph_type_line_graph),
        GraphStatType.BAR_CHART to stringResource(R.string.graph_type_bar_chart),
        GraphStatType.PIE_CHART to stringResource(R.string.graph_type_pie_chart),
        GraphStatType.AVERAGE_TIME_BETWEEN to stringResource(R.string.graph_type_average_time_between),
        GraphStatType.TIME_HISTOGRAM to stringResource(R.string.graph_type_time_histogram),
        GraphStatType.LAST_VALUE to stringResource(R.string.graph_type_last_value),
        GraphStatType.LUA_SCRIPT to stringResource(R.string.graph_stat_type_lua_graph),
    )
    return buildMap {
        native.forEach { (type, title) -> put(GraphTypeOption.Native(type), title) }
        graphs.forEach {
            put(
                GraphTypeOption.Package(it),
                it.title.resolve() ?: it.packageData.packageId
            )
        }
    }.toSortedMap(graphTypeOptionComparator)
}

@Composable
private fun GraphStatTypeDialogContent(
    selectedType: GraphTypeOption,
    options: Map<GraphTypeOption, String>,
    loading: Boolean = false,
    loadFailed: Boolean = false,
    onSelect: (GraphTypeOption) -> Unit,
    onDismiss: () -> Unit,
    icon: @Composable (GraphTypeOption) -> Unit = {
        when (it) {
            is GraphTypeOption.Native -> NativeGraphTypeIcon(it.type)
            is GraphTypeOption.Package -> Icon(painterResource(R.drawable.chart_data), null, Modifier.size(largeIconSize))
        }
    },
) {
    Column {
        Text(
            text = stringResource(R.string.graph_type_label),
            style = MaterialTheme.typography.titleLarge,
        )
        InputSpacingLarge()
        if (loadFailed) {
            Text(
                text = stringResource(R.string.graph_catalog_load_failed),
                color = MaterialTheme.tngColors.error,
                textAlign = TextAlign.Center,
            )
            DialogInputSpacing()
        }
        // The grid scrolls independently of the always-visible Cancel action.
        if (loading) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(inputSpacingLarge),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else FadingScrollColumn(
            modifier = Modifier.weight(1f, fill = false),
        ) {
            GraphStatTypeGrid(selectedType, options, onSelect, icon)
        }
        DialogInputSpacing()
        ContinueCancelButtons(
            continueVisible = false,
            onCancel = onDismiss,
        )
    }
}

@Composable
private fun GraphStatTypeGrid(
    selectedType: GraphTypeOption,
    options: Map<GraphTypeOption, String>,
    onSelect: (GraphTypeOption) -> Unit,
    icon: @Composable (GraphTypeOption) -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titleStyle = MaterialTheme.typography.titleSmall.copy(textAlign = TextAlign.Center)
    // Scroll containers clip drawing outside their bounds, including card shadows.
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(cardPadding)
    ) {
        val titleWidth = with(density) {
            // Use the smaller column's pixel width when the available width is odd.
            ((constraints.maxWidth - dialogInputSpacing.roundToPx()) / 2 - 2 * cardPadding.roundToPx())
                .coerceAtLeast(1)
        }
        // Measure every title: character count doesn't predict wrapping with proportional
        // fonts or explicit line breaks. This runs before drawing, not after an onSizeChanged
        // callback, so the first frame already has uniform tiles. New titles/width/font sizing
        // invalidate the measurement, including when catalog options arrive later.
        val titles = options.values.toList()
        val measurements = remember(titles, titleWidth, titleStyle, textMeasurer) {
            titles.map { title ->
                textMeasurer.measure(
                    text = AnnotatedString(title),
                    style = titleStyle,
                    constraints = Constraints(maxWidth = titleWidth),
                )
            }
        }
        val titleHeight =
            with(density) { (measurements.maxOfOrNull { it.size.height } ?: 0).toDp() }
        val titleLines = measurements.maxOfOrNull { it.lineCount } ?: 1

        Column(verticalArrangement = Arrangement.spacedBy(dialogInputSpacing)) {
            options.entries.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(dialogInputSpacing),
                ) {
                    row.forEach { (type, title) ->
                        GraphStatTypeCard(
                            modifier = Modifier.weight(1f),
                            title = title,
                            titleHeight = titleHeight,
                            titleLines = titleLines,
                            icon = { icon(type) },
                            isSelected = type == selectedType,
                            onClick = { onSelect(type) },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GraphStatTypeCard(
    modifier: Modifier,
    title: String,
    titleHeight: Dp,
    titleLines: Int,
    icon: @Composable () -> Unit,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.semantics { selected = isSelected },
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.tngColors.surfaceBright,
        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        shadowElevation = cardElevation,
    ) {
        Column(
            modifier = Modifier.padding(vertical = inputSpacingLarge, horizontal = cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dialogInputSpacing),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(
                    modifier = Modifier.size(buttonSize + dialogInputSpacing),
                    contentAlignment = Alignment.Center,
                ) {
                    icon()
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(titleHeight),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    maxLines = titleLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, fontScale = 1.5f)
@Composable
private fun GraphStatTypeDialogPreview() {
    GraphStatTypeDialogPreviewContent()
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Preview(showBackground = true, widthDp = 360, heightDp = 640, fontScale = 1.5f)
@Composable
private fun GraphStatTypeDialogLoadFailedPreview() {
    GraphStatTypeDialogPreviewContent(loadFailed = true)
}

@Composable
private fun GraphStatTypeDialogPreviewContent(loadFailed: Boolean = false) {
    DialogTheme(darkTheme = false) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Box(Modifier.padding(inputSpacingLarge)) {
                GraphStatTypeDialogContent(
                    selectedType = GraphTypeOption.Native(GraphStatType.LINE_GRAPH),
                    options = graphTypeOptions(),
                    loadFailed = loadFailed,
                    onSelect = {},
                    onDismiss = {},
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GraphStatTypeSelectorPreview() {
    TnGComposeTheme {
        Surface {
            GraphStatTypeSelectorButton(
                text = stringResource(R.string.graph_type_line_graph),
                onClick = {},
            )
        }
    }
}
