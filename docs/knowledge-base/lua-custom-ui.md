---
title: Lua custom UI — deferred rendering, retained VM state, and Compose mapping
description: Custom graph preparation/rendering, stateful configuration UI sessions, affinity-bound Lua values, responsive declarative layout, shared common-UI wrappers, deferred Canvas drawing, theme and translation tokens, testing boundaries, and runtime errors.
topics:
  - CUSTOM graph descriptor separates data preparation from view-dependent rendering
  - Lua values and callbacks remain opaque and bound to their originating VM affinity
  - LuaUiContext supplies root constraints, density, font scale, layout direction, and light/dark mode
  - tng.ui describes responsive layout; tng.graphui composes host-free graph conventions from it
  - tng.commonui mirrors selected reusable native controls for consistent Lua screens
  - tng.canvas records instructions for later Compose DrawScope replay
  - Theme values, data-visualization colors, and common semantic icon tokens resolve consistently
  - Render and callback failures use the existing graph error presentation
  - Configuration renderers retain JSON-serializable Lua table state across interactions and graph execution
  - Calendar heatmaps pack complete months into shared week columns for consistent boundary spacing
keywords: [lua, custom-ui, CUSTOM, prepare_data, render_graph, render_configuration, configuration, JSON, state, on_click, RetainedLuaUiContent, tng.ui, tng.commonui, tng.graphui, tng.icons, icons, SelectorButton, TextChip, native-parity, tng.canvas, tng.theme, LuaUiContent, LuaUiContext, LuaValueAccessor, LuaValueSnapshot, LuaValueHandle, affinity, render, data, canvas, DrawScope, Compose, constraints, responsive, density, font-scale, dp, sp, FlowRow, legend, data-vis, translation, TextAlign, vertical-align, Path, pathFactory, testing, theme, modifier, callback, error]
---

# Lua Custom UI

The custom UI path is a general declarative Lua-to-Compose boundary shared by graph rendering and Lua-driven graph configuration. The contract deliberately separates UI content from graph-specific data preparation.

## Graph Contract and Lifecycle

A custom graph returns a descriptor with `type = "CUSTOM"`, `prepare_data`, and `render_graph`. It may additionally expose `render_configuration`.

