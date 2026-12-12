---
title: Graph rendering — native Compose Canvas charts
description: Renderer-neutral graph contracts; native Compose line, bar, histogram, and pie renderers share layout, label, reveal, styling, and defensive-validation infrastructure.
topics:
  - Measured graph loading-height cache and startup persistence
  - Renderer-neutral graph view-data contracts
  - Compose Canvas line-graph rendering
  - Compose Canvas stacked bar-chart rendering
  - Compose Canvas histogram and pie-chart rendering
  - Shared contract for database and Lua time-bar graphs
  - Selection, time markers, pan, zoom, axes, and performance
keywords: [graph, chart, rendering, AndroidPlot, Vico, Compose, Canvas, line-graph, LineGraphView, LineGraphPerf, Logcat, performance, ILineGraphViewData, LineGraphPoint, bar-chart, BarChartView, IBarChartViewData, BarChartSeries, histogram, TimeHistogramView, pie-chart, PieChartView, marker, axis, label, zoom, pan, Lua, migration, NaN, zero-range, finite]
---

# Graph Rendering

All graph rendering is owned by the app and drawn with Compose Canvas; AndroidPlot and Vico are not dependencies. Keep factories and view-data DTOs renderer-neutral: renderer-specific models belong in the UI.

Graph producers own user-facing data validation. Native factories and Lua adapters return `State.ERROR` with a localized `GraphStatInitException` for non-finite values, inconsistent series sizes, invalid Y ranges, and graph-specific signed-proportion errors. Canvas renderers retain defensive guards, but those guards are not the normal route for explaining malformed data. Empty data and data that cannot form the minimum number of points remain ready-state “not enough data” cases.

## Line-chart boundary

Line charts are drawn directly with Compose Canvas. `ILineGraphViewData` exposes timestamp/value `LineGraphPoint` lists and optional configured fixed Y bounds; it must not expose AndroidPlot series, regions, or axis subdivisions. Both `LineGraphDataFactory` and `LineGraphLuaHelper` produce this same contract. They keep points in ascending timestamp order, and a line needs at least two points to be plottable.

`LineGraphView` owns all layout decisions because they depend on the rendered size and measured text. Its initial Y bounds come from all finite graph data rather than the horizontal viewport, so horizontal pan and zoom cannot rescale the line, redistribute the grid, or change the Y-label gutter. Configured fixed bounds are preserved exactly. For interval selection it reuses `DataDisplayIntervalHelper`, passing a height-derived approximate line count. The helper treats that count as a preference rather than a hard minimum: it considers candidates down to two ticks and up to one more than requested, ranks them by distance from the requested density, and slightly favors clean decimal divisions (or base-60 divisions for duration data). Bar-chart callers that do not provide a count retain the legacy 6–12 line behavior. This keeps fixed ranges such as 0–100 on stable 20-unit intervals in both list and full-screen layouts, while allowing 30–50 to use clean 5-unit intervals even when the available height suggests six ticks. The view measures every distinct axis label before setting the plot rectangle, which prevents wide or negative Y labels from being clipped at the left edge and means a monospaced font is unnecessary. Line and bar renderers share axis ticks, rotated-label geometry, axis drawing, plot padding, styling, and reveal timing through renderer-neutral Canvas helpers. Equal dynamic Y ranges are expanded defensively.

