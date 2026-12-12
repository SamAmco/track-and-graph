/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.samco.trackandgraph.lua.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.ui.ui.CustomContinueCancelDialog
import com.samco.trackandgraph.ui.ui.CustomDialog
import com.samco.trackandgraph.ui.ui.DialogWidth
import com.samco.trackandgraph.ui.ui.inputSpacingLarge
import com.samco.trackandgraph.ui.R as UiR

/** Visibility belongs to Lua state; a dismiss request never hides the dialog implicitly. */
@Composable
internal fun LuaDialog(
    node: LuaValueHandle,
    modifier: Modifier,
    actionHandler: (List<LuaUiAction>) -> Unit,
    renderNode: @Composable ColumnScope.(LuaValueHandle) -> Unit,
) {
    if (node["visible"]?.asBoolean() != true) return
    val content = node["content"] ?: return
    CustomDialog(
        onDismissRequest = { node.action("on_dismiss_request")?.let { actionHandler(listOf(it)) } },
        scrollContent = node["scroll_content"]?.asBoolean() != false,
        paddingValues = node["padding_values"]?.let { luaPaddingValues(it) } ?: PaddingValues(inputSpacingLarge),
        dismissOnClickOutside = node["dismiss_on_click_outside"]?.asBoolean() != false,
        dismissOnBackPress = node["dismiss_on_back_press"]?.asBoolean() != false,
        backgroundColor = luaColor(node["background_color"]) ?: MaterialTheme.colorScheme.surface,
        width = luaDialogWidth(node["width"]?.asString()),
        supportSmoothHeightAnimation = node["support_smooth_height_animation"]?.asBoolean() == true,
        modifier = modifier,
    ) { renderNode(content) }
}

/** Confirm invokes just on_confirm; Cancel, Back and outside taps request dismissal. */
@Composable
internal fun LuaContinueCancelDialog(
    node: LuaValueHandle,
    actionHandler: (List<LuaUiAction>) -> Unit,
    renderNode: @Composable ColumnScope.(LuaValueHandle) -> Unit,
) {
    if (node["visible"]?.asBoolean() != true) return
    val content = node["content"] ?: return
    CustomContinueCancelDialog(
        onDismissRequest = { node.action("on_dismiss_request")?.let { actionHandler(listOf(it)) } },
        onConfirm = { node.action("on_confirm")?.let { actionHandler(listOf(it)) } },
        continueText = node["continue_text"]?.let { luaText(it) } ?: stringResource(UiR.string.continue_word),
        cancelText = node["cancel_text"]?.let { luaText(it) } ?: stringResource(UiR.string.cancel),
        continueEnabled = node["continue_enabled"]?.asBoolean() != false,
        cancelVisible = node["cancel_visible"]?.asBoolean() != false,
        scrollContent = node["scroll_content"]?.asBoolean() != false,
        dismissOnClickOutside = node["dismiss_on_click_outside"]?.asBoolean() != false,
        backgroundColor = luaColor(node["background_color"]) ?: MaterialTheme.colorScheme.surface,
        width = luaDialogWidth(node["width"]?.asString()),
    ) { renderNode(content) }
}

internal fun luaDialogWidth(value: String?): DialogWidth =
    if (value == "EXPANDED") DialogWidth.Expanded else DialogWidth.Standard
