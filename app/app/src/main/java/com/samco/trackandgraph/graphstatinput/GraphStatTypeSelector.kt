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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.samco.trackandgraph.R
import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.ui.theming.DialogTheme
import com.samco.trackandgraph.ui.theming.TnGComposeTheme
import com.samco.trackandgraph.ui.theming.tngColors
import com.samco.trackandgraph.ui.ui.ContinueCancelButtons
import com.samco.trackandgraph.ui.ui.CustomDialog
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

@Composable
fun GraphStatTypeSelector(
    selectedItem: State<GraphStatType>,
    setGraphType: (GraphStatType) -> Unit,
) {
    var dialogVisible by rememberSaveable { mutableStateOf(false) }
    val options = graphTypeOptions()

    LabeledRow(
        label = stringResource(R.string.graph_type_label),
        paddingValues = PaddingValues(start = cardPadding),
    ) {
        SelectorButton(
            modifier = Modifier.fillMaxWidth(),
            text = options.getValue(selectedItem.value),
            onClick = { dialogVisible = true },
        )
    }

    if (dialogVisible) {
        CustomDialog(
            onDismissRequest = { dialogVisible = false },
            scrollContent = false,
            paddingValues = PaddingValues(
                start = inputSpacingLarge,
                top = inputSpacingLarge,
                end = inputSpacingLarge,
                bottom = halfDialogInputSpacing,
            ),
        ) {
            GraphStatTypeDialogContent(
                selectedType = selectedItem.value,
                options = options,
                onSelect = {
                    dialogVisible = false
                    // Dispatch even when unchanged: selecting Lua Script again resets its tools.
                    setGraphType(it)
                },
                onDismiss = { dialogVisible = false },
            )
        }
    }
}

@Composable
private fun graphTypeOptions(): Map<GraphStatType, String> = linkedMapOf(
    GraphStatType.LINE_GRAPH to stringResource(R.string.graph_type_line_graph),
    GraphStatType.BAR_CHART to stringResource(R.string.graph_type_bar_chart),
    GraphStatType.PIE_CHART to stringResource(R.string.graph_type_pie_chart),
    GraphStatType.AVERAGE_TIME_BETWEEN to stringResource(R.string.graph_type_average_time_between),
    GraphStatType.TIME_HISTOGRAM to stringResource(R.string.graph_type_time_histogram),
    GraphStatType.LAST_VALUE to stringResource(R.string.graph_type_last_value),
    GraphStatType.LUA_SCRIPT to stringResource(R.string.graph_stat_type_lua_graph),
)

@Composable
private fun GraphStatTypeDialogContent(
    selectedType: GraphStatType,
    options: Map<GraphStatType, String>,
    onSelect: (GraphStatType) -> Unit,
    onDismiss: () -> Unit,
) {
    Column {
        Text(
            text = stringResource(R.string.graph_type_label),
            style = MaterialTheme.typography.titleLarge,
        )
        InputSpacingLarge()
        // The grid scrolls independently of the always-visible Cancel action.
        FadingScrollColumn(
            modifier = Modifier.weight(1f, fill = false),
        ) {
            GraphStatTypeGrid(selectedType, options, onSelect)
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
    selectedType: GraphStatType,
    options: Map<GraphStatType, String>,
    onSelect: (GraphStatType) -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titleStyle = MaterialTheme.typography.titleSmall.copy(textAlign = TextAlign.Center)
    // Scroll containers clip drawing outside their bounds, including card shadows.
    BoxWithConstraints(Modifier.fillMaxWidth().padding(cardPadding)) {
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
        val titleHeight = with(density) { (measurements.maxOfOrNull { it.size.height } ?: 0).toDp() }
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
                    // A shared placeholder until each graph type has its own iconography.
                    Icon(
                        painter = painterResource(R.drawable.chart_data),
                        contentDescription = null,
                        modifier = Modifier.size(largeIconSize),
                    )
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(titleHeight),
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
    DialogTheme(darkTheme = false) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Box(Modifier.padding(inputSpacingLarge)) {
                GraphStatTypeDialogContent(
                    selectedType = GraphStatType.LINE_GRAPH,
                    options = graphTypeOptions(),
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
            GraphStatTypeSelector(
                selectedItem = rememberSaveable { mutableStateOf(GraphStatType.LINE_GRAPH) },
                setGraphType = {},
            )
        }
    }
}
