---
name: author-announcement
description: Draft a user-facing English Track & Graph in-app announcement for an app release, new graphs or functions, or other news. Do not use for concise Play Store or GitHub release notes.
---

# Author an Announcement

Create English Markdown for review. Translation is a separate, explicitly
requested workflow; do not make paid API calls while authoring.

## Establish the scope

- Read `docs/knowledge-base/release-changelogs.md`, `announcements/index.json`'s
  `announcements` object, and a relevant previous English announcement.
- Establish the content being announced and minimum app version that supports
  it. New announcements take a revision above the current maximum; preserve an
  existing revision when editing copy. Coordinate allocation when publishing
  concurrently. Use a descriptive URI-safe directory, or a version directory
  for an app release. Existing paths need not be moved.

## Establish and review the commit ranges

Announcements describing app, graph, function, or other repository changes
always require commit-range review. Use `jj`, never Git. Only notices unrelated
to repository changes, such as an upcoming service shutdown, can omit it;
identify their supporting sources instead.

Choose the baseline for the publication being announced, not simply the most
recent announcement in the feed:

- **App release:** Determine the target stable version from the user's request
  or app `versionName`. Find the previous app-release announcement using
  `appReleaseVersion`, and resolve its release tag to a commit. Review every
  commit after that release through the target release commit, inclusive of the
  target. If the target release does not exist yet, use the current working-copy
  parent and explicitly report that provisional endpoint.
- **Graphs or functions:** Identify the previously published production catalog
  and the catalog version being announced, and resolve both to commits. Review
  every commit after the former through the latter. Inspect relevant source
  definitions and shared dependencies as well as generated catalog changes;
  a generated catalog diff alone is insufficient.
- **Multiple publications:** Review each applicable range, such as separate
  graph and function catalog ranges. An intervening function announcement must
  not shorten the app-release range, or vice versa.

Verify and record the endpoint commit IDs and the tags/publications that establish
those endpoints. If there is no prior publication, identify the first commit
introducing the announced content as the inclusive starting point. If an endpoint
cannot be established, report the uncertainty rather than silently substituting
an unrelated announcement or claiming complete coverage.

Inspect every commit in each range before filtering the public copy. Read diffs
where needed to understand user-visible effects. Reviewing a commit does not
require announcing it: app-release copy describes changes shipped in the app,
and catalog copy describes independently distributed content. Do not infer
benefits unsupported by the changes. Publish referenced content before its
announcement.

## Write and review

- Write `announcements/<directory>/en.md`. Put the heading in the Markdown; general
  announcements have no synthetic app-version heading. Release announcements
  additionally display their `appReleaseVersion` in the dialog.
- Describe what users can now do, with established UI terminology. Follow a
  relevant prior announcement's broad tone without copying its claims.
- For app releases, fold fixes to newly introduced features into their final
  description. Announce bug fixes separately only when they affect previously
  released behavior. Describe independently distributed graph/function content
  accurately rather than implying it ships in the app binary.
- Every draft describing repository changes must append a complete, unfiltered
  inventory under the marker below. State each range's endpoint commit IDs,
  baseline publication/tag, target publication/tag (or provisional endpoint),
  and whether its starting commit is excluded or included. List every reviewed
  commit with its commit ID and full first-line description, including commits
  omitted from the public prose. For overlapping ranges, listing a commit once
  is sufficient if its range membership is clear. Do not omit the inventory
  merely because no public-facing changes were found in part of a range.

```markdown
<!-- REVIEW-ONLY-COMMITS: remove before translation/publishing -->
```

The inventory is private review material and must be removed after review.
`make announcement-validate` deliberately fails while the marker remains.

## Update the index and hand off

Run the same command for every announcement:

```bash
make announcement-index-update REVISION=<revision> DIRECTORY=<directory> MIN_APP_VERSION=<version>
```

For an app-release announcement, add `APP_RELEASE_VERSION=<release-version>`;
its minimum version must match. This updates only `announcements`, never the
frozen legacy `changelogs` map. Locale maps are discovered from Markdown files;
do not populate them manually.

Report the draft path, revision, minimum version, optional release version,
reviewed sources/commit range, and outstanding review-only material. Once the
English copy is approved, `$translate-announcements` can be requested separately.
