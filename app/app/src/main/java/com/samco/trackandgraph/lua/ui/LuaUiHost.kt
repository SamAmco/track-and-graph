/*
 *  This file is part of Track & Graph
 *
 *  Track & Graph is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Track & Graph is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.samco.trackandgraph.lua.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.samco.trackandgraph.data.lua.dto.LuaUiContext
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.ui.theming.TngColors
import com.samco.trackandgraph.ui.theming.tngColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

private val LocalLuaUiErrorHandler = staticCompositionLocalOf<(Throwable) -> Unit> {
    { throw it }
}

private val LocalLuaUiActionHandler = staticCompositionLocalOf<(List<LuaUiAction>) -> Unit> {
    { error("No Lua UI action handler installed") }
}

@Composable
internal fun LuaUiHost(
    modifier: Modifier,
    content: LuaUiContent,
    errorContent: @Composable (Throwable) -> Unit,
    onRendered: (LuaValueAccessor) -> Unit = {},
    additionalParams: Map<String, LuaValueAccessor> = emptyMap(),
    loadingContent: @Composable () -> Unit = {},
    contentModifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val darkTheme = MaterialTheme.tngColors.isDark
    BoxWithConstraints(modifier) {
        val context = LuaUiContext(
            constraints = LuaUiContext.Constraints(
                constraints.minWidth, constraints.maxWidth,
                constraints.minHeight, constraints.maxHeight,
            ),
            density = density.density,
            fontScale = density.fontScale,
            layoutDirection = if (direction == LayoutDirection.Ltr) {
                LuaUiContext.LayoutDirection.LTR
            } else LuaUiContext.LayoutDirection.RTL,
            theme = if (darkTheme) LuaUiContext.Theme.DARK else LuaUiContext.Theme.LIGHT,
        )
        var callbackError by remember(content, context, additionalParams) { mutableStateOf<Throwable?>(null) }
        var renderResult by remember(content, context, additionalParams) {
            mutableStateOf<Result<LuaValueHandle>?>(null)
        }
        fun publish(result: Result<LuaValueHandle>) {
            renderResult = result.mapCatching { response ->
                response[UI] ?: error("A Lua UI renderer must return a ui value")
            }
            if (renderResult?.isSuccess == true) result.getOrNull()?.let(onRendered)
        }
        LaunchedEffect(content, context, additionalParams) {
            Timber.tag("LuaUiHost").d("render start widthPx=%d", constraints.maxWidth)
            val result = captureLuaUiResult { content.render(context, additionalParams) }
            publish(result)
            Timber.tag("LuaUiHost").d("render complete success=%s", result.isSuccess)
        }
        val coroutineScope = rememberCoroutineScope()
        val actionHandler: (List<LuaUiAction>) -> Unit = { actions ->
            coroutineScope.launch {
                publish(captureLuaUiResult { content.interact(context, actions, additionalParams) })
            }
        }
        val error = callbackError ?: renderResult?.exceptionOrNull()
        if (error != null) {
            errorContent(error)
        } else if (renderResult == null) {
            loadingContent()
        } else {
            renderResult?.getOrNull()?.let { tree ->
                // Apply measurement only to rendered content, never the loading/error UI.
                Box(modifier = contentModifier) {
                    CompositionLocalProvider(
                        LocalLuaUiErrorHandler provides { callbackError = it },
                        LocalLuaUiActionHandler provides actionHandler,
                    ) {
                        LuaNode(tree, content)
                    }
                }
            }
        }
    }
}

private const val UI = "ui"

@Composable
private fun LuaNode(node: LuaValueHandle, content: LuaUiContent, parentModifier: Modifier = Modifier) {
    // Unkeyed nodes retain positional identity, as ordinary Compose children do.
    // A fresh Lua table on every render must not recreate focused text fields.
    key(node["key"]?.asString()) {
        val modifier = LuaUiModifierParser.parse(
            parentModifier,
            node["modifier"],
            LocalLuaUiActionHandler.current,
        )
        when (node["type"]?.asString()) {
            "ROW" -> Row(
                modifier = modifier,
                horizontalArrangement = horizontalArrangement(node),
                verticalAlignment = verticalAlignment(node["alignment"]?.asString()),
            ) { LuaRowChildren(node["children"], node["alignment"]?.asString(), content) }
            "FLOW_ROW" -> FlowRow(
                modifier = modifier,
                horizontalArrangement = flowHorizontalArrangement(node),
                verticalArrangement = flowVerticalArrangement(node),
                itemVerticalAlignment = verticalAlignment(node["item_vertical_alignment"]?.asString()),
                maxItemsInEachRow = node.positiveInt("max_items_in_each_row"),
                maxLines = node.positiveInt("max_lines"),
            ) { LuaFlowRowChildren(node["children"], content) }
            "COLUMN" -> Column(
                modifier = modifier,
                verticalArrangement = verticalArrangement(node),
                horizontalAlignment = horizontalAlignment(node["alignment"]?.asString()),
            ) { LuaColumnChildren(node["children"], node["alignment"]?.asString(), content) }
            "BOX" -> Box(modifier, contentAlignment = boxAlignment(node["alignment"]?.asString())) {
                node["children"].toHandleList().forEach { child ->
                    LuaNode(child, content, LuaUiModifierParser.boxChild(this, child))
                }
            }
            "SPACER" -> Spacer(modifier)
            "TEXT" -> LuaText(node, modifier)
            "TEXT_FIELD" -> LuaTextField(node, modifier, LocalLuaUiActionHandler.current)
            "ICON" -> LuaIcon(node, modifier)
            "ICON_BUTTON" -> LuaIconButton(
                node = node,
                modifier = modifier,
                actionHandler = LocalLuaUiActionHandler.current,
            ) { LuaNode(it, content) }
            "SURFACE" -> LuaSurface(node, content, modifier)
            "CANVAS" -> {
                // Accessing a field creates a fresh handle; preserve draw identity across recompositions.
                val draw = remember(node) { node["draw"]?.asFunction() }
                if (draw != null) LuaCanvas(
                    draw = draw,
                    call = { function, argument -> content.call(function, argument) },
                    modifier = modifier,
                    onError = LocalLuaUiErrorHandler.current,
                )
            }
            "DROPDOWN_MENU" -> LuaDropdownMenu(
                node = node,
                modifier = modifier,
                actionHandler = LocalLuaUiActionHandler.current,
            ) { LuaNode(it, content) }
            "DROPDOWN_MENU_ITEM" -> LuaDropdownMenuItem(
                node = node,
                modifier = modifier,
                actionHandler = LocalLuaUiActionHandler.current,
            ) { LuaNode(it, content) }
            "SELECT_ITEM_DIALOG" -> LuaSelectItemDialog(node, LocalLuaUiActionHandler.current)
            "DATE_PICKER_DIALOG" -> LuaDatePickerDialog(node, LocalLuaUiActionHandler.current)
            "TIME_PICKER_DIALOG" -> LuaTimePickerDialog(node, LocalLuaUiActionHandler.current)
            "DIALOG" -> LuaDialog(node, modifier, LocalLuaUiActionHandler.current) {
                LuaNode(it, content, LuaUiModifierParser.columnChild(this, it))
            }
            "CONTINUE_CANCEL_DIALOG" -> LuaContinueCancelDialog(node, LocalLuaUiActionHandler.current) {
                LuaNode(it, content, LuaUiModifierParser.columnChild(this, it))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowScope.LuaFlowRowChildren(
    children: LuaValueHandle?,
    content: LuaUiContent,
) {
    children.toHandleList().forEach {
        LuaNode(it, content, LuaUiModifierParser.flowRowChild(this, it))
    }
}

@Composable
private fun RowScope.LuaRowChildren(
    children: LuaValueHandle?,
    alignment: String?,
    content: LuaUiContent,
) {
    children.toHandleList().forEach {
        var parentModifier = LuaUiModifierParser.rowChild(this, it)
        if (alignment == "STRETCH") parentModifier = parentModifier.fillMaxHeight()
        LuaNode(it, content, parentModifier)
    }
}

@Composable
private fun ColumnScope.LuaColumnChildren(
    children: LuaValueHandle?,
    alignment: String?,
    content: LuaUiContent,
) {
    children.toHandleList().forEach {
        var parentModifier = LuaUiModifierParser.columnChild(this, it)
        if (alignment == "STRETCH") parentModifier = parentModifier.fillMaxWidth()
        LuaNode(it, content, parentModifier)
    }
}

@Composable
private fun LuaSurface(node: LuaValueHandle, content: LuaUiContent, modifier: Modifier) {
    Surface(
        modifier = modifier,
        color = luaColor(node["color"]) ?: MaterialTheme.colorScheme.surface,
        contentColor = luaColor(node["content_color"]) ?: MaterialTheme.colorScheme.onSurface,
        shape = LuaUiModifierParser.shape(node["shape"]?.asString()),
        tonalElevation = LuaUiModifierParser.dimension(node["tonal_elevation"]) ?: 0.dp,
        shadowElevation = LuaUiModifierParser.dimension(node["shadow_elevation"]) ?: 0.dp,
    ) { node["child"]?.let { LuaNode(it, content) } }
}

internal suspend fun <T> captureLuaUiResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (throwable: Throwable) {
    Result.failure(throwable)
}

@Composable
private fun horizontalArrangement(node: LuaValueAccessor): Arrangement.Horizontal {
    LuaUiModifierParser.dimension(node["spacing"])?.let {
        if (it > 0.dp) return Arrangement.spacedBy(it)
    }
    return horizontalArrangement(node["arrangement"]?.asString())
}

@Composable
private fun flowHorizontalArrangement(node: LuaValueAccessor): Arrangement.Horizontal {
    val arrangement = node["horizontal_arrangement"]?.asString()
    val spacing = LuaUiModifierParser.dimension(node["horizontal_spacing"])
    if (spacing != null && spacing > 0.dp && arrangement !in spaceDistributionArrangements) {
        return Arrangement.spacedBy(spacing, horizontalAlignment(arrangement))
    }
    return horizontalArrangement(arrangement)
}

@Composable
private fun flowVerticalArrangement(node: LuaValueAccessor): Arrangement.Vertical {
    val arrangement = node["vertical_arrangement"]?.asString()
    val spacing = LuaUiModifierParser.dimension(node["vertical_spacing"])
    if (spacing != null && spacing > 0.dp && arrangement !in spaceDistributionArrangements) {
        return Arrangement.spacedBy(spacing, verticalAlignment(arrangement))
    }
    return verticalArrangement(arrangement)
}

private val spaceDistributionArrangements = setOf("SPACE_BETWEEN", "SPACE_AROUND", "SPACE_EVENLY")

private fun horizontalArrangement(value: String?): Arrangement.Horizontal = when (value) {
    "CENTER" -> Arrangement.Center
    "END" -> Arrangement.End
    "SPACE_BETWEEN" -> Arrangement.SpaceBetween
    "SPACE_AROUND" -> Arrangement.SpaceAround
    "SPACE_EVENLY" -> Arrangement.SpaceEvenly
    else -> Arrangement.Start
}

@Composable
private fun verticalArrangement(node: LuaValueAccessor): Arrangement.Vertical {
    LuaUiModifierParser.dimension(node["spacing"])?.let {
        if (it > 0.dp) return Arrangement.spacedBy(it)
    }
    return verticalArrangement(node["arrangement"]?.asString())
}

private fun verticalArrangement(value: String?): Arrangement.Vertical = when (value) {
    "CENTER" -> Arrangement.Center
    "END" -> Arrangement.Bottom
    "SPACE_BETWEEN" -> Arrangement.SpaceBetween
    "SPACE_AROUND" -> Arrangement.SpaceAround
    "SPACE_EVENLY" -> Arrangement.SpaceEvenly
    else -> Arrangement.Top
}

private fun verticalAlignment(value: String?) = when (value) {
    "CENTER" -> Alignment.CenterVertically
    "END" -> Alignment.Bottom
    else -> Alignment.Top
}

private fun horizontalAlignment(value: String?) = when (value) {
    "CENTER" -> Alignment.CenterHorizontally
    "END" -> Alignment.End
    else -> Alignment.Start
}

internal fun boxAlignment(value: String?) = when (value) {
    "TOP_CENTER" -> Alignment.TopCenter
    "TOP_END" -> Alignment.TopEnd
    "CENTER_START" -> Alignment.CenterStart
    "CENTER" -> Alignment.Center
    "CENTER_END" -> Alignment.CenterEnd
    "BOTTOM_START" -> Alignment.BottomStart
    "BOTTOM_CENTER" -> Alignment.BottomCenter
    "BOTTOM_END" -> Alignment.BottomEnd
    else -> Alignment.TopStart
}

@Composable
internal fun luaColor(value: LuaValueAccessor?): Color? =
    resolveLuaColor(value, luaThemeColors(MaterialTheme.tngColors))

internal fun luaThemeColors(colors: TngColors): Map<String, Color> = colors.let {
    mapOf(
        "THEME_PRIMARY" to it.primary, "THEME_ON_PRIMARY" to it.onPrimary,
        "THEME_SECONDARY" to it.secondary, "THEME_ON_SECONDARY" to it.onSecondary,
        "THEME_SURFACE" to it.surface, "THEME_ON_SURFACE" to it.onSurface,
        "THEME_SURFACE_VARIANT" to it.surfaceVariant, "THEME_ON_SURFACE_VARIANT" to it.onSurfaceVariant,
        "THEME_OUTLINE" to it.outline, "THEME_ERROR" to it.error, "THEME_ON_ERROR" to it.onError,
        "THEME_OUTLINE_VARIANT" to it.outlineVariant,
        "THEME_SELECTOR_BUTTON" to it.selectorButtonColor, "THEME_SECONDARY_TEXT" to it.textColorSecondary,
        "THEME_TOOLBAR_BACKGROUND" to it.toolbarBackgroundColor, "THEME_HYPERLINK" to it.hyperlinkColor,
        "THEME_GOOD" to it.goodColor,
        "THEME_DATA_VIS_BLANK" to it.selectorButtonColor,
    )
}
