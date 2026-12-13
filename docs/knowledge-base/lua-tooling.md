---
title: Lua tooling, build process, publishing, and adding new config types
description: Lua source structure, function and ZIP graph catalog packaging/signing, release-aware API-level selection, validation, publishing, and adding new configuration types.
topics:
  - Directory: lua/src/community/functions/, lua/catalog/, lua/tools/, lua/src/tng/
  - Build catalog: lua tools/pack-functions.lua → catalog/community-functions.lua
  - Graph catalog: deterministic ZIP of package ZIPs plus catalog.json; signing uses the existing envelope/key configuration
  - Validation tools: verify-api-specs, validate-functions, pack-functions, detect-changes
  - API levels are release batches: reuse an unreleased maximum, otherwise increment the released maximum once
  - Lua API tests: caught assertions require finish_tests; the suite runner provides a finalization fallback
  - Catalog publish: make lua-publish-debug / make lua-publish-prod rebuild before signing; direct Lua publish scripts only sign existing catalog
  - Adding config types: 8 implementation files + 5 test files must ALL be updated
keywords: [lua, tooling, build, pack-functions, catalog, luarocks, serpent, validation, tests, test runner, finish_tests, config-types, debug-publish, prod-publish, publish-functions-prod, api-specs, api-level, release, make]
---

# Lua Tooling and Project Structure

## Directory Structure

```
lua/
├── src/community/functions/    # Community Lua functions
│   └── function-name/
│       ├── function-name.lua
│       └── test_function-name.lua
├── src/community/graphs/       # Graph directories: package/ plus test/test_*.lua files
├── catalog/                    # Generated catalog output
├── tools/                      # Build and validation scripts
└── src/tng/                    # TNG API and .apispec.lua files
```

