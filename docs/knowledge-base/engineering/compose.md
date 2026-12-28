# Compose interactions and previews

## Shared cards and search

Keep a card's primary tap, context menu and tracker actions independent.
[Search](../product/search.md) needs navigation even during loading. Once
loaded it supports tracker actions without a menu. Pass null for unavailable
actions since dummy callbacks make dead controls visible. Keep the add-data
dialog and notification permission handling above the group/search branch
so switching views doesn't dispose them.

Animate entry into search using the search mode as `AnimatedContent`'s
content key. Animating each query can replace the focused field while the
IME is editing it. Preserve a single `TextFieldState` across the top bar
and screen. Scroll-driven FAB visibility is independent of eligibility to
record. History also displays derived functions and supports multi-select.

## Feedback and previews

Use committed selection to colour a `TextChip`. Combining it with pressed
state makes the chip flash off between release and an asynchronous DataStore
update. Check `lua/src/tng/commonui.lua` when changing shared controls.
Some are mirrored in Lua so packaged graphs look native.

Keep UI content independently previewable. Prefer existing `app/ui`
components, spacing tokens and intrinsic size to fixed heights. Compose
previews skip the ThreeTenABP app initialiser. Use a fixed offset and clock
in fixtures. For flavour-specific previews use the concrete flavour's debug
source set so Studio resolves its dependencies. See [screenshots](builds.md).
