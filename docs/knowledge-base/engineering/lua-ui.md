# Stateful Lua graphs and Compose

## Rendering and configuration

`render_configuration` replaces manual source and feature controls. Avoid
flashing them while resolving a saved graph. Each graph owns its JSON state
independently of the [shared package](lua-catalogues.md). Replacing the
source clears it. For custom graphs, `prepare_data` and the first
`render_graph` share the same Lua state table. Mutations during preparation
are visible to the renderer. Only graph rendering receives `view_mode`. Forward
it on interaction rerenders as well as the first frame.

`feature_map` is the opening snapshot of saved inputs on every configuration
render. Reconcile it once per editor session so it cannot undo later edits.
Each session loads fresh package modules. Match inputs by their saved keys,
which can differ even for two uses of the same feature.

`RetainedLuaUiContent` keeps the original renderer, prepared data and live
state on their [originating VM](lua-execution.md). Run an interaction and
its rerender under one lease. A nil or missing returned state preserves the
previous state for both rerendering and saving. Detach the effective state
lazily for saving. Check exact `LuaValue.type()` for keys and values. Coercive number tests turn numeric text into numbers and
string keys into array indices. Dense integer tables become arrays, empty
tables become objects. Avoid cycles, functions and non-finite numbers in
persisted state. See `LuaStateJsonCodecTest`.

## Interactive controls

Use stable item keys. Compose owns synchronous typing and IME composition.
Retain the whole text-field value including UTF-16 selection and revision.
Restore methods with `ui.text_field_value` after decoding. Use `mutate` for
intentional edits so an older Lua callback can't overwrite newer typing.
See `LuaTextFieldValueTest`.

Lua owns dialog visibility. Ordinary confirmation doesn't dismiss implicitly.
Native date and time pickers batch selection and dismissal before rerender.
Keep dates civil and times local. Check shared controls against
`test_commonui.lua` when changing [native styling](compose.md).
Use semantic icon and theme tokens so assets and typography can evolve.

## Deferred canvas

Root constraints guide responsive layout. Only a measured canvas knows its
exact pixel bounds. In full screen the Lua host has bounded height below
the heading. Put scrolling around tall content and leave room for fixed
controls. See [height estimates](graph-rendering.md#placeholder-heights).

Reading a handle field creates a fresh wrapper. Remember the draw callback
by rendered node identity in `LuaUiHost` or idle recomposition can restart
measurement and drawing indefinitely. Check idle frames separately from
root renders. Surface deferred failures as graph errors and rethrow
coroutine cancellation.

For text alignment fix paragraph width to the requested width but let text
measure to its natural height within the maximum. Vertical alignment needs
remaining height. Test instruction recording in `test_canvas.lua` and mapping
in `LuaCanvasInstructionParserTest`. Pass the path factory through nested
paths because Android path methods aren't available on a plain JVM.

## Calendar heatmap

The endpoint clips the end of history. List mode shows recent weeks and
full screen keeps earlier years accessible. Wrap between whole months to
avoid orphan weeks. In `month_layout.lua` adjoining months share a partial
week column unless the next month starts on Monday. Check actual weekday
gaps across all seven start days, leap years and large fonts. Only active
sources contribute to colour averaging so inactive ones can't dilute a day.
