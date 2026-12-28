# Dialog state and layout

## Ownership

A conditional Compose dialog inherits the screen's ViewModel store.
Closing it can leave a half-filled form for the next opening. For a single
form use `rememberViewModelStoreOwner` at the visible dialog boundary.
Clearing a manually remembered store on disposal also loses state on rotation.

For a multi-screen dialog keep the Navigation 3 entry decorators alive to
observe real pops. Scope nested forms to their entries. Pop on close so
reopening starts fresh, and guard the [empty stack](navigation.md#navigation-3-root).
Back within the workflow and closing the whole workflow are distinct.
Wait for terminal writes before popping or clearing the ViewModel can
cancel persistence.

Retained entries can capture initial arguments. Pass observable state
through the entry provider and read it inside the destination. Otherwise
the Time Since Last tile can stay hidden after `hasAnyFeatures` completes.
For add-data-point suggestions, an initial empty list is inconclusive.
Wait for sampling to finish on the current page before requesting keyboard
focus to avoid a flash or focus triggered by another page.

## Sizing

Prefer `CustomContinueCancelDialog` for ordinary actions. It confines
scrolling to the middle and accounts for the text buttons' own bottom space.
For custom footers use `halfDialogInputSpacing` below the actions. Let
content wrap until constrained and keep actions reachable with the keyboard up.

The host owns `DialogWidth` so switching destinations doesn't resize the
window. Use expanded width for substantial forms and pickers. Reuse the
content inside the host instead of nesting windows. Preview the body in a
bounded surface because a separate modal window can leave previews blank.
