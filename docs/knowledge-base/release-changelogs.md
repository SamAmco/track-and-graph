---
title: Release notes and in-app announcements
description: Separate workflows for concise Play Store/GitHub release notes and long localized in-app Markdown changelogs.
topics:
  - Snapshot releases: guarded make target increments snapshots or interactively starts a major, minor, or patch snapshot in a dedicated jj revision
  - Concise release notes: translated Fastlane changelogs shared by Google Play and GitHub releases
  - make release-notes: Markdown editor buffer with excluded jj commit reference, then paid parallel translation
  - make release-notes-validate: offline completeness, structure, and 500-character validation
  - Unified announcement feed: permanent numeric revisions, minimum app versions, localized Markdown, legacy version index compatibility
  - Startup snapshot and seen-revision migration: preserve unseen releases; baseline fresh installs only after a valid index fetch
  - Changelog viewer app: paste markdown and preview the shared dialog plus FOSS and mock Play support flows
  - Runtime locale selection: BCP 47 language-and-script match, one Markdown download per release, English fallback
  - In-app changelog translation: full Markdown per locale, domain brief, deterministic validation, explicit invocation only
  - In-app changelog authoring: commit-range review, user-facing filtering, review-only inventory, deterministic index update
keywords: [changelog, release, release-notes, snapshot, snapshot-release, jj, changelog-viewer, markdown, preview, dialog, fastlane, play-store, localization, translation, domain-brief, 500-char, index.json, versionCode, versionName]
---

# Release Notes and In-App Announcements

## Snapshot Releases

`make snapshot-release` creates the next snapshot revision. It increments both
the Android `versionCode` and the numeric suffix in a version such as
`10.5.0-SNAPSHOT11`, then commits the isolated Gradle change with a message such
as `Snapshot release 10.5.0-SNAPSHOT12` using `jj`.

The target intentionally refuses to run when the current working copy contains
changes, preventing unrelated work from being included in the snapshot
revision. When the current `versionName` is a stable semantic version, the
target asks whether the next release is major, minor, or patch, applies that
semantic-version bump, and starts it at `-SNAPSHOT1`. For example, selecting
minor after `10.4.0` produces `10.5.0-SNAPSHOT1`. An existing numbered snapshot
is incremented without prompting. Use `python3 scripts/snapshot_release.py
--dry-run` to preview the next values without changing the working copy, or
pass `--release-type major|minor|patch` to make the initial choice
non-interactively.

## Two independent outputs

There are two deliberately independent kinds of release copy:

- **Release notes** are concise Markdown-subset/plain text in
  `fastlane/metadata/android/{Play locale}/changelogs/{versionCode}.txt`.
  Google Play displays each localized file in What's New; GitHub releases use
  the same English file. Every locale has a strict 500-character limit.
- **In-app announcements** are long-form Markdown in
  `announcements/{directory}/{locale}.md`, referenced by revision through
  `announcements/index.json`. One feed covers app releases, independently
  distributed graphs/functions, and future news. Entries can contain images,
  headings, and detailed explanations.

Never have the concise release-note workflow write to `announcements/` or update
its index. Publishing an in-app announcement is a separate decision.

## Concise release-note workflow

Run `make release-notes` after setting the release version. It invokes
`scripts/translations/prepare_release_notes.py create`, which:

- Reads `versionCode` and `versionName` from the app Gradle configuration.
- Uses `jj` to find the highest semantic release tag and list commits since it.
- Opens a temporary Markdown file. Only text between explicit release-note
  markers is published; commented commits below the end marker are reference.
- Writes the English note to its Fastlane path.
- Sends the complete note and shared domain brief once per non-English locale,
  concurrently, through the standard provider adapter.
- Writes every returned translation to its exact Play-locale Fastlane path,
  even when it fails structure or length validation.
- Prints a JSON summary containing paths, character counts, validation issues,
  provider failures, and usage.

The translation prompt explicitly requires at most 500 Unicode characters,
including spaces and line breaks, while preserving all release-note items. The
validator checks the actual Python character count and Markdown structure. A
failure makes the command exit non-zero but never discards returned copy.

