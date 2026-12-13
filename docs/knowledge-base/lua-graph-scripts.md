---
title: Writing Lua graph scripts and contributing graph scripts
description: Graph scripts and packages, including legacy built-in results, custom prepare/render hooks, stateful configuration UI, normalized package storage, DataSource API, and graph testing.
topics:
  - Graph types: graph.text, graph.data_point, graph.line, graph.time_bar, graph.pie
  - Custom UI graphs: prepare_data, render_graph, and optional render_configuration hooks
  - DataSource API: sources["name"].dp() iterates data points in reverse chronological order
  - Script config: local variables modified directly by users; PREVIEW_START/END for collapsed view
  - core.DURATION (ms, arithmetic ok) vs core.PERIOD (variable length — NO arithmetic)
  - Installed-script compatibility tests use unchanged published scripts through the real engine
  - Package lifecycle tests exercise real engine operations and gate API export lookups against version major
  - The old source catalog is deleted; permanent legacy downloads live only in the deprecated website
  - Current graph help is a sparse developer guide, not a user tutorial or website catalog
  - Local package iteration uses external tng-lua-dev tooling and staged database replacement
keywords: [lua, graph, script, package, tng, ZIP, configuration, render_configuration, prepare_data, render_graph, JSON, state, visualization, line, pie, bar, text, data_point, custom-ui, DataSource, DURATION, PERIOD, tests, tng.graph, PREVIEW, community, deprecated, LegacyGraphCompatibilityTests, release-coordination]
---

# Lua Graph Scripts

Graph scripts create custom visualizations. Unlike function scripts (which transform data streams), graph scripts return graph data structures for rendering.

## The Simplest Graph

```lua
return require("tng.graph").text("Hello world!")
```

Returns a table that Track & Graph renders:
```lua
{ type = "TEXT", text = "Hello world!" }
```

## Graph Types

| Type | Function | Description |
|------|----------|-------------|
| Text | `graph.text(params)` | Text display |
| Data Point | `graph.data_point({ datapoint = dp })` | Single data point |
| Line Graph | `graph.line_graph(params)` | Line chart |
| Time Bar Chart | `graph.time_barchart(params)` | Bar chart (not histograms) |
| Pie Chart | `graph.pie_chart(params)` | Pie chart |

See `tng/graph.lua` for full parameter definitions.

Custom UI is an additional graph result type with separate data preparation and deferred rendering phases. It can describe layouts and Compose Canvas drawing rather than selecting a built-in chart. See [Lua custom UI](lua-custom-ui.md) for that contract and its runtime constraints.

### Descriptors for built-in graphs

Built-in graph types can also return a descriptor with `prepare_data(params)` and an optional `render_configuration(params)`. Preparation receives `params.sources` (the named input sources) and `params.state` (saved per-instance configuration, or nil). There is no UI context or view mode during preparation. Return the ordinary result table for the descriptor's declared type, or nil to show no graph:

```lua
local graph = require("tng.graph")
return {
    type = graph.GRAPH_TYPE.TEXT,
    prepare_data = function(params)
        local point = params.sources.input.dp()
        if point == nil then return nil end
        local multiplier = params.state and params.state.multiplier or 1
        return graph.text(point.value * multiplier)
    end,
}
```

This works for text, data-point, line, pie and time-bar results, in either inline scripts or packages. Package identity fields are independent of this execution contract. Built-in descriptors do not need `render_graph`: Android renders the prepared result. `CUSTOM` retains its existing two-phase contract, where preparation returns intermediate data for `render_graph` instead. Preparation runs once and its result is parsed directly, not recursively treated as another descriptor. A mismatched result type or a failing preparation hook becomes a normal graph error.

Compatibility is selected by shape, not storage: a returned function still receives the original `sources` table directly, and a returned native result table without `prepare_data` is still parsed immediately. Do not wrap legacy function arguments in `params`. `NativeGraphDescriptorTests` pins both legacy shapes, all five native descriptor types, saved/nil state, errors and inline/package parity against the real engine; `LegacyGraphCompatibilityTests` exercises representative unchanged published scripts and their native parsed results.

## Multi-file graph packages

