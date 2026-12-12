/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.samco.trackandgraph.lua.ui

import androidx.compose.runtime.Composable
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import com.samco.trackandgraph.ui.ui.TimePickerDialogContent
import org.threeten.bp.LocalTime

@Composable
internal fun LuaTimePickerDialog(
    node: LuaValueHandle,
    actionHandler: (List<LuaUiAction>) -> Unit,
) {
    if (node["visible"]?.asBoolean() != true) return
    val initial = luaPickerTime(node["initial_time"], LocalTime.now())
    TimePickerDialogContent(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        onCancel = { actionHandler(node.timePickerActions(null)) },
        onConfirm = { selected -> actionHandler(node.timePickerActions(selected)) },
    )
}

/** Invalid/incomplete times fall back instead of passing illegal values to the native picker. */
internal fun luaPickerTime(value: LuaValueAccessor?, fallback: LocalTime): LocalTime {
    val hour = value?.get("hour")?.asDouble() ?: return fallback
    val minute = value["minute"]?.asDouble() ?: return fallback
    if (!hour.isFinite() || !minute.isFinite() || hour % 1 != 0.0 || minute % 1 != 0.0 ||
        hour !in 0.0..23.0 || minute !in 0.0..59.0) return fallback
    return LocalTime.of(hour.toInt(), minute.toInt())
}

/** Selection and dismissal mutate Lua state before one rerender, under the same VM lock. */
internal fun LuaValueHandle.timePickerActions(selected: LocalTime?): List<LuaUiAction> {
    val selection = selected?.let { time ->
        action("on_time_selected", LuaValueSnapshot.TableValue(mapOf(
            "hour" to LuaValueSnapshot.NumberValue(time.hour.toDouble()),
            "minute" to LuaValueSnapshot.NumberValue(time.minute.toDouble()),
        )))
    }
    return listOfNotNull(selection, action("on_dismiss_request"))
}
