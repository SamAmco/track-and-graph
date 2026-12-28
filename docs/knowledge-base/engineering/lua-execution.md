# Lua execution and cancellation

## Reusing a runtime safely

A Lua closure belongs to one VM. Retain its `LuaVMAffinity` between calls
and reacquire a short-lived `LuaVMLock` on that VM for each interaction.
Holding a lock for the lifetime of a screen would starve other work.
Each acquisition has a distinct owner token. A released lock is unusable
even if the same VM is acquired again.

Within one call, sampling a function can recursively evaluate another
function. Pass the current lock through `DataSampler`. Acquiring a fresh
lock at every level can exhaust the pool and deadlock.

A sample that acquired its own lock owns cleanup, even before construction
returns. If creating a later input fails or is cancelled, dispose partially
built inputs and release the owned lock. Never release a borrowed lock.
Disabling Lua must block new work while still permitting release. A waiter
can already be queued on one VM even if other VMs become available.

For stalled [search batches](data-updates.md#search-sessions) and previews,
check `FunctionGraphDataSampleTest`, `LuaVMProviderTest` and
`GuardedLuaEngineWrapperTest`.

## Script isolation and retained state

Fresh script environments prevent ordinary global assignments from leaking
into subsequent calls on pooled VMs. Package-local `require` also needs an
isolated module cache so retained callbacks keep resolving their own modules.

`LuaValueAccessor` permits traversal without implying a value is detached.
A live handle can contain closures and must return to its original VM.
Raw lookup avoids executing metatable hooks during inspection, including
the API test proxies. Preserve Lua's one-based array indices at this boundary.

Use detached snapshots for persistence. Keep conversion lazy so reading
unrelated graph data doesn't decode configuration or copy a live UI tree.
See [UI state](lua-ui.md) for the type and lifecycle constraints.