X interior ticks use a globally anchored time hierarchy rather than an index stride or fixed temporal subdivisions. The view derives a power-of-two division count from zoom and measured label capacity, places targets evenly across the graph's complete time range, and binary-searches the nearest real data-point timestamp for each visible target. Finer zoom levels double the divisions, so every coarse target remains while the complete next layer of midpoint targets appears together. Because the level depends on visible duration and width rather than viewport position, panning keeps the same data-attached ticks and only moves them through the edges. Two synthetic boundary ticks are pinned to the exact viewport minimum and maximum even when neither bound has a data point. The start tick is always prioritized and provides broader temporal context: second, minute, and weekday layers show day/month there; the day/month layer shows month/year; and month/year remains unchanged. The end tick uses the interior format and is appended only when it does not collide with a selected data label. List mode reserves only the start label's measured left extent. Full-screen mode separately measures the widest possible localized start label and interior label, using the former for a stable plot margin and the latter for tick-capacity calculation. This prevents proportional-font and translation-width differences from moving the axes or making the broader start label unnecessarily reduce interior tick density during panning. Rotated labels track their axis-aligned left and right extents for canvas-edge clipping, but capacity and pairwise collision use the actual rotated rectangles without an additional clearance gap. Their projected bounding boxes may overlap; treating those boxes as collisions makes the axis unnecessarily sparse. The measured collision check does not feed back into the resolution level during panning. Formatting is based on the visible duration: seconds and minutes use clock formats, views from one to under fourteen days use localized weekday/day labels such as `Mon 03`, longer day-scale views use the localized compact day/month format, and long ranges use the localized compact abbreviated-month/year format. The month and weekday vocabulary and format templates live in the four localized `strings.xml` files as reusable date resources rather than being hard-coded in the graph. Recalculate the X layout when the full-screen horizontal viewport changes while retaining the committed Y bounds and ticks.

List-mode line charts are static. Full-screen charts support one-finger horizontal pan and axis-locked two-finger zoom. Once a pinch exceeds touch slop, the larger change in horizontal or vertical finger separation selects its axis for the rest of that gesture. Horizontal pinches retain the existing X pan/zoom behaviour and keep the viewport clamped to the complete data extent. Vertical pinches do not pan: they zoom around the midpoint of the data in the current horizontal viewport. While the fingers remain down, the existing Y ticks and labels are projected through the live Y bounds, visibly moving with the line without being redistributed or remeasured. Ticks outside the plot are temporarily omitted. On finger-up, calculate and measure a new Y tick layout once; the label gutter may adjust at that point. A viewport within two percent of the complete Y span snaps fully out, avoiding almost-complete bounds and unstable decimal ticks. Other interactively requested bounds use the dynamic interval path so they may expand slightly to clean subdivisions, while the original configured fixed bounds remain exact.

Do not use the general `detectTransformGestures` detector here: it consumes one-finger vertical drags and prevents the surrounding `FadingScrollColumn` from scrolling when the title plus graph exceed the screen height. Handle multi-touch transforms in the initial pointer pass, consume them for the graph, and use the orientation-aware horizontal drag detector for one-finger panning so vertical drags remain available to the parent. Zoom limits follow the precision the axes can communicate: the X viewport cannot become shorter than ten seconds; numeric Y viewports cannot become shorter than 0.01 because labels show at most three decimal places; and duration Y viewports cannot become shorter than ten seconds because their labels show whole seconds. A graph whose complete range is smaller than its corresponding minimum remains fully visible rather than being expanded. Axis layout is replaced as viewports change, so the pointer-input coroutine must be keyed to stable inputs such as interaction mode and canvas size, not the calculated layout—otherwise the first recalculation cancels the active gesture. Yield one frame only before the initial layout/reveal; yielding on every viewport update makes the axes lag behind an active gesture. The initial complete graph—including axes and an optional time marker—fades in only after text measurement and layout finish. Viewport changes must not restart or cancel this reveal.

Every rendered line-graph instance emits one `LineGraphPerf` info-level Logcat entry in all build variants after its first completed Canvas draw. `firstRenderWorkMs` sums active preparation, merge/sort, initial layout/text measurement, and Canvas draw time; it intentionally excludes the deliberately yielded frame and other scheduling delay. The same entry includes line, input/finite/merged/visible-point, and X/Y tick counts so timings from real graphs can be compared meaningfully. Do not add per-frame logging to this path: Logcat traffic during pan, zoom, or reveal would distort the rendering performance being observed.

