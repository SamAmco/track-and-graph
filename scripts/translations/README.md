# Translation scripts

This directory contains local, build-time translation tooling. It does not run
inside the Android app.

## Shared infrastructure

`configuration/translation-languages.tsv` is the single checked-in language
manifest shared by Python and Lua. `languages.py` parses it for Python. It contains the 66 non-English,
non-RTL written-language targets from Google Play's supported localization list.
Regional variants are collapsed where they share a script; Chinese remains split
into Simplified (`zh-Hans`) and Traditional (`zh-Hant`). Each row also records
the exact Google Play listing locale so Play's mixture of language-only and
language-region identifiers is explicit without a second mapping.

`providers/base.py` defines the provider-neutral interface;
`providers/openai_responses.py` contains the OpenAI implementation.
`translation_runtime.py` centralizes provider construction, target parsing, and
domain-brief validation. Release-note, Android-resource, and future
function-file workflows share this infrastructure while retaining format-aware
source extraction, validation, and output wrappers.

## Frameit captions

`translate_frameit_captions.py` translates the eight English Play Store
screenshot headings in `fastlane/frameit/screenshots/en-GB/title.strings` and
writes one `title.strings` file per Google Play locale. It validates the exact
caption keys, one-line values, and preservation of `Lua`. Raw provider outputs
are retained under `/tmp/track-and-graph-frameit-translations` for inspection.

This is an explicit paid operation. Do not run it merely because screenshots
are being generated:

```bash
make frameit-translations-generate
make frameit-translations-generate TRANSLATION_ARGS="--target de=German"
```

## Android app resources

`translate_app_resources.py` treats unqualified English resource files as the
only source of truth. It discovers every
`app/*/src/*/res/values/strings.xml`, so adding a module or source set does not
require updating the translation script. Non-user-facing source-set strings
must opt out with `translatable="false"`.

It never copies a target-only resource back into English. A read-only audit
lists missing and stale translations plus `deletion_candidates`: resources
which exist only in a translated file, or translated overrides of an English
resource marked `translatable="false"`.

```bash
python3 -B scripts/translations/translate_app_resources.py audit
# Equivalent:
make translations-audit
```

Every translation is associated with the hash of the English value it was
translated from in `app_translation_state.json`. Untracked translations are
stale. Changing a target-language value alone does not trigger translation, but
changing its English source always makes it pending, regardless of whether the
target was generated or edited by a person.

The repository's pre-existing translations were adopted without API calls by
baselining them against the current English source. The same command is
available for a deliberate future import of translations:

```bash
make translations-baseline
```

Baselining says that the current target values correspond to the current
English values, so it must not be used to silence genuinely stale translations.

Translation is incremental. Direct script use requires either one or more
targets or `--all-targets`; the explicit paid-operation Make target defaults to
all supported locales:

```bash
make translations-generate

python3 -B scripts/translations/translate_app_resources.py translate \
  --target fi=Finnish
# Targeted Make run overrides the all-targets default:
make translations-generate TRANSLATION_ARGS="--target fi=Finnish"

python3 -B scripts/translations/translate_app_resources.py translate \
  --all-targets
```

Resources are parsed locally and sent as bounded JSON batches rather than raw
XML. The shared domain brief accompanies every batch. Valid results are merged
into the locale file. Validation requires exact resource IDs,
printf placeholders, protected escapes, inline XML structure, and string-array
ordering; target languages may supply their own Android plural quantities.
Each request also receives a bounded sample of that locale's existing or
earlier-batch translations, providing automatic terminology/style memory
without maintaining a separate glossary. `--reference-characters` tunes that
sample. Selection is independent of XML order: references sharing meaningful
English words or resource-name terms with the current batch rank first. Any
remaining allowance is filled deterministically across source sets. Common
English stop words and structural name terms such as `title` and `button` do
not create false relevance. Oversized entries are skipped rather than blocking
smaller useful references.
Failures remain pending for the next incremental run. Locales run concurrently
with a default limit of eight workers; `--batch-characters` and `--max-workers`
can tune request size and concurrency. With the current source catalogue, the
15,000-character default produces four initial requests per untranslated
locale; later incremental runs usually need only one.

