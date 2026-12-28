# Remote configuration and released clients

[Remote configuration](../../../configuration/remote-configuration.json)
is shared with older clients. Removing a button doesn't retire its wire
key. Keep required fields, mark deprecation and affected clients in the
[schema](../../../configuration/remote-configuration.schema.json), and
check `RemoteConfigurationData` and `RemoteConfigurationFixtures` together.
Only browser destinations need `UrlNavigator` mappings. The in-app
description dialog serves a different purpose.

Production reads configuration from master. Publish new keys and targets
before a release relies on them. Check unpublished destinations locally.
An existing process may retain a previous configuration. Keep separate
legacy and package-aware Lua guide URLs so old clients see instructions
they can use.

## Announcement compatibility

The wire key `changelogs-root` points to `announcements/`. Clients append
`/index.json` and resolve Markdown relative to that root. Keep the frozen
`changelogs` map and its files for older releases. Historical strict debug
builds can reject unknown fields even when production tolerates them.

`ReleaseNotesRepositoryTest` covers why seen state is a set of revisions.
A user may read a newer announcement before their app qualifies for an
earlier one. Acknowledge only displayed, successfully loaded entries.
Eligibility uses `minAppVersion`. On the first valid feed, fresh installs
baseline currently compatible entries. Migrating `last_seen` acknowledges
only app releases through that version, leaving general news eligible.

The process shares one startup snapshot. Key ETags by URL so path changes
cannot reuse another file's cache. Only validated indexes replace the
cache. Prefer the app's language and script with English fallback. A failed
file stays unseen without hiding other entries. Test retry on a fresh
process, since recreating the screen reuses the snapshot.

See [authoring and publication](../distribution.md#release-notes-and-announcements).
