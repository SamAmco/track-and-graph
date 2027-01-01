/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.samco.trackandgraph.data.lua.community_test_runner

import com.samco.trackandgraph.data.database.dto.DataPoint
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.LuaScriptAccessor
import com.samco.trackandgraph.data.lua.LuaStateJsonCodec
import com.samco.trackandgraph.data.lua.LuaValueHandleImpl
import com.samco.trackandgraph.data.lua.VMLease
import com.samco.trackandgraph.data.lua.apiimpl.DataPointParser
import com.samco.trackandgraph.data.lua.dto.LuaGraphEngineParams
import com.samco.trackandgraph.data.lua.dto.LuaGraphResultData
import com.samco.trackandgraph.data.lua.dto.LuaUiContext
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import com.samco.trackandgraph.data.lua.toLuaValue
import com.samco.trackandgraph.data.lua.valueFor
import com.samco.trackandgraph.data.sampling.RawDataSample
import io.github.z4kn4fein.semver.toVersion
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * This class defines a Lua object/API that is passed to Lua graph test functions to allow them
 * to interact with and orchestrate a graph instance. It wraps a real [LuaEngine].
 *
 * There are two layers:
 * - This class exposes a small `native` Lua table of Kotlin-backed operations. It converts test
 *   fixtures to engine inputs, invokes the production engine, and returns Lua-readable results.
 * - `community/test-utils/graph-harness.lua` accepts that table and returns the friendlier harness
 *   exposed as [api]. Its Lua sessions retain the latest UI/state, find nodes, invoke their handlers,
 *   and rerender. Those helpers delegate execution back through `native`.
 *
 * [GraphPackageTestRunner] creates one harness per Lua test case and passes [api] as its `h` argument.
 * For example, a heatmap test file can return:
 * ```lua
 * return {
 *     legend_setting_survives_save = function(h)
 *         local screen = h:configure()
 *         screen:invoke("show_legend_false", "on_click")
 *         local reopened = h:configure({ state = screen:save() })
 *         assert(reopened.state.show_legend == false)
 *     end,
 * }
 * ```
 * Here `configure` renders the graph's configuration ui function through `native.render`. `invoke`
 * finds the handler in the returned UI, executes it through `native.call`, then renders again.
 * `save` uses `native.round_trip` to simulate persisted JSON state before configuring a new session.
 * Likewise, `h:prepare(...)` calls `native.prepare`, and a prepared custom graph can be rendered
 * and have its deferred canvas callbacks exercised via the same bridge.
 *
 * The runner holds one exclusive VM lease for the test file. All handles and callbacks here stay
 * on that VM; this class neither acquires nor releases the lease. Entry-point loading and graph
 * execution are API-tracked against the descriptor's version major, while fixture construction and
 * assertions are not. Tests inspect emitted UI/draw instructions, not actual Compose rendering.
 */