The app imports multi-file Track & Graph packages as ZIP-compatible files with a `.tng` extension. A package has `main.lua` at its root. When imported as a graph, its returned descriptor must declare `purpose = "GRAPH"` plus stable `id` and semantic `version` strings. Package IDs use concise descriptive kebab-case names, matching community Lua function IDs; reverse-domain names are not the convention. Package identity is the `(id, version)` pair. Storage format does not determine capability: inline text and package `main.lua` are evaluated identically. A legacy returned function keeps the old graph behavior. A returned descriptor table may expose package metadata, custom graph hooks, and `render_configuration`. When that hook exists, its Lua UI replaces the source preview and feature inputs. See [configuration lifecycle](lua-custom-ui.md#stateful-configuration-ui) for navigation and reset behaviour.

Lua modules use the conventional mapping: `require("renderer")` loads `renderer.lua`, while `require("chart.renderer")` loads `chart/renderer.lua`. `<module>/init.lua` is also supported. Modules are decoded on demand through a package accessor, and each graph execution has an isolated module cache so retained custom-render closures continue to resolve the correct package.

Keep every translated string table in a package-root `strings.lua` module, keyed by its purpose, and reference those values from implementation modules. For example, `strings.lua` can return `{ title = { en = "My graph" } }`, while `main.lua` uses `local strings = require("strings")` and sets `title = strings.title`. `ui.text` also accepts these translation tables directly; locale selection remains an app responsibility. This is a validated catalog package constraint, not a third-party runtime restriction. The file must be a data-only non-empty map with English and valid locale/string values. Production publishing requires all manifest locales; debug packing permits English-only work. Use `make lua-translations-graph GRAPH=<id>` to generate a reviewable draft, then the separate apply command and `make lua-validate-graphs`. See the Lua tooling KB for source adapters and draft safety rules.

Packages are stored as normalized BLOBs in SQLite and graph instances reference them. Existing single-file scripts remain supported and are not converted by the database migration. Package limits are 5 MiB compressed, 8 MiB expanded in total, and 256 entries; names must be relative safe paths and scripts must be UTF-8. There is no separate per-entry size limit.

Each graph instance separately stores nullable JSON configuration. Package rows contain only package identity/version and archive bytes, so multiple graphs can share one immutable package while retaining different state. See [Lua custom UI](lua-custom-ui.md#stateful-configuration-ui) for the renderer and serialization contract.

To build one with common ZIP tooling, run the command from inside the package directory so `main.lua` is at the archive root:

```bash
zip -r my-graph.tng main.lua data.lua renderer.lua strings.lua
```

### Local package iteration on a debuggable device

On this development machine, the external helper `~/.local/bin/tng-lua-dev` zips a package directory and replaces an already-imported package on the emulator. Use `--list` to discover graph IDs, then:

```bash
tng-lua-dev /absolute/path/to/package --graph-id <lua_graphs_table.id>
```

The ID is the Lua graph row ID, not `graph_stat_id`. Configuration and feature inputs are preserved by default; `--config-file /tmp/config.json` optionally changes configuration in the same transaction, but does not change feature mappings. The helper includes every regular package file, so new required modules are not accidentally omitted. It accepts `--serial` and `--app` for a different device or debuggable app.

This deliberately bypasses production first-write-wins package storage: replacing a shared `(id, version)` affects every graph referencing it. Keep identity/version unchanged during this local loop rather than bumping the version for each visual tweak. Native API changes still require rebuilding/installing the app. For ordinary imports without the helper, delete all graphs referencing that package so cleanup removes the stored archive before reimporting changed bytes at the same version.

The helper stops the app, preserves committed WAL data, makes an offline backup under `~/.local/state/tng-lua-dev/backups/`, edits a private copy, and stages it for restart using the [database restore lifecycle](database-backup-restore.md#restore-lifecycle). Never replace an open Room database directly. The helper is machine-local tooling, not a repository dependency. After reload, open the graph card to inspect full-screen mode and verify both portrait and landscape; installing successfully is not visual verification.

## Using Data Sources

Return a function to receive configured data sources:

```lua
return function(sources)
    local graph = require("tng.graph")
    local dp = sources["my_data_source"].dp()
    return graph.data_point({ datapoint = dp })
end
```

Track & Graph:
1. Executes script → gets function
2. Calls function with data sources
3. Renders returned graph data

### DataSource API

```lua
sources["name"].dp()  -- Next data point (reverse chronological)
```

Data points iterate until `dp()` returns nil.

## Legacy Script Configuration

Legacy single-file graph scripts use local variables for configuration:

```lua
local core = require("tng.core")
local graph = require("tng.graph")

-- Configuration
local period = core.PERIOD.WEEK
local show_labels = true

return function(sources)
    -- Use period, show_labels...
end
```

Users modify these variables directly in the script editor. Descriptor-based scripts can instead provide `render_configuration(params)` and return interactive Lua UI plus persistent state; packages are not required for that capability.

### Script Previews

Use comments to control what's shown in collapsed view:

```lua
--- PREVIEW_START
-- Script: Total This Period
local period = core.PERIOD.WEEK
--- PREVIEW_END
```

## Data Types Reference

### Durations (milliseconds)
```lua
core.DURATION.SECOND
core.DURATION.MINUTE
core.DURATION.HOUR
core.DURATION.DAY
core.DURATION.WEEK
```

Arithmetic allowed: `core.DURATION.MINUTE * 5`

### Periods (variable length)
```lua
core.PERIOD.DAY
core.PERIOD.WEEK
core.PERIOD.MONTH
core.PERIOD.YEAR
```

**No arithmetic** (months/days vary). Use separate multiplier:
```lua
local period = core.PERIOD.MONTH
local period_multiplier = 3
```

### Colors
```lua
local color = "#FF0000"  -- Hex
local color = core.COLOR.BLUE  -- Named constant
```

Named colors: `RED_DARK`, `RED`, `ORANGE_DARK`, `ORANGE`, `YELLOW`, `BLUE_LIGHT`, `BLUE_SKY`, `BLUE`, `BLUE_DARK`, `BLUE_NAVY`, `GREEN_LIGHT`, `GREEN_DARK`

## Legacy catalog deprecation and release

The old single-file source catalog, regex-based `GraphScriptTestRunner`, and website-sync command have been removed. The scripts, pages and media survive only under `docs/docs/lua/deprecated/` as permanent website content. Do not regenerate or overwrite those downloads from `lua/src`, and do not create a separate source archive. Revision history preserves the deleted authoring code.

Current graph help has one destination: the graph developer guide. There is no current Lua user tutorial, website graph catalog, or source-editor GitHub/download button. The intended catalog experience is in-app and indistinguishable from native graphs; it is not implemented by a website download page. Do not recreate `lua-graphs-root` or the deleted catalog placeholder.

Keep the new developer guide sparse: link to examples and annotated Lua source rather than duplicate an API manual; use compact input/output contract tables for bridge structures without Lua definitions. It is currently a skeleton, including a planned graph-writing agent skill (not yet created) and the existing **Launch Lua disabled** recovery feature. It links to both archived guides. The shared getting-started intro stays current in place with no archived duplicate; preserve its legacy-only restrictions in the deprecated graph-authoring guide. The old user tutorial is archived wholesale because installing single-file scripts and manually editing Lua variables is a distinct older-user workflow, not just authoring guidance.

Deprecated pages are published but excluded from main navigation and search. Their install links point directly at raw files in the deprecated directory; preserving previously copied raw links or bookmarks to moved subpages is not a requirement.

| Remote-config key | Post-merge destination | Consumers |
|---|---|---|
| `tutorial-lua` | `lua/deprecated/tutorial/lua-graphs/` | Older app help links |
| `lua-community-scripts-root` | `lua/deprecated/community/` | Older app GitHub/download buttons |
| `lua-graphs-docs` | `lua/developer-guide/writing-graph-scripts/` | Current app graph help |

Both legacy keys remain required in the shared config/schema; their schema `$comment` records deprecation on **2026-11-27** and the single-file-client era. They are not removed just because the current app no longer navigates through them. The new `lua-graphs-docs` field is required too: there is deliberately no fallback to the archived tutorial. Keeping legacy keys for released clients is separate from choosing the new client's destination. Deploy the updated configuration with the new endpoint as part of the coordinated rollout. See [remote URL navigation](remote-config-and-urls.md) for endpoint wiring.

**Release coordination:** the move is prepared on a development branch, not published. Complete the developer-guide skeleton before release. Keep the checked-in schema and config aligned with the intended post-merge paths, not today's deployed site. Coordinate merging the changed raw-file paths/configuration into master with publishing the built website around the new app release; doing only one leaves live pages, downloads or configuration routes out of sync. Validate the schema offline and verify the configured paths exist in a local MkDocs build; live URL checks cannot establish correctness for unpublished paths. A local build is not publication. Do not deploy or push as part of ordinary implementation.

Retiring downloads does not retire runtime compatibility. Preserve inline storage, migrations and feature mappings; the original `function(sources)` argument shape; direct result tables and native adapters; and the published `tng.core`, `tng.graph` and `tng.graphext` APIs. Installed scripts contain their own source and do not fetch the website to render.

### Compatibility tests and package tests

`LegacyGraphCompatibilityTests` loads unchanged published scripts from the deprecated website via generated test resources, uses fixed time and inputs, and checks parsed results for all five native graph types. This is an installed-user contract test, not a maintained catalog harness. `GraphApiLuaGraphTests` retains data-source/helper API checks, and `NativeGraphDescriptorTests` pins legacy return shapes alongside new descriptor support. Migration tests remain necessary to preserve persisted inline scripts and their input mappings.

Run these focused checks with:

```bash
make run-legacy-graph-tests
```

`make run-community-tests` runs functions, new graph packages, and these compatibility checks, and remains part of `make validate-all`. The source-to-website `sync-lua-to-docs` command remains deleted.

Calendar heatmap is the first package under `lua/src/community/graphs/calendar-heatmap/package/`; tests live outside `package/` so they cannot accidentally become shipped modules. Its version major is the required API level (currently `5.0.0`). The obsolete `lua/src/examples/` directory is removed. Do not recreate the old single-script discovery or regex configuration harness. [Graph catalog packaging and signing](lua-tooling.md#graph-catalog-packaging-and-signing) now builds a signed ZIP of packages with a minimal JSON index; app-side consumption and endpoint wiring remain future work.

### Real-engine graph harness

`make run-community-graph-tests` discovers `package/main.lua` roots and `test/test_*.lua` files under each graph directory. Each test file returns a table of named functions taking a harness. Only `package/` is zipped; tests and fixtures stay in the sibling `test/` directory outside the archive. Other files in `test/` are not discovered as suites. The JVM runner uses the actual ZIP accessor, module loader, graph preparation, UI/function invocation, and state JSON codec—not mocked Lua APIs. Time is fixed at 2026-11-14 noon UTC and locale at UK English. Each case gets a fresh script environment while its live handles remain on one leased VM.

The test-only Lua helper exposes `configure`, `prepare`, and `call`; returned sessions support `render`, `find`, `invoke`, `draw`, and `save` (JSON round-trip). Tests can supply named data-point sources, initial state, feature mappings, measured draw bounds and UI contexts. Native graph results are opaque DTOs here; native field parsing and installed-script compatibility remain covered by Kotlin tests. This harness checks emitted UI/draw instructions, not Compose pixels or native widget behavior.

`ApiUsageTracker` shares the function harness's API-spec proxy mechanism, with independent per-VM sessions. Tracking covers entry-point loading, preparation, rendering, interactions, and explicitly exercised deferred draw callbacks. Fixture construction and assertions are excluded. It records API export lookups (including constants and nested tables), not every Lua function invocation; production has no wrapper overhead. Validation compares the highest observed API requirement against the graph version major. There is no mutable global current-graph version.

This is coverage-based, not a static proof: unexecuted branches cannot be checked. Returned object methods are not separately proxied/spec'd (for example canvas scope methods); the current canvas surface is all API 5, but future method additions need explicit gating support. Include tests of deferred callbacks and configuration paths rather than only the initial render. Synthetic JVM regressions pin gating at each execution phase and ensure graph errors fail tests rather than silently becoming empty output.

Known discrepancy found by these tests: LuaK 3.4.0 evaluates `tonumber("-")` as zero, while standard Lua returns nil. The heatmap's range validation consequently accepts an unfinished minus. This is not fixed by the harness; its nonnumeric validation case uses `"invalid"`. Do not assume the plain-Lua unit suites fully reproduce the embedded engine's parsing behavior.
