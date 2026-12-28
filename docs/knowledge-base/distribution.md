# Distribution

## Keep support voluntary and isolated

Use the explicit `foss` flavour for F-Droid and GitHub, and `playStore`
for Google Play. Both offer the same features. Play builds use
[Play Billing](engineering/play-billing.md) for developer support. Keep
external payment links and Buy Me a Coffee assets entirely out of that
artifact. The shared UI module ships in both, so even an unused shared
drawable can cross the boundary. Check the FOSS merged manifest and
dependencies for accidental Billing permission or library inclusion.

## Release boundaries

`make snapshot-release` creates a separate jj revision, so it expects a
clean working copy. Preview the version bump with
`python3 scripts/snapshot_release.py --dry-run`. Release builds clean all
modules to avoid packaging stale dependencies. Keeping native symbols avoids
local NDK stripping differences between builds.

Track uploads publish binaries and concise release notes. Listing copy and
screenshots are independent live uploads that can change the listing for
everyone regardless of track. Keep validation offline from publishing.
See the [Makefile](../../Makefile) and [build notes](engineering/builds.md).

## Release notes and announcements

Play What's New and GitHub share the English Fastlane changelog keyed by
`versionCode`. The limit is 500 characters per locale including whitespace.
`make release-notes` includes paid translation. Returned invalid text is
preserved for local repair and offline `make release-notes-validate`.
See [localisation](localization.md) before translation.

Long-form in-app announcements can also cover independently released graphs,
functions and news. Publishing one is a separate decision. Use the
[authoring skill](../../.agents/skills/author-announcement/SKILL.md) for
the applicable publication ranges. Remove `REVIEW-ONLY-COMMITS` before
translation or publication. `app/changelog-viewer` previews the production
dialog with simulated support actions.

In [the feed](../../announcements/index.json), revisions are permanent.
Use a new increasing revision for new content and retain the original for
corrections or translations. Coordinate concurrent allocations. For an app
release, `appReleaseVersion` equals `minAppVersion`. General news omits the
release field. Use `announcement-index-update` and `announcement-validate`
to preserve the frozen legacy map. Publish referenced content before the
feed, and compatible configuration before clients depend on it.

See [released client compatibility](engineering/remote-content.md) and
[Lua catalogues](engineering/lua-catalogues.md).
