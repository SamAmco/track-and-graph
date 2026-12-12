package com.samco.trackandgraph.lua

import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle

/** Calls a standalone function on its originating VM. Dispatcher selection belongs to the caller. */
internal suspend fun LuaEngine.callLuaFunctionWithLock(
    function: LuaValueHandle,
    vararg arguments: LuaValueAccessor,
): LuaValueHandle {
    val lock = acquireVM(function.affinity)
    return try {
        callLuaFunction(lock, function, *arguments)
    } finally {
        releaseVM(lock)
    }
}
