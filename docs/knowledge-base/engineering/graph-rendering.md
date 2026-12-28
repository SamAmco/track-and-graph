# Graph rendering

## Meaning of the data

Native factories and Lua adapters feed the same charts. Keep measured
layout in Compose so both routes use the same axes and hit testing. Report
invalid input through the producers' localised graph error path. Canvas
still needs finite values and a nonzero range to map pixels safely.

- Signed stacked bars need separate positive and negative extents. A net
  sum can hide both extremes. A fixed maximum still leaves negative data
  visible. Lua segments with equal labels but different colours remain
  distinct (`TimeBarchartLuaHelper` and `BarChartDataFactory`).
- Pie segments and value-summed histogram bins represent proportions.
  Check signs **after aggregation, before normalisation**. All-negative
  totals can become positive proportions. Mixed signs have no meaningful
  whole. An empty histogram needs finite zero heights. Pie colours must
  also differ across the wraparound edge.
- Histograms use local calendar units across daylight saving and unequal
  months. Include the configured end instant when deriving the exclusive
  sampling boundary.

## Interaction

Keep list charts static. Full-screen horizontal pan must leave vertical
scroll to the surrounding column. The general transform detector can
consume those drags. Lock a line-chart pinch to one axis per gesture.
Horizontal movement shouldn't rescale Y. Vertical zoom centres on the
visible data and remeasures ticks on release to avoid a jumping gutter.
Calculate drawing and gesture coordinates from the same measured constraints.

Keep expensive full-screen data alive while the destination survives.
Restarting it whenever lifecycle collectors return causes a loading flash.

## Placeholder heights

`GraphHeightCache` estimates list heights to reduce scroll jumps. Measure
only successful content, never constrain ready content with its estimate.
Keep title icons present through loading to avoid reflow. Use identical
constraint widths for lookup and recording. Density, locale and font scale
affect wrapping. Fresh measurements win over asynchronous disk restoration.

Lua can still be rendering after outer data is ready. Cache by the saved
Lua graph even when it returns a native chart. Borrowing other Lua graphs'
heights is unreliable because their layouts are arbitrary. Bypass caching
for full-screen content and unsaved editor previews. Zero and negative IDs
can be valid, so previews opt out via `LocalGraphHeightCache`.