The former graph catalog and its source-to-website sync tooling are retired. See
[legacy graph deprecation](lua-graph-scripts.md#legacy-catalog-deprecation-and-release)
for permanent website downloads, runtime compatibility tests, and the coordinated
release requirement. `run-community-tests` runs functions, API-gated graph package
tests, and installed legacy graph compatibility checks. See the
[graph harness](lua-graph-scripts.md#real-engine-graph-harness) for discovery and
execution semantics. Graph catalog packaging and signing are implemented; app-side
download/selection is wired into the graph-type selector; see the runtime notes below.

## Building the Function Catalog

The catalog bundles all community functions for distribution. The Android app downloads it at runtime.

**Prerequisites:**
```bash
brew install lua luarocks
luarocks install serpent
```

**Generate catalog** (from `lua/` directory):
```bash
lua tools/pack-functions.lua
```
Output: `catalog/community-functions.lua`

Translation tooling operates on the individual files under
`lua/src/community/functions/`, never on this generated catalog.
`lua/tools/export-translatable-copy.lua` executes source modules and exports
their inline copy. `scripts/translations/translate_lua_catalog.py` regenerates
one explicitly selected function or graph at a time, reusing the shared language
manifest, domain brief, and provider adapter, then emits validated drafts under
`build/translation-drafts/lua`. Generation is paid but does not edit source.
It writes both machine-readable `draft.json` and paste-ready `draft.lua`.
Reviewers can copy the Lua manually or apply the JSON separately with
`make lua-translations-apply DRAFT=…`; the apply command makes no API call and
rejects partial language suites or partial functions/graphs. Draft JSON contains
the original English and keyed translations, not writable paths. Apply and response
reuse reject mismatched English snapshots; there is no persistent source-hash
state or incremental graph translation. Drafts lacking a snapshot must be regenerated.
The apply step re-executes the
current source modules, maps IDs back to their source files, and replaces only
the expected title, description, and inline config-name tables (or selected
shared records); graphs rewrite only their complete data-only `strings.lua` map.

Source-specific extraction/writing lives in `lua_translation_sources.py` adapters.
The common `lua_catalog.py` and `translate_lua_catalog.py` pipeline handles keyed
fields, response validation, batching, providers, retained responses, and drafts.
Use `make lua-translations-graph GRAPH=calendar-heatmap`; review its
`build/translation-drafts/lua/graphs/calendar-heatmap/draft.json` and `draft.lua`,
then apply with the existing command. Function drafts live under `lua/functions/<id>`;
shared drafts under `lua/shared`. See `scripts/translations/README.md` for the full
workflow. Do not run paid generation during ordinary feature implementation.

The exporter uses `tools/lib/json.lua`, a small dependency-free, encode-only
JSON encoder used by tooling (including graph descriptor extraction). It is not
shipped in the Android app and does not parse provider responses.

Shared copy is stored as editable records in
`lua/src/community/shared-translations-data.lua`. The normal
`shared-translations.lua` wrapper indexes and strictly validates those records.
This separation lets draft tooling inspect a newly added English-only record
without weakening runtime or release validation.

The shared language manifest must begin with English, and both its Python and
Lua readers reject it otherwise. Generated function tables list English first;
shared records list `_id`, then English, then the remaining manifest languages.
This source order is for review and navigation only—Lua tables and the parsed
Kotlin maps are unordered at runtime.

Prefer the `make` targets when publishing. `make lua-publish-debug` and `make lua-publish-prod` depend on `lua-pack-functions`, so they rebuild `lua/catalog/community-functions.lua` before signing. Running `lua tools/publish-functions-debug.lua` or `lua tools/publish-functions-prod.lua` directly only signs/copies the existing catalog file; if you skip packing first, you can publish stale catalog content.

## Validation Tools

Run from `lua/` directory:

| Tool | Purpose |
|------|---------|
| `lua tools/verify-api-specs.lua` | Ensures TNG API exports have API level specs |
| `lua tools/get-max-api-level.lua` | Returns highest API level across specs |
| `lua tools/validate-functions.lua` | Validates required fields, every manifest language in inline/shared copy, title uniqueness in every language, and every shared translation reference |
| `lua tools/validate-graphs.lua` | Validates graph metadata, required strings.lua structure, title membership, and every manifest locale |
| `lua tools/pack-functions.lua` | Performs publish-time validation, including resolving category, config-name, and enum-option shared translation keys |
| `lua tools/detect-changes.lua` | Compares functions against published catalog |

`make validate-all` is the release gate. Keep new validation and its tests
reachable from this target; a check that only runs from an ad-hoc command can
otherwise be missed before publishing.

### Choosing an API level for new Lua APIs

Lua API levels describe the app release batch in which an interface first
becomes available. They do **not** increment independently for each module,
revision, or feature. All new Lua APIs destined for the same upcoming app
release use the same API level.

Before assigning a level:

1. Identify the most recent shipped app release tag.
2. Run `make lua-get-max-api-level` to find the maximum in the current working
   tree.
3. Compare every changed `lua/src/tng/*.apispec.lua` file against that release,
   for example:

   ```bash
   jj diff --from <last-release-tag> --to @ --summary -- 'glob:lua/src/tng/*.apispec.lua'
   ```

4. Determine whether the current maximum was already present in the shipped
   release:
   - If the maximum was introduced after the release, reuse it for every other
     API being prepared for the same next release.
   - If the shipped release already contained that maximum, assign
     `current maximum + 1` to all newly introduced APIs.

Never infer the next level from an individual spec's existing values. A newly
created module starting at level 2 is wrong when the released API surface has
already reached a higher level. Conversely, do not keep incrementing merely
because another unreleased module has already claimed the next level.

Audit the complete release diff rather than only the file currently being
edited. Update both the `.apispec.lua` declarations and matching `@since`
annotations in the Lua source. Then run:

```bash
make lua-get-max-api-level
make lua-verify-api-specs
make lua-test-api
```

For the work following app release `v10.5.1`, API level 4 was already shipped,
so the new canvas, custom UI, graph UI, theme, and custom graph interfaces all
belong to API level 5.

### Lua API test finalization

`make lua-test-api` runs the suites under `lua/src/tng/test/`. Their shared
`test(...)` helper catches assertion errors so later tests can still run. Each
suite must therefore end with `helpers.finish_tests()`, which prints the
summary and exits nonzero if any caught test failed; without finalization, a
directly executed suite can print failures and still return success.

The aggregate runner executes each suite through a wrapper that calls
`finish_tests()` after the suite returns. This is a safety net for an omitted
explicit call. It does not finalize twice because an explicit `finish_tests()`
terminates that suite process. Keep the explicit call so individual suite files
remain safe to run directly.

## Catalog Inspection

`make lua-list-graphs` lists source Lua graph package IDs, versions and
`sort_priority` values in ascending priority/ID order, without building or
signing a catalog. Run `lua tools/list-graphs.lua <source-root>` from `lua/` to
inspect another source tree. Missing, nonnumeric and non-finite priorities print
as `last` and sort after finite priorities. This lists Lua packages, not native
graph options or a version/API-filtered installed catalog.

The app reads `sort_priority` from the package descriptor, not `catalog.json`.
Native graph priorities are 1–7 in their established order (line, bar, pie,
average time between, histogram, last value, manual Lua). Fractional/negative
priorities interleave Lua graphs anywhere; calendar heatmap uses 1.5, immediately
after line graph. Equal priorities use stable IDs, never translated titles.

```bash
# From repository root (all functions):
make lua-print-catalog

# From lua/ directory (with optional API level filter):
lua tools/print-catalog.lua          # All functions
lua tools/print-catalog.lua 1        # Only API level 1 compatible
```

## Catalog Publishing

Debug publishing signs the catalog with a fresh keypair and copies it into debug assets:
```bash
make lua-publish-debug
```

Creates in `app/app/src/debug/assets/functions-catalog/`:
- `community-functions.lua` - The catalog
- `community-functions.sig.json` - Signature metadata

The public key is written separately to
`app/app/src/debug/assets/catalog-keys/debug-functions.pub` (the signature's `keyId`).
Both catalog kinds use fixed debug key filenames (`debug-functions.pub` and
`debug-graphs.pub`), replacing their own key with a fresh keypair on each publish
without accumulating timestamped keys or overwriting the other catalog's key.

Because these are Android assets, rebuild/reinstall the debug app before expecting a running APK to see the changed debug catalog.

Production publishing signs `lua/catalog/community-functions.lua` with the production key:
```bash
make lua-publish-prod
```

This expects `lua/.private-key-path` to contain the absolute path to the password-protected production private key. It writes:
- `lua/catalog/community-functions.lua`
- `lua/catalog/community-functions.sig.json`

Commit the catalog and signature together. Production clients fetch those files from the URLs in `configuration/remote-configuration.json`; currently they point at the `master` branch raw GitHub URLs for `lua/catalog/community-functions.lua` and `lua/catalog/community-functions.sig.json`. No app release is required for a catalog-only update as long as the existing production public key remains valid.

## Graph catalog packaging and signing

The graph catalog is a ZIP of ZIPs, not executable catalog Lua. Build it with
`make lua-pack-graphs`, producing `lua/catalog/community-graphs.zip`:

```text
community-graphs.zip
├── catalog.json
└── calendar-heatmap-5.0.0.zip   # main.lua and other package/ files at its root
```

The JSON contract is `{ "graphs": [...] }`. Incompatible format changes use a new
catalog endpoint and remote-configuration key, preserving the old endpoint for
older apps rather than embedding a format version in the index. Each graph record
contains `id`, `version`, optional `deprecated`, and `archive` (the root ZIP entry
name). `deprecated` remains a positive integer API level, matching functions;
`version` is semver whose major is the minimum required API level. A consumer can
filter using `version.major <= supported_api_level` and absent
`deprecated` or `deprecated > supported_api_level`, as for functions. These are
API levels, not app version codes. Metadata such
as translated titles and descriptions stays inside each package, to be read by
the app after filtering and evaluating the selected package. Multiple versions
of an ID are permitted; duplicate `(id, version)` pairs are rejected.

The catalog tools are Lua, including the tests; graph packing does not use Python.
`tools/pack-graphs.lua` uses shared traversal, metadata validation, semver and JSON
helpers. `package-loader.lua` evaluates trusted entry points with isolated module
state, real `tng` Lua modules and package-local `require`, including dotted names
and `init.lua`. It does not invoke preparation/render callbacks or supply native
Android implementations. This is authoring tooling, not a sandbox for arbitrary
downloads. Discovery skips `test/` and never treats nested package modules as
additional graphs. Only `package/` contents, including binary assets, are shipped.

Every catalog build validates a package-root, data-only `strings.lua` with a
non-empty map of keyed translation tables, English present, supported locale
codes, and preserved Lua format specifiers. Descriptor titles must match one of
those tables. Debug packing allows incomplete languages while iterating.
`make lua-validate-graphs` and `make lua-publish-graphs-prod` require complete
translations for every manifest locale; `validate-all` includes this strict gate.
Missing translations are not permission to generate or manually fill them.
Third-party runtime imports remain unrestricted by this authoring convention.

Prerequisites are Lua 5.3+ (UTF-8 validation), OpenSSL, libarchive's `bsdtar` with
`--mtime` support, `unzip`, and the existing POSIX shell/file tools. The shared
`zip.lua` invokes `bsdtar` rather than implementing an archive writer. It first
stages a normalized GNU tar, then converts it to ZIP: direct filesystem-to-ZIP
creation also records changing access/change times in ZIP extra fields, making
otherwise unchanged packages differ. Tests compare builds separated in time.
Source files themselves are never touched by normalization.

Inner ZIPs use DEFLATE level 6; the outer ZIP uses fast DEFLATE level 1 for its
already-compressed packages. Do not use STORED/level 0: bsdtar writes data
descriptors for those entries, which JVM/Android streaming readers cannot reliably
consume. `zip.create` accepts only compression levels 1-9 to prevent that fallback.
Entry order, timestamps and permissions are normalized for repeatable bytes on
the same toolchain. The previous output catalog is checked before replacement:
changed archive bytes at an unchanged identity fail with a version-bump error.
This checks the previous local artifact, not a remote publication history; retain
the published catalog when preparing its replacement. Package safety and size
limits match current client imports. No translation-completeness policy is added
by this packer.

- `make lua-publish-graphs-debug` rebuilds, signs with a fresh ephemeral P-256 key,
  and stages the ZIP and `community-graphs.sig.json` under ignored
  `app/app/src/debug/assets/graphs-catalog/`. Its `debug-graphs.pub` public key goes
  in shared `app/app/src/debug/assets/catalog-keys/`, alongside function debug keys.
  Rebuild/reinstall the debug app to include changed assets. Runtime
  graph-catalog loading in debug builds reads these assets directly.
- `make lua-publish-graphs-prod` rebuilds and writes
  `lua/catalog/community-graphs.sig.json`. It uses the same `.private-key-path`
  and production public-key asset as functions. OpenSSL prompts for an encrypted
  key's password. It verifies the signature before replacing the signature JSON.
  It first runs strict graph validation, before rebuilding or signing. Run this
  intentionally; ordinary feature verification uses temporary test keys.

The signature envelope is the existing `keyId`, `algorithm`, `signature` JSON
format (`ECDSA-P256-SHA256`, base64 DER), covering the complete outer ZIP. Both
function and graph publishers now delegate to `catalog-publishing.lua` and the
existing OpenSSL `signing.lua` primitives. Shared shell helpers quote paths and
check exit statuses, and shared signature generation verifies before replacing
metadata for either catalog kind. Debug publishing overwrites its own artifact
names without clearing unrelated files in the output directory.

Both catalog kinds use the production public key at
`app/app/src/main/assets/catalog-keys/prod-key-1-pub.pem`. App verification resolves
the envelope's `keyId` within `catalog-keys/`, not a catalog-specific directory.
Moving a key does not change its ID or bytes, so existing signatures remain valid.
Private keys are never bundled. Debug keys live in the ignored debug asset
`catalog-keys/` directory; catalogs and signatures stay in their respective
`functions-catalog/` and `graphs-catalog/` directories. Direct debug publishing
scripts accept optional catalog, catalog-output-directory, and key-output-directory
arguments (in that order), allowing tests to keep all artifacts in temporary paths.

Neither target uploads or deploys anything. Direct
`lua tools/publish-graphs-debug.lua` / `lua tools/publish-graphs-prod.lua` commands
only sign an existing archive; prefer Make targets to rebuild first.
Commit production ZIP and signature together after intentional signing, not an
unsigned build or a debug key.

### App graph catalog loading

`GraphTypeSelectionViewModel` loads the catalog for the graph configuration screen.
Its state starts at Loading; the dialog then presents native types plus catalog
packages and packages retained in the database by saved Lua graphs (including local
imports). `DataInteractor.getLuaGraphPackages()` reads the normalized package table;
`GraphCatalogParser.parseStoredPackages` reuses descriptor/title/icon parsing and
filters unsupported, deprecated, or invalid packages. Local choices can appear before
the network responds and remain available when catalog loading fails. Each catalog
emission is merged with those local choices by package ID, keeping the highest
compatible semantic version; stored bytes win equal-version ties to match database
insertion semantics. This only changes available choices, not existing saved graph
versions. Packages still follow the existing unreferenced-package cleanup rules.
Failed first loads expose the native types/manual Lua tools with an error.
Choosing a package directly calls the screen-scoped Lua configuration ViewModel
to replace its in-progress source with the package bytes (no database write until
Create/Update). Reselecting a package or the manual Lua tools is an explicit reset
action. There is no selection counter or composition effect replaying selections,
so rotation/recomposition does not reset in-progress state. Import failures use
`LuaGraphImportError`, distinguishing download/network failures from invalid
packages imported from any source.

`ProductionGraphCatalogRepository` emits a verified cached catalog before doing any
network work, then revalidates using the existing downloader's ETag/If-None-Match
support. HTTP 304 retains the displayed list; changed catalogs are verified and
parsed before replacing the cache and emitting a complete new list. Offline,
signature, or parse failures during refresh retain the previous usable catalog.
One FileCache record holds base64 ZIP bytes and the signature envelope together,
with the catalog ETag, rather than independently updating two cached files. The
record also retains its source URL: a changed endpoint can still show the previous
signed catalog immediately but must not reuse an ETag belonging to another URL.

`GraphCatalogParser` uses the shared `CatalogSignatureVerifier` before decoding
the index or executing Lua. Its short-lived file in the app cache is read through
`ZipFile` and deleted in `finally`, allowing indexed access to selected packages
and handling STORED data descriptors from other ZIP writers. Our current packer
uses stream-compatible DEFLATE for both the outer catalog and inner packages.
Inner DEFLATE packages still use the existing script accessor. It filters semver majors against
`LuaEngine.getMaxApiLevel(lock)` and omits entries deprecated at/below that API
level, keeping the latest compatible version per ID. Only supported packages are
evaluated for translated titles; index/package identities must agree. Broken
individual packages are skipped. Titles are detached, while canvas icon callbacks
retain their originating VM affinity without keeping its execution lock acquired.
An optional descriptor `icon` is either a package-relative image path (PNG/WebP,
decoded by Android) or a `tng.canvas.create(...)` function. The parser retains
the canvas function without invoking it. The grid uses the same measured
`LuaCanvas` implementation as ordinary Lua UI: it supplies actual pixel bounds,
device density/font scaling and the non-linear SP conversion table once measured.
`GraphTypeSelectionViewModel.callIconCanvas` executes it on the default dispatcher
under a short-lived affinity lock, released in `finally`.
Icons have no graph inputs or configuration and should use theme colour tokens,
not branch on the current theme. Instructions are retained for the mounted canvas
and regenerated only when the callback, measured size or density changes.
Recomposition/scrolling does not itself execute Lua. Reopening the dialog or
recreating the composition can generate them again. Theme tokens resolve at draw
time; there is no icon-specific logical canvas or host scaling transform.
Image paths are exact, case-sensitive package paths, not module names, URLs or
Android resource IDs. `LuaScriptAccessor.readAsset` reads binary bytes without
UTF-8 decoding and applies the package's existing path validation. Images decode
off the UI thread with sampling near their display size. Missing/broken icons
use the existing placeholder without removing an otherwise valid graph.
Titles are resolved using the normal translation helper. The grid measures all
available titles before drawing to reserve a uniform, vertically centered text
area; updates remeasure the complete list rather than publishing tiles one by one.

Debug builds use `DebugGraphCatalogRepository` and locally published signed assets,
without production HTTP/cache access. Function and graph catalogs share public
key lookup and signature verification; private keys remain outside the app.
The `graph-catalogue-location` and `graph-catalogue-signature` remote endpoints
point to `refs/heads/master`. Configuration changes
and catalog artifacts are not deployed by building or installing the app.

`make lua-test-tools` discovers the Lua packaging/signing suite alongside the
existing Lua suites, so it remains covered by `make validate-all`. It uses real
archives, binary assets, the heatmap, both catalog kinds and temporary OpenSSL
keys; no production secrets or network are needed. The shared semver parser now
rejects malformed suffixes and leading zeroes for both catalogs.

## Adding New Configuration Types

8 files + 5 test files to update when adding new config types (text, number, checkbox, enum, etc.):

**Core Implementation:**
1. `LuaFunctionConfigSpec` - Data DTO (what Lua defines)
2. `LuaScriptConfigurationValue` - Database serialization
3. `LuaScriptConfigurationInput` - ViewModel with mutable state
4. `LuaScriptConfigurationInputFactory` - Creates inputs from specs
5. `LuaScriptConfigurationEncoder` - ViewModel → Database
6. `ConfigurationValueParser` - Database → Lua VM
7. `ConfigurationInputField` - UI component
8. `LuaFunctionMetadataAdapter` - Parses Lua config items

**Tests (will fail via reflection if you miss types):**
- `LuaFunctionMetadataTests`
- `LuaScriptConfigurationInputFactoryTest`
- `LuaScriptConfigurationEncoderTest`
- `ConfigurationValueParserTest`
- `FunctionGraphSerializerTest`

**Naming:** PascalCase for `@SerialName`, snake_case in Lua.