internal class GraphTestHarness(
    private val engine: LuaEngine,
    private val lease: VMLease,
    private val accessor: LuaScriptAccessor,
    private val apiUsage: ApiUsageTracker,
    private val dataPointParser: DataPointParser,
    readResource: (String) -> String,
) {
    private val descriptor = apiUsage.track(lease.globals) { engine.runLuaScript(lease, accessor) }
    private val major = requireNotNull(descriptor["version"]?.asString()) { "Graph needs a version" }.toVersion().major

    init { apiUsage.validate(lease.globals, major) }

    private fun <T> execute(block: () -> T): T = apiUsage.track(lease.globals, block).also {
        apiUsage.validate(lease.globals, major)
    }

    private fun handle(value: LuaValue) = LuaValueHandleImpl(value, lease.affinity)
    private fun snapshot(value: LuaValue): LuaValueSnapshot? = handle(value).snapshot()

    /**
     * The test-facing Lua harness table (`h` in the example above), not the raw `native` bridge.
     *
     * This initializer runs once during construction. It registers Kotlin callbacks, executes the
     * Lua helper file to obtain its factory, then passes `native` to that factory. Registering these
     * callbacks does not itself prepare or render a graph; Lua tests invoke them later.
     */
    val api: LuaValue = run {
        val native = LuaTable()
        native["descriptor"] = descriptor.valueFor(lease)
        // Each h:configure opens a new editor, with its own package environment and module cache.
        native["configuration_renderer"] = function {
            execute { engine.runLuaScript(lease, accessor)["render_configuration"]?.valueFor(lease) ?: LuaValue.NIL }
        }
        native["prepare"] = function(::prepare)
        native["render"] = function(::render)
        native["call"] = function(::call)
        native["round_trip"] = function(::roundTrip)

        val createHarness = lease.globals
            .load(readResource("generated/lua-community/test-utils/graph-harness.lua")).call()
        createHarness.call(native)
    }

    /**
     * Implements `native.prepare(params)`, called by `h:prepare`.
     *
     * `params.sources` maps each feature_inputs entry's unique key to an array of data-point
     * fixtures. Two keys can reference the same feature with independent iterators. Convert to real
     * engine's samples and snapshot the optional saved state. Custom results expose their live
     * data/renderer/state for later rendering; native graph DTOs remain opaque userdata, with their
     * field parsing covered by Kotlin adapter tests. Preparation errors fail the test.
     */
    private fun prepare(args: Varargs): LuaValue {
        val params = args.arg1()
        val sourceTable = params["sources"]
        val sources = if (sourceTable.isnil()) emptyMap() else {
            sourceTable.checktable()!!.keys().sortedBy { it.tojstring() }.associate { key ->
                val rows = sourceTable[key].checktable()!!
                val points = (1..rows.rawlen()).map { dataPointParser.parseDataPoint(rows[it]) }
                val visited = mutableListOf<DataPoint>()
                key.checkjstring()!! to RawDataSample.fromSequence(
                    points.asSequence().onEach { visited.add(it) }, { visited }, {},
                )
            }
        }
        val result = execute {
            engine.runLuaGraph(lease, accessor, LuaGraphEngineParams(sources, snapshot(params["state"])))
        }
        result.error?.let { throw AssertionError("Graph preparation failed", it) }
        return LuaTable().apply {
            when (val data = result.data) {
                null -> set("empty", LuaValue.valueOf(true))
                is LuaGraphResultData.CustomData -> {
                    set("data", data.renderData.valueFor(lease))
                    set("renderer", data.renderFunction.valueFor(lease))
                    set("state", data.renderState?.valueFor(lease) ?: LuaValue.NIL)
                }
                else -> set("native", LuaUserdata(data))
            }
        }
    }

    /**
     * Implements `native.render(renderer, state, context, additionalParams)` for both configuration
     * and graph sessions. Convert the test's context table to [LuaUiContext], invoke the renderer
     * through the engine, and return its complete live result to the Lua session (no state snapshot).
     */
    private fun render(args: Varargs): LuaValue {
        val context = args.arg(3)
        val constraints = context["constraints"].takeUnless { it.isnil() } ?: LuaTable()
        val uiContext = LuaUiContext(
            constraints = LuaUiContext.Constraints(
                constraints["min_width"].optint(0), constraints["max_width"].optint(800),
                constraints["min_height"].optint(0), constraints["max_height"].optint(1200),
            ),
            density = context["density"].optdouble(1.0).toFloat(),
            fontScale = context["font_scale"].optdouble(1.0).toFloat(),
            layoutDirection = LuaUiContext.LayoutDirection.valueOf(context["layout_direction"].optjstring("LTR")!!),
            theme = LuaUiContext.Theme.valueOf(context["theme"].optjstring("LIGHT")!!),
        )
        val additional = args.arg(4).checktable()!!.let { table ->
            table.keys().associate { it.checkjstring()!! to handle(table[it]) }
        }
        return execute { engine.renderLuaUi(lease, handle(args.arg1()), handle(args.arg(2)), uiContext, additional) }
            .valueFor(lease)
    }

    /**
     * Implements `native.call(callback, ...)` for UI events, deferred drawing, and explicit `h:call`
     * operations. Calling through the engine keeps these later executions inside API tracking;
     * calling the function directly in the Lua helper would bypass that boundary.
     */
    private fun call(args: Varargs): LuaValue {
        val arguments = (2..args.narg()).map { handle(args.arg(it)) }.toTypedArray()
        return execute { engine.callLuaFunction(lease, handle(args.arg1()), *arguments) }.valueFor(lease)
    }

    /**
     * Implements `native.round_trip(state)`, exposed as `session:save()`. Use the production snapshot
     * and JSON codec to create a new Lua value, losing functions/metatables just as persisted state
     * does. This tests save/reopen behavior without Room and is not part of ordinary rerendering.
     */
    private fun roundTrip(args: Varargs): LuaValue =
        snapshot(args.arg1())?.let { value ->
            LuaStateJsonCodec.decode(LuaStateJsonCodec.encode(value)).toLuaValue()
        } ?: LuaValue.NIL

    private fun function(block: (Varargs) -> LuaValue) = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = block(args)
    }
}
