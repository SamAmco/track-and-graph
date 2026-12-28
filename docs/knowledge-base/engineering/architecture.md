# Architectural boundaries

Keep a future Kotlin Multiplatform move possible. Isolate Android services
behind small interfaces so scheduling and data logic can run in Kotlin
tests. See `PlatformScheduler`. Feature packages in `app/app` are potential
module boundaries. Circular imports make that split harder. A reusable
control in `app/ui` should work without an app ViewModel, `DataInteractor`
or data DTOs.

Focused DAO interfaces let `app/data/src/testFixtures` supply small fakes.
Prefer these and check with the user before introducing new mocking
frameworks. Match real primary keys in fakes. Keying data points by timestamp
alone loses simultaneous entries from different features.

A guard should stop a write that would corrupt data. An already malformed
row needn't crash the app if it can safely be skipped or unambiguously
repaired. Keep dispatcher switches outside Room transactions and check
nested helpers for hidden context changes. A transaction depends on its
coroutine context. See [update events](data-updates.md) for effects outside it.

For one-shot UI actions that may fire before composition starts collecting,
a channel can queue an event for a single consumer. A shared flow without
replay loses it when there are no subscribers.
