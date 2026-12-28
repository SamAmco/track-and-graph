# Lua API compatibility

## Assigning an API level

Levels apply across all [Lua modules](../../../lua/src/tng). Compare every
changed `*.apispec.lua` with the last shipped app tag. If the maximum level
has already shipped, increment it once. Otherwise reuse the unreleased
maximum across modules in that release. Update matching `@since` annotations.
Check `lua-get-max-api-level`, `lua-verify-api-specs` and `lua-test-api`
in the [Makefile](../../../Makefile). Plain Lua suites catch assertions,
so call `helpers.finish_tests()` to report failure when run independently.

The semantic version **major** of a community function or graph declares
its required API level. Deprecation also uses API levels. A client at or
above the deprecation level should omit the item from new selections.
Installed scripts still need to execute.

## Function nodes

A single input supplies a source directly. Multiple inputs supply a table.
The function test harness takes an array of sources even for one input.
Check empty input, native configuration types including false, defaults,
preservation of untouched fields and newest-first iteration. Pass the whole
data point to `core.date` to retain its offset.

New configuration types cross the Lua metadata parser, node editor,
persisted graph and runtime conversion. Test editing a saved node and
evaluating it after reload. See `LuaFunctionMetadataTests`,
`FunctionGraphSerializerTest` and `ConfigurationValueParserTest`.

## Existing graph scripts

Dispatch by returned value, independent of inline or packaged storage.
Legacy functions receive `sources` directly. Native result tables without
a preparation hook are already complete. For native descriptors, prepare
once and parse the result as the declared type. Custom graphs keep opaque
prepared data for [rendering](lua-ui.md).

The deprecated website hosts the original downloads for older clients.
`make run-legacy-graph-tests` exercises unchanged scripts plus native
descriptor parsing. Keep [remote endpoints](remote-content.md) for that
audience even when the current guide points to annotated API source.

## Real-engine graph harness

`make run-community-graph-tests` runs named cases from sibling
`test/test_*.lua` files against the actual ZIP loader and VM. Use
[heatmap tests](../../../lua/src/community/graphs/calendar-heatmap/test)
for configuration, save/reload, interaction and measured drawing examples.
Fix time and inputs when testing calendar boundaries.

`ApiUsageTracker` observes exercised export lookups, including constants,
under the script's declared level. Unvisited branches and methods on
returned objects can escape detection. Exercise deferred callbacks and
configuration as well as preparation. The harness sees instructions, while
native parsing and actual Compose pixels need separate coverage.

Embedded LuaK has accepted a lone minus as zero where standalone Lua
returns nil. Test unfinished numeric input on the embedded runtime.
