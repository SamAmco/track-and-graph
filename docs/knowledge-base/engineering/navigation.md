# Navigation, deep links and app lifecycle

## Relative paths

A shared group has no canonical route from root. Preserve the user's route
into the current group and append only the descent below it. Choosing a
single parent in the DAO loses a real choice for [search](../product/search.md).
When enumerating paths (`walkPaths`), mark groups visited only for the
current descent. A global visited set hides valid routes through other parents.

Opening a group descends into it. Opening another component scrolls to its
placement in the destination. A [notification](notifications.md) starts a
fresh task, which is why a root-relative path works there.

Search replaces content in place. Hide it before navigating or Back will
restore the search. Let `ScrollToGroupItemEffect` wait for both the data and
the measured grid. Animation needs a composition frame clock. Remember
consumption across recreation because the serialised navigation key still
contains the scroll target.

## Navigation 3 root

Two Back callbacks can arrive before recomposition. Check the stack at the
point of mutation (`popLastIfNotRoot`). Replace the last entry in place.
Even a transient empty stack can crash a mounted `NavDisplay`. A
[dialog](dialogs.md) may clear its stack for teardown only if the empty
stack won't be displayed.

## App lock and recreation

[App lock](../product/app-lock.md) belongs at the activity boundary. Once
initialised, keep the navigation host composed under the unlock overlay so
relocking doesn't dispose its entries. Unlock state dies with the process.
Keep device-lock detection active while the activity is stopped so device
lock overrides the ordinary background timeout. Protect the activity window
with `FLAG_SECURE` throughout lock enablement to cover recents snapshots.

See `MainActivity`, `AppLockGate` and `AppLockSession`. Persist the salted
verifier with its algorithm and work factor so old credentials remain usable
if defaults change. It has no role in database encryption.