The full-screen graph ViewModel shares its expensive combined view-data calculation with `SharingStarted.Lazily`. Once first displayed, that calculation remains active for the lifetime of the navigation destination's ViewModel, even while lifecycle-aware Compose collectors stop in the background. Keep downstream UI state lifecycle-aware. Using zero-timeout `WhileSubscribed` for the root calculation makes returning to the app restart it and replace the ready graph with a loading state; process death still recreates and reloads the graph normally.

Point-value annotations retain their usual above-left placement when space permits. At the top or left boundary they flip below or right of the point before their measured bounds are clamped inside the plot rectangle. This keeps boundary annotations fully visible and clear of their marker without changing the graph's data scale or axis range.

## Bar-chart boundary

Bar charts are drawn directly with Compose Canvas. `IBarChartViewData` exposes:

- ascending bar-end dates
- `BarChartSeries` values, label, and app color specification
- explicit Y-axis bounds and subdivision count
- duration formatting metadata and the bar period

Both `BarChartDataFactory` and `TimeBarchartLuaHelper` produce this same plain Kotlin contract. Keep them aligned when changing bar-chart behavior. In particular, Lua segments with the same label but different colors remain distinct series.

For signed stacks, producers calculate Y extents by accumulating positive and negative segments separately in each bucket. Dynamic bounds must cover the largest positive stack and the smallest negative stack rather than their net sum; a configured maximum controls the positive side while the data-derived negative extent remains visible.

`BarChartView` maps buckets onto a continuous edge coordinate range from `-0.5` through `lastIndex + 0.5`, leaving each integer at a bar center. It draws series as stacked rectangles and accumulates positive and negative values separately. The plot remains fixed to the producer-provided Y bounds. Renderer-neutral Canvas infrastructure holds shared X/Y tick models, rotated-label measurement, axis drawing, plot padding, stacked-bar drawing, and the whole-graph fade-in. Categorical label-spacing logic is renderer-neutral so bars and histograms share the same measured collision behavior.

Graph height policy also belongs in `GraphStatUICommon.kt`. `graphHeightFor` applies the shared list height and full-screen multipliers for graphs with and without legends.

## Preserved interaction behavior

Full-screen bar charts support horizontal pan and zoom. List-mode charts remain non-interactive. Both modes initially show the complete X range, including dense charts whose rendered bars become narrower. Full-screen users can then zoom to at most one visible bucket (also capped at 20x) and pan while the viewport remains clamped to the complete bucket-edge range. One-finger horizontal dragging deliberately uses the orientation-aware detector so vertical dragging remains available to the parent scroll container; two-finger gestures pan and scale the horizontal viewport. Tapping a bucket toggles the existing details overlay and full-height selected-bucket tint. A supplied graph time marker initializes the same selected index.

Compute the selected bucket's viewport position directly and clip the highlight rectangle to the plot bounds. Draw the highlight over the bars so it also tints a bar that reaches the top of the plot; drawing it underneath can make such a selection invisible.

Bar-chart X labels use the same -28-degree angle, localized time hierarchy, and tick-at-label-end anchoring as line graphs. Shared time-axis label models, formatting helpers, measured label geometry, and final collision selection use renderer-neutral `GraphXAxis` names and live outside either renderer. Unlike the line graph's synthetic viewport-start boundary, a bar tick identifies a real bucket, so every visible bar label uses the same format; do not apply the line graph's contextual first-label format. Their format follows the visible duration as users zoom. Label positions remain attached to globally anchored, power-of-two bar-index layers so panning does not redistribute them. Density preserves the approximate ten-label limit and accounts for the clearance required by the measured rotated rectangles rather than their wider axis-aligned bounding boxes. Y-axis labels use duration formatting when requested.

Bars retain borders for fewer than 60 time buckets; borders are suppressed for denser charts. Series remain ordered largest-total first so stacked colors and legends stay consistent with the previous renderer.

Pixel mapping requires finite chart values and a nonzero Y range. The bar-chart UI is the final defensive boundary: it rejects non-finite values, inconsistent series lengths, inverted bounds, and expands equal finite bounds. Producers should still emit valid ranges; both database and Lua all-zero bar charts use `0..1`. Fixed database bar-chart maxima must be finite and positive.

