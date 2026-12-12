# Track & Graph

Android app for personal data tracking and custom graph visualization.

## Rules

NEVER create, modify, rename, or delete files under `runbooks/`.
Runbooks belong to the user and must remain in their own words. The user learns
the tooling first, then writes their own runbooks as personal reference; authoring
them is part of that learning process. Implementing tooling, changing commands,
or updating documentation does not authorize runbook changes, even to fix stale
instructions or links. Explain workflows in chat and maintain technical details
in `docs/knowledge-base/` instead.

NEVER create personal memory files (e.g. MEMORY.md). If something is worth remembering, update the knowledge base instead.

Always consider consulting the knowledge-base for any given question or request. 

Whenever work adds, removes, or changes user-visible copy or Android string
resources, ALWAYS read `docs/knowledge-base/localization.md` before making the
change. NEVER generate, apply, baseline, or manually populate non-English
translations during ordinary feature work unless the user specifically asks
for translation. A request to implement, build, test, or install a feature is
not a request to translate its copy.

Do not modify files under `docs/docs/lua/developer-guide/` unless the user
explicitly asks for or authorizes changes to the Lua developer guide. Feature
implementation and knowledge-base updates do not imply permission to edit it.

All technical documentation is in `docs/knowledge-base/`. The correct workflow is:

### Step 1 — Grep the index for relevant keywords
```
Grep: <keywords from your task> in docs/knowledge-base/index.yaml
```
Each entry in the index looks like this:
```yaml
  - file: helper-classes.md
    title: DataInteractor and Helper pattern
    description: DataInteractor public interface, DataInteractorImpl delegation...
    keywords: [DataInteractor, helper, DAO, TrackerHelper, delete, symlink, withTransaction]
```
Grep matches against any field. The `file` value is what you pass to Read. Match against your task domain (e.g. "tracker", "migration", "reminder", "lua", "display_index").

### Step 2 — Read only the matched files
Open the files that matched. Each file has front-matter at the top (title, description, topics) so you can confirm relevance before reading the full content.