Repair flagged `.txt` files directly without another paid request, then run
`make release-notes-validate`. This offline command requires every locale in
`configuration/translation-languages.tsv`, rechecks Markdown structure against
English, and reports missing or over-limit files with their exact paths and
character counts. Iterate until it succeeds before describing the suite as
complete. The release runbook contains both steps.

GitHub release creation always passes the concise English Fastlane file to
`gh release create --notes-file`; it never reads or falls back to an in-app
changelog.

## Previewing In-App Markdown

Use the `changelog-viewer` Android module to preview in-app changelog Markdown before publishing it. The viewer lets you paste or clear markdown text and opens the same shared changelog dialog content used by the production app. Its support footer displays both distribution variants together: the Buy Me a Coffee action opens the shared thank-you state directly, while the Play action exercises the animated mock price-options flow, back navigation, and simulated purchase result. It does not open an external support link or include the Billing SDK.

The footer layout, localized support copy, support assets, thank-you content, dialog UI, and price-options body live in the shared UI module. Each production flavor supplies only its own support action; the viewer supplies both actions to the same footer component. Only the viewer's Play product data and purchase result are fake.

## Copy Editing and Translation

When iterating on in-app changelog copy, treat the English Markdown as the source text. Finalize wording there before translating the target locale files; this avoids repeating copy edits across the full suite. Locale files may exist as placeholders before translation.

When translating, check string resources for official UI terms before choosing feature names or labels. This matters for both old features and newly released UI, not only for terms called out in this document.

### English authoring workflow

The `.agents/skills/author-announcement` skill drafts English announcements for
app releases, graphs/functions, and other news. Repository-change announcements
always review every commit in the applicable publication range before filtering
public copy. App releases start after the release covered by the previous
app-release announcement and end at the target release commit, or explicitly at
the working-copy parent when drafting before release. Catalog announcements
review the previously published production catalog through the announced catalog,
including source definitions and shared dependencies. Combined announcements
review each applicable range; unrelated intervening announcements never reset
the baseline. Notices unrelated to repository changes can use supporting sources
without a commit range.

Every repository-change draft ends with an unfiltered inventory marked
`REVIEW-ONLY-COMMITS`, including endpoint IDs/publications and every reviewed
commit ID and full first-line description. The inventory includes commits omitted
from public copy. That section is private and must be removed before translation
or publication; index validation rejects it.

### API translation workflow

The explicitly invoked `.agents/skills/translate-announcements` workflow
uses `scripts/translations/translate_announcements.py`. It sends the
complete English Markdown and `domain_brief.md` in one request per locale
through a swappable provider adapter. Locales run concurrently. Deterministic
validation protects URLs, link targets, code, identifiers, and Markdown
structure. Returned results are always written and the final JSON summary lists
invalid locales and checks. By default, each result is written directly beside
the English source in `announcements/<directory>/`, including invalid output. The
default is one paid request per locale; repair small structural failures in
place and rerun `markdown_validation.py` before considering an API retry.

`scripts/translations/languages.py` is the shared source of truth for translation
targets. It contains 66 non-English, non-RTL written-language targets from
Google Play's supported localization list. Regional variants are collapsed when
they share a script, avoiding duplicate translation requests. Chinese remains
split into Simplified (`zh-Hans`) and Traditional (`zh-Hant`) because the scripts
are distinct. With no
`--target` arguments the script uses the full list. Explicit targets select a
smaller test or retry set. Function translation should reuse this list and the
provider adapters, but have its own source and output wrapper.

The domain brief preserves stable core terminology and may grow to an
8,000-character safety ceiling. If review exposes a domain misunderstanding,
refine the brief and rerun only affected locales once. Live calls require an
explicit user request. They write directly to the version directory so there is
no separate copy/finalization step.

The complex Markdown fixture is intentionally harsher than normal in-app
changelogs. A 2026-09-18 full GPT-5.6 Luna run produced structurally valid output for
61 of 65 languages after bounded retries. The four rejected locales repeatedly
dropped one bold span; valid lower-resource outputs also showed occasional
untranslated terminology or mixed-script text. All four structural failures
were repaired locally by restoring the missing emphasis, then passed validation
without another API call. Keep deterministic validation and manually spot-check
meaning and script consistency before publishing.

