# Data updates and live projections

A write can pass its DAO tests while leaving a screen stale. Kotlin
delegation in `DataInteractorImpl` forwards new helper methods automatically
but doesn't add update events. Check the override at the public boundary.
When passed an update type, `performAtomicUpdate` emits it after the
transaction. Emitting it inside the operation too can trigger duplicate
calculations.

A placement change can affect both component data and display order.
Deleting an item can change membership without renumbering anything.
Reloading order only on reorder events can therefore leave missing or
obsolete entries. `RemindersScreenViewModel` reads reminders and global
positions together when reminder data changes.

## Graph invalidation

A data point can feed a graph indirectly through functions.
`DependencyAnalyser` resolves this in the data layer. Consumers can use
the resulting graph updates instead of independently recalculating every
graph on each data point event. Include known IDs so targeted consumers
can refresh one card even if other subscribers reload the whole list.

When testing `GroupViewModel`, check repeated and mixed updates. Coalesce
bursts for the same graph, calculate new and affected graphs once, drop
deleted ones and leave untouched graphs alone. Unknown changes need a full
refresh. Verify loading and completion as well as final values.
`DataInteractorImplTest` covers the producer side. The example in
`GroupViewModelTest.kt` is commented out. A test of the consumer needs
control over both the event stream and the graph calculations.

## Search sessions

[Group search](../product/search.md) snapshots structure on open. Names,
placements and paths refresh on reopening. Card data stays live. Start
listening before the first batch finishes. A refresh for an individual ID
must win over a slower initial calculation for that ID. See
`SearchResultProcessorTest` for the cache and event ordering.

If a new query arrives but its loading indicator is delayed, measure time
until the previous branch finishes cancelling. `flatMapLatest` waits for it.
Keep expensive work out of the structural walk, propagate cancellation
through graph factories and check inside long loops. A single iterator
step can hide substantial Lua work beyond the caller's cancellation checks.
