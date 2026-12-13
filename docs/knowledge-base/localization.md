# Localisation and translation

## Ordinary feature work

Change English only. Translation requires an explicit request. Generating
translations costs money and premature runs repeat work as the wording
changes. Leave missing or stale translations for that separate step.
`make translations-audit` is read-only. Don't generate, baseline, apply
failure files or manually populate locales to make a feature audit pass.

Use the owning module and source set's unqualified `values/strings.xml`.
The tooling discovers `app/*/src/*/res/values/strings.xml`, including flavour
resources. Never promote translated-only keys to English. Review target-only
keys and overrides of non-translatable strings before removing them.
Developer-only resources, including all `changelog-viewer` copy, require
`translatable="false"`. Production strings used by the viewer still belong
to shared UI and retain their normal translation status.

Android generates the locale configuration from resources and the English
source locale in `resources.properties`. A hand-written configuration would
compete with it. The drawer delegates to per-app language settings on
Android 13 and later. Its absence on older devices is deliberate.

## Explicit translation work

See the [translation tooling](../../scripts/translations/README.md) for
commands and targeted runs.
[The language manifest](../../configuration/translation-languages.tsv)
maps canonical locales to exact Play locales for both Python and Lua.
Use the [domain brief](../../scripts/translations/domain_brief.md) for shared
terminology. Check existing UI translations for feature names. Structural
validation cannot establish meaning, especially for privacy, backups,
voluntary support and script consistency.

### Android resources

`make translations-generate` defaults to all targets. The
[resource tool](../../scripts/translations/translate_app_resources.py)
tracks English source hashes per locale, source set and resource. A target
edit alone doesn't trigger regeneration. A changed English value or missing
state does, even for a human translation. Baseline only when deliberately
adopting reviewed existing translations.

Rejected batches leave `translation_failure_*.xml` intentionally unbuildable.
Retain the source identity and diagnostic metadata. Review marked English
fallbacks and any raw response, repair locally and use
`translations-apply-failure` to validate, merge and update state together.
Preserve formatting arguments, escaping, markup and array order. Plural
quantities may differ by locale. Check resource compilation as well as the
strict `translations-validate` release check and offline `translations-test`.

### Other content

- Play listing copy and Frameit captions have no incremental state. A run
  regenerates selected targets. Review retained provider responses before
  paying for retries. English captions live under `fastlane/frameit/`.
- [Release notes and in-app announcements](distribution.md#release-notes-and-announcements)
  have separate outputs. Use the [announcement translation skill](../../.agents/skills/translate-announcements/SKILL.md)
  only on explicit request. Invalid returned Markdown may already be on disk.
- [Lua catalogue translation](engineering/lua-catalogues.md#localisation)
  produces drafts for functions, graphs and shared copy. Applying a draft
  is a separate offline step. Missing locales during release validation
  don't authorise translation.