Built-in graph descriptors also support `prepare_data`, but return their completed native graph result and need no Lua `render_graph`. See [built-in graph descriptors](lua-graph-scripts.md#descriptors-for-built-in-graphs); the example and lifecycle below describe the custom UI path.

```lua
local graph = require("tng.graph")
local ui = require("tng.ui")

return {
    type = graph.GRAPH_TYPE.CUSTOM,
    prepare_data = function(params)
        return { values = read_values(params.sources["source"]) }
    end,
    render_graph = function(params)
        return {
            ui = ui.text({ text = tostring(#params.data.values) }),
            state = params.state,
        }
    end,
}
```

The split matches the existing graph architecture:

1. The data/view-model phase decodes the graph instance's nullable JSON configuration and invokes `prepare_data({ sources = ..., state = ... })` while sampled data sources are available.
2. Its result stays as an opaque Lua value; Kotlin does not decode it into an intermediate domain model.
3. The view phase invokes `render_graph({ context = ..., state = ..., data = ..., view_mode = ... })` after Compose knows the root constraints.
4. Every UI renderer returns `{ ui = <component>, state = <table-or-nil> }`. The data layer returns that complete table as one live `LuaValueHandle`; the app-layer session retains its `state` for the next render and `LuaUiHost` traverses its `ui` tree.

The original render closure and data result are retained as `LuaValueHandle`s tied to their originating `LuaVMAffinity`. Each render or UI callback reacquires a short-lived execution lock for that affinity and releases it in `finally`. This preserves Lua closures and VM-local state without holding one of the pooled VMs locked for the lifetime of a screen. See [Lua functions architecture](lua-architecture.md#lua-vm-affinity-and-execution-locks) for lease invariants.

## Render Context

A UI renderer receives a context containing:

- `constraints`: root `min_width`, `max_width`, `min_height`, and `max_height` in physical pixels. These are constraints, not a promised final size.
- `density`: physical pixels per dp.
- `font_scale`: the user's text scale.
- `layout_direction`: `LTR` or `RTL`.
- `theme`: `LIGHT` or `DARK`.

Theme mode comes from the explicit `TnGComposeTheme` selection, not from guessing based on color luminance or independently reading the system setting. Visual colors should normally use `tng.theme.color` tokens so the app resolves them against the current theme. The mode string is for behavior that genuinely differs between light and dark modes.

`LuaUiHost` has optional `loadingContent` and `contentModifier` slots and knows nothing
about graph IDs or height caching. The graph-specific `LuaCustomGraphView` owns both
slots: the first retains the cached body height until `render_graph` completes, and
the second measures only the successful rendered tree. `GraphHeightCacheLayout`
shares key/estimate/measurement logic with native graph cards. The view-data READY state does
not mean this asynchronous UI render has finished. Keep placeholder constraints out
of the renderer's root context, and never record loading/error sizes as graph heights.

The initial context fields are intended to be dependable. Future optional fields must be additive; scripts targeting them should nil-check so they can degrade gracefully on older app versions.

For coarse responsive decisions such as changing a graph's orientation, compare `constraints.max_width / density` to a dp breakpoint during `render`. The constraints choose the component tree; the measured canvas callback remains the source of truth for exact drawing geometry. Do not treat root constraints as the final canvas bounds.

Graph rendering additionally receives `params.view_mode` (`"LIST"` or `"FULL_SCREEN"`, API level 5), supplied by the graph composable alongside `params.data`. Presentation mode is not part of the general-purpose `LuaUiContext`, and configuration UI does not receive it. `LuaUiHost` forwards arbitrary caller-supplied `additionalParams` on both initial rendering and interaction rerenders; `RetainedLuaUiContent` merges these with its session-level `defaultAdditionalParams` without recreating the session or resetting its state.

Full-screen custom Lua graphs use a bounded column rather than the native graphs' scrolling container. Their host receives the remaining height after the heading and spacing. A Lua root can use `ui.fill_height()` and use `ui.weight(1)` for the content above its legend. `ui.vertical_scroll()` maps Compose's remembered vertical scroll modifier: put it before a content-height modifier so a bounded viewport can contain taller content.

`ui.date_picker_dialog` is a controlled wrapper around the app's native calendar date picker, with `visible`, optional civil `initial_date` (`year`/`month`/`day`), `allow_past_dates`, `on_date_selected`, and `on_dismiss_request`. Selection and dismissal run together before a single rerender. The heatmap builds its own Lua "Sample ending at" dropdown (Last Data Point / Now / Custom date) using this primitive; ending-at filters input and anchors the calendar, not its lookback duration.

`ui.time_picker_dialog` (API level 5) similarly wraps the native 24-hour clock picker. It takes `visible`, optional `initial_time = { hour = 9, minute = 41 }`, `on_time_selected(time)`, and `on_dismiss_request`. Hours are 0–23 and minutes 0–59; absent, incomplete, or invalid initial times fall back to local now. The selected table contains only `hour` and `minute`, not a date or timezone. Confirm batches selection then dismissal under one VM lock before rerendering; cancellation only dismisses. Lua owns visibility and should clear it in `on_dismiss_request`.

### Calendar heatmap layout lessons

The calendar-heatmap package shows all input history through its configured endpoint; sampling limits the end, not the lookback. Full-screen years run newest-first with bold headings (hidden for a single year), while months within each year advance left-to-right then top-to-bottom. List mode remains a compact recent-week strip.

Wrapping a year at arbitrary week columns produced confusing partial months and orphaned weeks. Conventional numbered month calendars were clearer but visually busy. The chosen layout therefore wraps only between whole months, uses abbreviated localized headings, omits day digits, and shows weekday labels just once. Only the first row reserves their gutter. Short content is vertically centred, while longer history scrolls above a fixed legend.

Separate rectangular month components still leave apparent tile-width gaps because their first and last weeks are incomplete. Reducing inter-component spacing alone cannot fix this. `month_layout.lua` instead shares the straddling week column: the previous month's early weekdays and the next month's later weekdays occupy the same column, shifted horizontally to leave a 5px boundary versus 1px ordinary gaps. Monday-starting months must not share a column. A canvas per packed row allows these interlocking shapes without overlapping dates.

Tests should check actual gaps between consecutive tiles on every weekday, not just nominal component spacing. Cover all seven month-start weekdays, leap years, whole-month wrapping, narrow widths and larger font scales. Use multi-year data when visually testing; sparse recent-only fixtures miss year grouping and scroll behaviour. The graph package is source content, not an Android runtime dependency.

## Declarative UI Boundary

`tng.ui` API level 5 currently describes rows, wrapping flow rows, columns, boxes, spacers, text, surfaces, and canvases. Dimensions carry a `PX`, `DP`, or `SP` unit. Ordered modifier tables cover sizing, weight, constraints, aspect ratio, padding, background, border, clipping, elevation, and child alignment. `flow_row` maps Compose's horizontal and vertical arrangements, independent inter-item and inter-row spacing, item vertical alignment, maximum items per row, maximum lines, and `fill_max_row_height` child behavior. Explicit spacing combines with start/center/end alignment; space-between/around/evenly arrangements define their own gaps, so explicit spacing is ignored for those modes. Keep FlowRow-specific child modifiers in the same ordered modifier list as ordinary modifiers.

`tng.theme` supplies stable color, spacing, shape, and text-style tokens rather than exposing Compose objects to Lua. Its text styles cover the complete Material display/headline/title/body/label set plus Track & Graph's code style. A color accepted by Lua UI or Canvas may be a theme token, a hex string, or a zero-based `tng.core.COLOR` data-visualization palette index; both rendering paths deliberately share the same resolver.

`tng.icons` is the corresponding semantic catalogue for icons used repeatedly across the app. Tokens describe intent (`DELETE`, `SEARCH`, `MORE`, `TRACKER`, and so on), not Android resource names or Material implementations. The host remains free to change the actual vector asset without changing packaged Lua. The catalogue covers reusable actions, navigation, status, and Track & Graph item types; branding, screenshots, graph point-style previews, and other one-off illustrations are deliberately excluded. Render a token with `ui.icon`; its optional content description accepts the same translated-string table as text, and nil marks a decorative icon. `ui.icon_button` maps the standard Material touch target and enabled behavior while accepting an arbitrary child, normally an icon. Unknown icon tokens render nothing instead of crashing the containing Lua screen.

`tng.graphui` is a pure-Lua convenience layer built from the lower-level Lua UI modules; it introduces no Android bridge types. Its legend helpers reproduce the native graph convention—a centered, wrapping full-width FlowRow containing 20dp circular swatches, a 2dp label gap, body-medium text, and 10dp item spacing. Put reusable graph presentation conventions here so native and packaged graphs do not drift visually.

`tng.commonui` is the corresponding pure-Lua layer for app-wide controls that are not graph-specific. It mirrors selected components from `app/ui`, including the standard `SelectorButton`, selectable `TextChip`, centred `AddBarButton`, and data-visualisation `ColorSpinner`, and composes the selector button with `ui.select_item_dialog` for feature selection. The colour spinner is built from the controlled `ui.dropdown_menu`/`ui.dropdown_menu_item` primitives: Lua owns expanded state and each item supplies an arbitrary Lua UI child while Compose owns popup positioning, dismissal, scrolling, and menu interaction semantics. These wrappers intentionally duplicate native layout constants and styling. Whenever a mirrored native or Lua component changes, inspect and update its counterpart and the structural parity tests in `lua/src/tng/test/test_commonui.lua`; visual consistency is a bidirectional maintenance requirement.

Stable component keys preserve identity across renders and are especially important for interactive trees. `ui.on_click(callback)` is valid on every node through its modifier list. The host calls the callback and rerenders the root UI before releasing the one VM execution lock acquired for that interaction. This makes the callback mutation and resulting tree/state snapshot one serialized Lua operation; do not add a separate UI mutex around it.

`ui.text_field` maps a single-line outlined input. Give it a stable `key` and a `ui.text_field_value("initial text")` value. Store the complete value received by `on_value_change` in Lua state, not just its text. The pure-Lua value contains `text`, zero-based UTF-16 `selection.start`/`selection.end`, and `revision`. Calling `ui.text_field_value(saved_table)` reattaches its methods after JSON restoration, preserving selection and revision. Keep incomplete numeric edits as strings and validate them in Lua; `keyboard_type` is only an input-method hint.

Compose owns editing state synchronously, including IME composition, so background Lua callbacks cannot roll back newer typing. Ordinary render echoes do not replace native editing state. For an intentional programmatic edit, use `value:mutate(function(next) next.text = "replacement" end)`, which returns a new value carrying a base revision and a newer revision. Native accepts it only if the base matches its current revision; chained mutations keep the original base. Applied or stale replacements are acknowledged through `on_value_change` with the authoritative native value. Native saveable state retains text, selection, and revision across rotation; IME composition remains native and is not serialized. Lua configuration persistence uses the normal serializer, including selection/revision metadata. Key dynamic fields by stable item identity, not list index.

`ui.text` accepts either a direct string or the same `{ language_tag = text }` translation table used by package metadata. Kotlin resolves translation tables against the current Android locale preferences, including English fallback. Keep package translations in `strings.lua` and pass the table through unchanged; renderers should not choose a locale themselves.

Kotlin deliberately parses the returned table in place through `LuaValueAccessor` instead of copying the entire UI tree into DTOs. Accessors use raw Lua table lookup, which avoids triggering the `__index` metatables used by API compatibility tests. Lua arrays retain one-based indexing at the accessor boundary and are converted to Kotlin lists only where the renderer needs iteration.

`LuaValueAccessor` is the common read-only traversal contract and deliberately says nothing about source or mutability. A live UI tree is a `LuaValueHandle`: it remains backed by its originating VM, carries that VM's affinity, and can identify functions through `asFunction()`. Plain values and tables that the script treats as immutable may be traversed after releasing the VM lock, as the Compose renderer already does. Invoking a function or passing a handle back to Lua requires reacquiring a short-lived lock for that same affinity. `LuaValueSnapshot` is the other accessor representation and is immutable and detached, so it has no affinity or function capability. Do not traverse a live handle concurrently with Lua code that may mutate the same table.

### General-purpose dialogs

`ui.dialog` and `ui.continue_cancel_dialog` mirror `CustomDialog` and
`CustomContinueCancelDialog`. Both accept a single arbitrary UI node as `content`
(not `child`), controlled `visible` state and `on_dismiss_request`. Confirm invokes
only `on_confirm`; scripts must explicitly change their visibility state. Standard
and Expanded widths use the shared native policy. Only `ui.dialog` exposes surface
modifiers, custom padding, Back dismissal policy and smooth-height support; the
Continue/Cancel wrapper owns native footer spacing and optional body scrolling.
Optional button labels accept translated strings; omission uses native localized
Continue/Cancel defaults. Native dialog helpers accept String labels with localized
defaults; native callers resolve resource IDs with `stringResource`. See [dialog conventions](dialogs.md).

## Stateful Configuration UI

The graph configuration screen evaluates either an inline script or package `main.lua` through the same script-accessor boundary. A table containing `render_configuration` replaces all source and feature controls below the graph-type selector with its Lua UI. There is no separate back-to-tools action: normal Back leaves graph configuration. Reselecting Lua Script in the graph-type dropdown resets to the empty source controls. While resolving an existing graph, show the loading state rather than flashing source tools before the rendered configuration. Legacy scripts that return a function, and descriptor tables without this hook, keep the old configuration experience.

`render_configuration({ context = ..., state = ..., feature_map = ... })` uses the same renderer contract and retained session as `render_graph`. On first render, `state` is the graph instance's decoded `LuaValueSnapshot` or nil; the engine materializes it directly as a Lua argument. Click handlers normally capture and mutate that table. The data layer does not unpack the returned table. After each root render, app-layer `RetainedLuaUiContent` keeps its returned `state` handle for the next interaction, while `LuaUiHost` extracts `ui` and reports the session's effective state to the configuration ViewModel. If `state` is nil or absent, the session preserves its previous state. Rendering does not create a detached copy or encode the state. The ViewModel reuses a snapshot directly or wraps `handle.snapshot()` in `Lazy`, so detachment happens only if a consumer requests the configuration; JSON encoding happens only at the create/update persistence boundary. Unsupported values and functions are omitted; numbers must be finite; dense integer-keyed tables encode as arrays, string-keyed tables as objects, and cyclic branches are omitted. An empty table is encoded as an object.

State snapshots must dispatch on `LuaValue.type()` for both values and table keys. The runtime's `isnumber()` also accepts numeric-looking strings, and `isstring()` accepts numbers. Those coercive checks would turn text-field state such as `"100"` into a JSON number, and misclassify string keys such as `"1"` as array indices. Preserve exact types across snapshotting, JSON encoding/decoding, and materialization back into Lua.

The graph instance owns configuration; it is not package metadata and is not stored in the normalized package row. `prepare_data({ sources = ..., state = ... })` and `render_graph({ context = ..., state = ..., data = ..., view_mode = ... })` receive independently decoded values from that same persisted JSON when the graph is displayed. Source replacement clears prior configuration so state from one script cannot leak into another.

`LuaValueSnapshot` is the DTO-level, data-only state contract. It is both an immutable detached value and a `LuaValueAccessor`, so consumers can traverse stored and live Lua-shaped data through the same read API without confusing their semantics. A `LuaValueHandle` is explicitly the live VM-backed alternative. Room configuration is exposed as `Lazy<LuaValueSnapshot>`, so listing or searching graphs does not parse unused JSON. Live configuration is converted lazily through `LuaValueHandle.snapshot()`, and entity conversion forces and JSON-encodes it when the graph is saved.

`RetainedLuaUiContent` is the generic app-layer session used by both graph rendering and configuration. It retains the renderer, current state, optional extra arguments, and VM affinity. `interact` acquires one affinity lock, calls the handler synchronously, rerenders, updates the retained state, and releases in `finally`. Canvas callbacks also reacquire the owning VM but do not rerender the root.

## Deferred Canvas Rendering

A canvas cannot know its exact bounds during root UI generation. `ui.canvas` therefore stores a Lua callback rather than immediate instructions. After Compose measures that canvas:

1. Kotlin calls the retained callback with `context.bounds.width` and `height` in pixels.
2. `tng.canvas` creates a Lua `CanvasDrawScope` containing the exact `size` and `center`. Bare numbers are physical pixels; its `dp` and `sp` helpers convert those units to numeric physical pixels for canvas arithmetic. The host samples Compose's real `sp` conversion at several sizes and supplies those points with the density. Lua interpolates between them, preserving Android's non-linear accessibility scaling while keeping conversion synchronous and usable in arithmetic. It falls back to `density * fontScale` only when the sampled conversion table is absent.
3. Draw calls append plain instruction tables. The color-based API supports lines, rectangles, rounded rectangles, circles, ovals, arcs, paths, points, and measured text. Nested callbacks support translation, rotation, scaling, insets, and rectangle/path clipping.
4. The callback returns the completed instruction list.
5. Kotlin parses and replays that list into the Compose `DrawScope` in paint order.

There is no Lua/Compose ping-pong for individual drawing operations. Lua records a complete instruction list, then Compose draws it. The draw callback is a closure in the same Lua environment as `render`, so it can retain state and values from the render context; canvas-specific data should remain limited to facts only known after measurement, such as exact bounds.

`LuaValueHandleImpl` field access creates a fresh wrapper, including when reading
the same function again. `LuaUiHost` must remember the draw handle by rendered
node identity before passing it to `LuaCanvas` as a `remember`/`produceState` key. A fresh handle
on each recomposition resets measured size and restarts the callback, causing a
continuous redraw loop even while idle. A changed rendered node still refreshes
the remembered callback. Diagnose this separately from root-render logs: canvas
callbacks do not invoke the root renderer. On-device verification should check
that settled canvases produce no frames while idle, as well as scroll timings.

Standard linear, horizontal, vertical, radial, and sweep gradients are represented as serializable brush descriptions. The same boundary models Compose blend modes, tint/color-matrix/lighting filters, common path effects, and scoped or batched transforms. Paths support ordinary segment construction plus non-returning additions and mutations; operations that synchronously return computed geometry are not exposed.

Canvas text uses Compose's native horizontal `TextAlign`. When an instruction supplies `size`, the bridge fixes the measured paragraph width to `size.width`; merely applying a maximum width leaves short labels at their intrinsic width and makes center/end alignment appear left-aligned. Height is intentionally different: `size.height` remains only the maximum measurement height so the result retains its natural text height.

`scope:drawText` accepts `text_style = theme.text_style.body_small` (or any other
text-style token). The host resolves the current typography at draw time, including
inside transform/clip groups. Explicit `font_size` (physical pixels) and
`font_weight` override the token; omitted properties retain the style's values.
Prefer this over copying a token's current numeric font size into a graph package.

Track & Graph's additional `vertical_align` then positions that naturally measured text at the top, center, or bottom of the requested height. It has no effect when `size` is absent because there is no vertical region to align within. Do not force the minimum text height to `size.height`: doing so makes the measured height equal the container height, leaves no remainder to offset, and breaks this vertical-alignment abstraction.

The bridge intentionally does not yet expose image drawing, graphics layers, arbitrary shader brushes, or raw `drawIntoCanvas`. Images first need a package-asset contract, while stateful or live Compose objects cannot cross the retained-data boundary.

### Canvas testing boundary

Test the Lua instruction recorder in `lua/src/tng/test/test_canvas.lua`, and test Kotlin instruction-to-Compose mapping in `LuaCanvasInstructionParserTest`. Compose's Android-backed `Path` methods throw "not mocked" in ordinary local JVM tests. The parser therefore accepts an internal `pathFactory`; parser tests should supply a mocked `Path` and verify the mapped calls rather than requiring Robolectric merely to exercise path commands. This seam also needs to be passed recursively when testing `add_path`.

## Errors and Cancellation

Initial graph execution errors already flow through `LuaGraphResult` and the normal graph error view. Failures thrown later by `render` or a retained canvas callback are converted to `LuaScriptException` and routed to the same presentation rather than silently producing an empty component. Coroutine cancellation is rethrown: constraint/content changes may cancel and restart `produceState`, and that control flow must not appear as a script failure.

The first community graph is the calendar heatmap package under `lua/src/community/graphs/calendar-heatmap/package/`; its custom source cards configure Binary or clamped Range intensity (signed daily sum), colour, and legend. It uses square tiles and the [responsive calendar layout](#calendar-heatmap-layout-lessons) described above. Empty days use `theme.color.data_vis_blank`. Active source colours are interpolated against that blank colour, then averaged equally; inactive sources do not dilute the result. Graph packages are not Android runtime dependencies. The graph result type belongs to `tng.graph`; `tng.ui` only describes the returned layout. API compatibility is declared in the `tng.graph`, `tng.ui`, `tng.commonui`, `tng.graphui`, `tng.icons`, `tng.canvas`, and `tng.theme` API spec files; update those specs whenever public Lua symbols change.