Line and bar chart axes, ticks, and plot-area guidelines use the shared Canvas colors and `0.5.dp` thickness. The entire initial graph—including axes, bars or lines, labels, highlights, and time markers—uses the same 450 ms opacity reveal after the first measured layout; viewport changes do not restart it. Bar charts no longer animate columns upward.

## Histogram boundary

Time histograms are Compose Canvas stacked-bar charts. They reuse the shared axis renderer, stacked rectangle drawing, 12sp tick text, actual rotated-rectangle collision selection, categorical viewport helpers, and whole-graph reveal. The bottom axis title uses the theme's body text size so it remains as prominent as graph legend text. Weekday and month labels come from the localized abbreviation arrays; week labels rotate from the configured first day of the week so their text remains aligned with the producer's bins. The axis title uses only the localized unit name—do not restore technical range suffixes such as `(Mon-Sun)`.

Like pies, value-summed histograms describe proportions and cannot normalize a mixture of positive and negative bin sizes meaningfully. Validate the raw aggregated bins before percentage normalization and return the dedicated mixed-sign graph error. Count-based histograms remain non-negative by construction, and same-sign negative inputs normalize to non-negative proportions.

List-mode histograms remain static. Full-screen histograms share bar-chart horizontal interaction: two-finger horizontal pinch zoom and one-finger horizontal pan, clamped from the complete range down to one visible bucket. X-label layers are globally anchored to 1/2/5 categorical spacings and become progressively denser as the viewport narrows. This makes any omitted label reachable without redistributing labels during a pan. Keep this behavior in the renderer-neutral categorical viewport and gesture helpers so a future categorical graph can reuse it.

Histogram buckets represent local calendar units rather than equal elapsed-time slices. This matters across daylight-saving changes and unequal month lengths: hourly windows use local minutes, daily windows use local hours, week/month windows use local days, longer month windows use local weeks, and yearly windows use actual calendar months. Treat the configured end instant as inclusive when forming the exclusive sampling boundary. A month has 31 possible day buckets. All-zero input must produce finite zero-height buckets rather than `NaN`.

## Pie-chart boundary

Pie charts draw filled arcs directly with Compose Canvas and use the common reveal and graph-height policy. Values must be finite and non-negative with a finite positive total; the renderer normalizes sweep angles by that total. Legend percentages are the producer-supplied display percentages and use localized format resources.

When the final pie segments contain both positive and negative sizes, the database and Lua producers return a shared `GraphStatInitException` validation result so the standard graph error path shows the dedicated mixed-sign explanation. Keep this decision out of the Canvas view, whose invalid-data check is only a defensive rendering boundary. A same-sign negative source is normalized by the producers into non-negative proportions; mixed signs cannot form meaningful parts of one whole.

Default colors follow the palette's contrast-spreading sequence and wrap safely. Because the pie has no segment borders, automatic colors must differ across every shared edge, including the cyclic last-to-first edge when the palette repeats; adjust an automatically assigned endpoint color at that boundary rather than allowing the two arcs to merge visually. Explicit user colors remain authoritative. Once the segment count exceeds the palette size, colors repeat and every segment gains its numeric index both near the outside of its arc and in the legend. Place the measured index rectangle just inside the circumference to maximize available radial space, and choose black or white text from the segment luminance. With no repeated colors, omit labels from the arcs.

## Renderer ownership

Do not add chart-library types to graph view-data contracts. Standard and Lua producers should emit the same domain values, and any measured layout or renderer models should remain inside the Compose UI. When adding graph behavior that applies to more than one renderer, extend the neutral Canvas helpers instead of forking it per chart.

Compose each size-dependent Canvas renderer inside `BoxWithConstraints` and calculate its layout once from the exact measured pixel constraints. The same layout must feed drawing and gesture hit-testing; do not reintroduce an `onSizeChanged` state round trip or a second inspection-only layout calculation. Compose preview and screenshot rendering still runs in inspection mode, so the common reveal starts fully visible there rather than waiting for an animation that the preview capture will not advance.