When translating in-app changelogs, check string resources for official translations of feature names (e.g. "Symlink" is "Enlace simbólico" in Spanish, "Lien symbolique" in French, but stays "Symlink" in German).

## Unified announcement index

`announcements/index.json` retains frozen compatibility data alongside the unified feed:

- `changelogs` is the frozen legacy version-name-to-locale-path map. No authoring
  tool adds or updates its entries. Retain it and its
  referenced files for released clients. Old production apps ignore unknown
  top-level JSON fields; old strict debug builds reject the additional field.
- `announcements` is the only feed read by new clients. Its keys are permanent,
  increasing positive signed 64-bit integer revisions, represented as JSON
  object keys. Each entry has `minAppVersion`, `locales` (locale-to-Markdown
  paths), and optional `appReleaseVersion`. App-release entries require their
  release version to equal their minimum app version. New release announcements
  have no entry in the frozen legacy map.
  General entries have no release version and display their Markdown heading
  without a synthetic version/revision heading.

The initial historical migration assigns revisions oldest-release-first and
references existing version directories without moving or duplicating Markdown.
Future general announcements can use descriptive or nested directories; paths
are relative to the configured announcement root (`changelogs-root` on the wire). Revisions order the feed, not
app versions or directory names. Correcting text or adding translations keeps
an entry's revision; a meaningful new announcement receives a new revision.
Never renumber or reuse published revisions.

### Deterministic authoring and validation

`make announcement-index-update REVISION=<number> DIRECTORY=<relative-directory>
MIN_APP_VERSION=<version>` is the only index authoring command. For app-release
notes, add `APP_RELEASE_VERSION=<version>` with the same minimum version.
The command discovers locale Markdown files and updates only `announcements`.
It never updates the frozen legacy map. There is no version-keyed updater or
migration command.

New revisions must exceed the existing maximum. Refreshing copy/translations
preserves the existing revision and release metadata. The updater rejects
changes to version constraints or attempts to convert a general announcement
into a release announcement. Coordinate revision allocation during concurrent
publishing.

`make announcement-validate` checks the schema, numeric revision ordering,
manifest locale ordering, minimum/release metadata, duplicate release entries,
safe relative Markdown paths, missing or unindexed files, English availability,
and review-only markers. Both top-level objects are retained for client
compatibility, but all active content validation and authoring use the unified
feed. Validation is part of `make validate-all`.

### Runtime and migration

The singleton `ReleaseNotesRepositoryImpl` loads one snapshot per app process,
with ETag validation for the index and selected locale files. Recreated view
models reuse that snapshot; there is no foreground timer or background polling.
Cache identities include the source URL so reorganized paths cannot reuse
another file's ETag. Only a successfully parsed and validated index replaces
its cache. Network failure can reuse cached content. A failed individual
Markdown download leaves that revision unseen and does not suppress other
announcements. Failed checks retry on the next process startup.

The repository selects the best locale using the app's preference order and
BCP 47 language-and-script matching, with English fallback. It downloads one
Markdown file per eligible unseen entry and sorts by revision descending.

Metadata stays in `release-notes/metadata`, retaining the old `last_seen` key
for migration and adding `announcements_initialized` and `seen_revisions`.
On first successful feed loading:

- An existing `last_seen` app version acknowledges only release entries at or
  below that version. Unseen releases and general announcements remain eligible.
- Without an old version, the app baselines currently compatible entries to
  avoid showing historical news on a fresh installation. Future incompatible
  announcements remain unseen.
- No migration or baseline is written until a valid feed is available.

The dialog passes its displayed revision IDs when acknowledging notes. The
repository persists only IDs that were successfully loaded in its snapshot.
Seen state is a set, not a high-water mark: seeing a later compatible revision
must not consume an earlier incompatible one. The optional release version is
used for migration and headings; eligibility always uses `minAppVersion`.
No special graph/function categories, catalog coupling, timestamps, expiry,
or push notifications are needed for this feed.

Publish referenced catalogs/content first, then the feed, and publish the
extended index before shipping the new app.
