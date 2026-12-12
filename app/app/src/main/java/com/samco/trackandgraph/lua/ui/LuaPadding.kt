/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.samco.trackandgraph.lua.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor

/** Parses a dimension, spacing token or edge table; unspecified edges default to zero. */
@Composable
internal fun luaPaddingValues(value: LuaValueAccessor?): PaddingValues {
    LuaUiModifierParser.dimension(value)?.let { return PaddingValues(it) }
    LuaUiModifierParser.dimension(value?.get("all"))?.let { return PaddingValues(it) }
    val horizontal = LuaUiModifierParser.dimension(value?.get("horizontal")) ?: 0.dp
    val vertical = LuaUiModifierParser.dimension(value?.get("vertical")) ?: 0.dp
    return PaddingValues(
        start = LuaUiModifierParser.dimension(value?.get("start")) ?: horizontal,
        top = LuaUiModifierParser.dimension(value?.get("top")) ?: vertical,
        end = LuaUiModifierParser.dimension(value?.get("end")) ?: horizontal,
        bottom = LuaUiModifierParser.dimension(value?.get("bottom")) ?: vertical,
    )
}