## Loading height cache

`graphstatview/GraphHeightCache.kt` is a Hilt singleton exposed to Compose through
`LocalGraphHeightCache` in `MainActivity`. Application injection starts an asynchronous
startup read. `GraphStatViewContent` handles outer data loading/errors and dispatches
READY data to native or Lua graph composables. `GraphHeightCacheLayout` shares key
construction, loading estimates, and a measurement modifier; it does not decide when
a renderer is ready. `MeasuredGraphBody` applies that modifier to synchronous native
and text graph bodies, including legends and wrapping text. Headings and spacing are
already laid out while loading. The Lua heading icon depends on `graphOrStat.type`,
not the view-data subtype: generic loading DTOs must show the same icon so adding it
on READY cannot push a long title onto another line. Loading and ERROR placeholders never feed their
heights back into the cache, and cached heights never constrain ready content.

Custom Lua graphs have a second asynchronous loading phase: their view data can already
be READY while `LuaUiHost` is still invoking `render_graph`, including after a lazy-list
item is disposed and recreated during scrolling. `LuaCustomGraphView` in `LuaGraphView.kt`
owns this phase: it gets an estimate from `GraphHeightCacheLayout`, supplies the host's
loading placeholder, and applies the measurement modifier only to successfully rendered
content. Neither placeholder sizing nor content measurement changes the constraints
supplied to the Lua renderer. `LuaUiHost` stays independent of graph IDs and the cache.
Lua graphs that produce native graphs/text use the outer saved Lua graph's identity
for caching, rather than the unwrapped renderer's graph type.

Diagnostic Logcat tags: `GraphHeightCache` logs restored entry counts, estimates
(graph ID, width, dp height, exact-hit status), and changed measurements. `LuaUiHost`
logs initial render start/completion. These log on loading/render events, not draw frames.

Exact keys contain graph ID, graph type, content constraint max width in pixels, density,
font scale, and locale tags. Lookup and recording use the same constraint-width key;
`onSizeChanged` supplies only the measured height. Heights are stored in dp. Missing keys use the closest previous
measurement for the same graph and type, comparing dp width, font scale, and locale;
ties prefer the most recent measurement. If this graph has no measurements, native
graph types borrow the median height from other graphs of the same type, with matching
locale, font scale within 0.05, and dp width within 10%. Each graph contributes only its
closest matching measurement, so graphs measured in many contexts do not dominate.
Lua graphs skip this tier because their layouts can be unrelated. The final fallback
is the shared type-based 125dp/240dp estimate. Keep `fallbackHeight` exhaustive, without
an `else`, so adding a graph type requires an explicit fallback height decision.
Changes to graph data/configuration intentionally retain the old
estimate until the new content is measured. Full-screen views bypass cache lookups and
measurement entirely and retain the type-based loading fallback.

The cache keeps the latest 4,096 distinct measurements. It reuses `storage/FileCache`
(`cacheDir/filestore/graph-heights.data`, no ETag), with a versioned binary snapshot and
one IO coroutine that loads before processing writes. Writes debounce for one second;
unchanged measurements do not schedule writes. Fresh measurements win over startup
restoration. Missing, corrupt, or incompatible files are expendable and use the normal
fallback. A process killed during the debounce window can lose recent measurements.
The file lives in Android cache storage and is excluded from app backup. Startup never
blocks the main thread; loading placeholders refresh their estimate when restoration
finishes. All Long graph IDs, including zero and negative values, are valid cache keys.
The graph editor's `DemoOverlay` explicitly provides a null `LocalGraphHeightCache`,
so new-graph previews sharing an unsaved ID and previews of unsaved edits neither read
nor overwrite saved graph measurements. Previews without a provider use the same type
fallback without disk access.

`GraphHeightCacheTest` covers lookup/fallback isolation, debouncing, persistence,
startup races, corruption, invalid measurements, and bounded eviction.