If a batch fails validation, the tool makes a conservative best effort to turn
the response into readable Android resource XML in a `translation_failure_*.xml`
file. A uniquely repairable one-character JSON syntax error is corrected for
this preview; values that cannot be recovered remain as clearly marked English
source entries. The error and full source identity are retained as `tools:`
metadata. The file deliberately starts with non-XML text, so Gradle cannot
produce a passing build while it remains unresolved. If some values cannot be
recovered, the original raw response is also retained at the bottom of the XML.

Edit the XML preview directly. Remove `tools:unrecovered="true"` after replacing
any English fallback, then validate and merge it without an API call:

```bash
make translations-apply-failure \
  TRANSLATION_ARGS="app/app/src/main/res/values-b+nl/translation_failure_….xml"
```

The command applies nothing unless IDs, placeholders, protected escapes, arrays,
plurals, and inline markup all validate. On success it updates incremental state
and removes the resolved artifact.

The script preserves target-only entries while reporting them. Deletion is a
separate, deliberate cleanup step.

## Concise release notes

`prepare_release_notes.py create` opens an English Markdown-subset draft with
the commits since the latest release tag appended below a protected reference
marker. Only the text between the release-note markers is published. It writes
English and every returned translation directly to the current versionCode's
Fastlane changelog path. Google Play and the GitHub release both consume the
English file from this suite; the workflow never writes under `announcements/`.

The prompt asks for at most 500 characters and results are checked for both that
limit and preserved Markdown structure. Invalid translations are still written
and listed in the JSON summary. Repair those files locally, then rerun the
offline `prepare_release_notes.py validate` command until all manifest locales
pass. The Make proxies are `make release-notes` and
`make release-notes-validate`.

## In-app announcements

`translate_announcements.py` sends a complete long-form Markdown announcement
in one request per locale. It runs locales concurrently, validates that
protected content and Markdown structure survived, and reports exact failures.
Every returned translation is written so small structural defects can be
repaired locally. Paid retries are opt-in with `--retries`; the default is zero.

`domain_brief.md` is compact English context explaining the app's stable domain
model and ambiguous terminology. It is included in every translation request.
Its core section must not be removed. The 8,000-character ceiling is a generous
safety limit, not a target: retain useful context when adding new concepts.

```bash
python3 scripts/translations/translate_announcements.py \
  announcements/10.0.0/en.md
```

The same translation command handles release announcements and general news.
The command translates every supported target by default. Use repeated
`--target es=Spanish` arguments for a test or selective rerun. It reads
`OPENAI_API_KEY` from the environment and never writes it. By default, each
returned locale is written directly beside the English source. An explicit
`--output-dir` remains available for isolated tests.

The final JSON line lists invalid locales and their failed checks. After local
repairs, validate the outputs without making API calls:

```bash
python3 scripts/translations/markdown_validation.py \
  announcements/10.0.0/en.md \
  announcements/10.0.0/*.md
```

After reviewing and repairing the locale files in place, rebuild and validate
the index instead of editing its locale object manually:

```bash
make announcement-index-update REVISION=<revision> DIRECTORY=<directory> MIN_APP_VERSION=<version>
make announcement-validate
```

For a new app-release announcement, add `APP_RELEASE_VERSION=<version>` to the
index command. Existing release metadata is preserved when refreshing locale
files. The legacy `changelogs` index map is frozen and never updated.

## Lua community copy

`lua_translation_sources.py` contains read/write adapters for function modules,
graph packages, and shared-copy records. `lua_catalog.py` and
`translate_lua_catalog.py` handle source-independent validation, batching,
provider calls, recovery, and review artifacts.

Function copy includes titles, Markdown descriptions, and inline configuration
names; categories and enum options remain shared-key references. Graph copy is
the entire package-root `strings.lua` map, with its original keys (for example
`title` and `invalid_range`), not graph-prefixed IDs. A selected function or graph
is regenerated in full; no incremental source-hash state is maintained. Shared mode is
incremental by default and selects records missing at least one requested
locale; `--all-shared` deliberately regenerates everything.

