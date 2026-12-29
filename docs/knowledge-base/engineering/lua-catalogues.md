# Lua catalogues and package identity

## Selection and saved graphs

For [in-app selection](../product/scripting.md), combine valid stored
packages, including local imports, with the latest verified catalogue.
`GraphTypeSelectionViewModel` chooses the highest supported semantic
version per ID. Stored bytes win ties because database insertion keeps the
first archive for an identity. Display priority
belongs to the descriptor. Break ties by stable ID so changing language
doesn't reorder tiles.

Package IDs are global. Local imports also receive signed catalogue patches.
A fork needs its own ID. Startup selects the highest stable compatible patch
for each installed major/minor pair, so preserve saved state and input keys
within that line. Keep older lines in the index to patch them after releasing
a newer minor. Only the selector collapses versions to one choice per ID.
See `GraphPackageUpdaterTest` and `GraphHelperImplTest`.

`ProductionGraphCatalogRepository` can show a verified cache before refresh.
Keep ZIP, signature and ETag together. A cached catalogue can remain useful
offline or after an endpoint changes, but its ETag only applies to its URL.
Verify before parsing or executing Lua. Filter by [API level](lua-compatibility.md)
before evaluating packages. Check descriptor identity against the index.
A broken package shouldn't hide good entries. A failed refresh shouldn't
evict a working catalogue. See `GraphCatalogParserTest` and
`ProductionGraphCatalogRepositoryTest`.

An icon failure should leave the graph selectable. Image icons are exact
case-sensitive binary asset paths. Canvas icons run without graph inputs
on the [original VM](lua-execution.md) after measurement. Resolve theme
tokens at draw time so a theme change doesn't require rerunning Lua.

## Graph catalog packaging and signing

Only `package/` contents ship, with `main.lua` at archive root. The outer
`community-graphs.zip` contains `catalog.json` and individual archives.
Keep translated titles inside packages. Incompatible index changes need a
new endpoint to preserve released clients. Packing evaluates trusted source
modules and provides no sandbox for arbitrary downloads.

Changed archive bytes require a new version. Retain the previous published
catalogue locally because `pack-graphs.lua` checks against that artifact.
Normalise metadata before compression for reproducible bytes. Direct ZIP
creation can include varying file times. Match path and size checks in
`LuaScriptAccessor.kt`. Use DEFLATE because stored entries
with data descriptors can break Android streaming readers. See `zip.lua`
and `make lua-test-tools` for archive and temporary-key tests.

The [Make targets](../../../Makefile) rebuild before signing. Direct publish
scripts sign existing files. Debug builds load signed assets locally and
need reinstalling after changes. Both catalogues resolve public keys under
`assets/catalog-keys/`. Keep private keys outside the app. Production uses
the configured `.private-key-path`. Publish the matching catalogue and
signature from [lua/catalog](../../../lua/catalog) together. Signing alone
doesn't deploy them.

The optional machine-local `tng-lua-dev` helper uses the Lua graph row ID,
not the graph-stat ID. It bypasses immutability and changes **every** graph
sharing that version on the test device. Preserve the [staged restore
protocol](database.md#backup-and-restore). Native API edits require rebuilding.

## Localisation

Catalogue graphs keep translations in a data-only `strings.lua` at the
package root. Applying a draft rewrites the entire map, so keep logic
elsewhere. The descriptor title must match one of its tables. Pass tables
to the app for language and script matching with explicit English fallback.
These authoring checks don't restrict third-party imports.

Set `lua_format = true` alongside the locale keys for strings used as the
format argument to `string.format`. Set `markdown = true` for strings
rendered as Markdown. Both flags are optional, default to `false` and can
be combined. Translation tooling never infers them from the text. Lua code
iterating a translation table must skip boolean values.

Packing and debug publishing allow incomplete translations while checking
English, locale codes and format specifiers. Malformed formats can break
graph execution. Markdown checks run only during draft generation and
apply to keep the Lua packer independent of Python. `make lua-validate-graphs`,
production publishing and `validate-all` require every manifest locale.
See the [graph strings contract](../../../scripts/translations/README.md#catalog-graph-strings-contract).

Edit [function sources](../../../lua/src/community/functions), never generated
catalogue output. Categories and enum options use shared underscore keys.
The runtime can parse more enum shapes than catalogue validation supports.
`lua-validate-functions` checks all manifest languages and unique titles.
`lua-detect-changes` checks version bumps against the previous catalogue.

A saved node retains the script and complete locale maps for the shared
keys it used. Pasted scripts can lack that lookup table. Keep unresolved
enum options visible as raw keys. Declaring `version` also hides the editor
even on a pasted script. See `LuaFunctionMetadataAdapter`.

[Explicitly requested translations](../localization.md) target one function,
one graph or shared records. Draft export reads `shared-translations-data.lua`
so English-only drafts needn't weaken release checks. Make review edits in
`draft.json` under `build/translation-drafts/lua`. The offline
`lua-translations-apply` step ignores edits to the `draft.lua` preview.
It resolves IDs against current source and
requires complete suites. Apply and response reuse both check the original
English snapshot to prevent stale translations overwriting newer work.
