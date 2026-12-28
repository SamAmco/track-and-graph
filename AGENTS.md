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

NEVER create personal memory files (e.g. MEMORY.md).

Whenever work adds, removes, or changes user-visible copy or Android string
resources, ALWAYS read `docs/knowledge-base/localization.md` before making the
change. NEVER generate, apply, baseline, or manually populate non-English
translations during ordinary feature work unless the user specifically asks
for translation. A request to implement, build, test, or install a feature is
not a request to translate its copy.

Do not modify files under `docs/docs/` unless the user explicitly asks for
or authorizes changes to the docs. Feature implementation and knowledge-base
updates do not imply permission to edit it. However you should flag out of
date information if you see it.

## Knowledge base

Use `docs/knowledge-base/` to preserve knowledge that future agents would
struggle to recover from the code alone. Organise it by purpose.

- `vision.md` — product philosophy, priorities and long-term direction.
- `product/` — who a feature serves, what it should do and why.
- `engineering/` — technical constraints and surprising interactions across
  systems, including Lua.
- `distribution.md` — release and distribution decisions and constraints.

Consider relevant context on every task. Search Markdown filenames, headings
and text and read only the sections you need. Look for the vision before
making significant product or architectural decisions. Check current
behaviour against code and tests. If it conflicts with documented intent,
investigate before changing either.

### What to record

Before adding anything, ask what a future agent would likely get wrong or
what the user would have to explain again. If you can't give a specific
answer, leave it out.

Capture confirmed intent, the reasons behind lasting decisions, and subtle
constraints or interactions that could otherwise cause mistakes. Point to
relevant code or tests. Never invent rationale, infer user preferences or
turn an agent's recommendation into a standing rule.

If uncertainty about product intent would materially affect your
implementation, ask the user early.

Do not write implementation walkthroughs, task summaries, change histories
or lists of options. Omit ordinary trade-offs.

Avoid recording rejected alternatives unless genuinely useful e.g.

- It was explicitly ruled out for a specific reason that still applies.
- A future agent is likely to propose or implement it again.
- The reason is hard to discover from the code alone.

### Maintenance

Before finishing each task, check whether relevant knowledge needs updating.
Correct or delete stale information as you find it. If nothing qualifies,
leave the knowledge base unchanged.

Keep documents short and focused. Update in place, link instead of repeating,
and split, merge or move material when that makes it easier to find. Keep the
tree shallow and fix affected links. Use plain Markdown without a separate
index, required metadata or routine timestamps.

REMEMBER every addition to the knowledge base is a permanent context cost for future agents. The burden of justification is on adding information. When in doubt, leave it out.