Every locale receives bounded JSON batches with the same domain brief used by
the other workflows. Exact IDs, non-empty values, and Markdown structure are
validated. Graph format strings also preserve ordered Lua formatting specifiers,
including escaped percent signs. Results are written below
`build/translation-drafts/lua/<kind>/<id>` (shared mode uses `lua/shared`) as retained
responses, a machine-readable draft, and a complete keyed `draft.lua` preview. A malformed response
also produces a readable `.failure.lua` containing every recoverable value and
clearly marked English fallbacks, so simple damage can be repaired without
another paid request. A unique one-character JSON syntax error is repaired
locally after full validation.

Interrupted suites retain raw responses and completed draft locales.
`--reuse-responses` accepts retained full-locale or individual batch responses
only after they pass current validation and match the exact original English
snapshot. Response JSON files wrap the raw provider text in a `response` field
alongside its request identity. Drafts also record the original English values.
These are artifact safety checks, not persistent incremental state. Reusing
responses then makes paid calls only for invalid
or missing batches. This is useful when retrying with a smaller batch size after
a large response was truncated, or after repairing a failure locally.

```bash
make lua-translations-function FUNCTION=duration-in-units
make lua-translations-graph GRAPH=calendar-heatmap
make lua-translations-shared

# Deliberate full regeneration of shared copy:
make lua-translations-shared TRANSLATION_ARGS=--all-shared
```

These are explicit paid operations and produce reviewable drafts. After review,
a complete 66-locale draft can be applied without another API call:

```bash
make lua-translations-apply DRAFT=build/translation-drafts/lua/graphs/calendar-heatmap/draft.json
```

Application is deliberately separate from generation. It refuses partial
locale sets, partial functions/graphs, changed English, and invalid translations.
Source adapters resolve destinations from the current repository; drafts do not
choose writable paths. Function/shared adapters replace their translation tables;
the graph adapter rewrites the whole data-only `strings.lua` map, not graph logic.
Older drafts without an English snapshot must be regenerated.

### Catalog graph strings contract

Every catalog package must contain a data-only `package/strings.lua` returning a
non-empty flat map:

```lua
return {
    title = { en = "My graph" },
    invalid_range = { en = "Enter a valid range" },
    sample_amount = { lua_format = true, en = "%s %s" },
    help = { markdown = true, en = "Choose a **data source**." },
}
```

Each non-empty key maps to a table of non-empty translations including English.
Locale codes come from the shared language manifest. Two optional boolean flags
can appear alongside the locales. Both default to false and can be combined.

- `markdown` enables Markdown structure and link checks during translation.
- `lua_format` protects the ordered placeholders used by `string.format` during
  translation and packaging. Literal percent signs in plain text need no flag.

The tools preserve enabled flags when rewriting the table. When iterating
translations with `pairs`, process only values where `type(value) == "string"`.

The descriptor title must match an entry in this map. Keep all authored UI copy
here and reference it from implementation modules; validation cannot prove that
arbitrary Lua contains no additional hard-coded UI text. The file is evaluated
without globals by tooling: put no runtime logic or dependencies in it.

`make lua-pack-graphs` and debug publishing validate structure and any existing
translations, allowing English-only development. `make lua-validate-graphs`
additionally requires every manifest locale, and is included in `validate-all`
and the production publishing target. These are catalog authoring rules, not
restrictions on third-party packages imported into the app.

After a translation review, run `make lua-validate-graphs`. Changes to an already
published package, including translations, require a version bump before packing
and signing. Translation commands never publish or sign a catalog.

## Tests

```bash
python3 -B -m unittest discover \
  -s scripts/translations/tests \
  -p 'test_*.py' -v
# Equivalent:
make translations-test
```

This test target is fully offline. It uses temporary resource trees and fake
translator responses to exercise discovery, incremental state, batching,
validation, merging, and build-breaking failure artifacts, plus the existing
Markdown validation suite. It does not call an API, translate production copy,
run the real-resource audit, or compile Android modules.
