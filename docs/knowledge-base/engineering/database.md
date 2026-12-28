# Room migrations and backup integrity

## Schema changes

Use the target schema's generated SQL in [Room snapshots](../../../app/data/schemas)
for table and index definitions. Kotlin entities alone can obscure exact
constraints. Check registration in `DatabaseMigrations` and migrate real rows
in instrumentation tests. A passing schema check can conceal lost data.

With foreign keys enabled, dropping a parent table can trigger cascading
deletes. `Migration60to61` temporarily saves and rebuilds the child mapping
around the Lua graph table replacement. `Migration60to61Test` checks that
both the inline script and its feature mapping survive.

For pre-placement schemas, join through tracker and function records to get
the [correct child ID](group-membership.md). For package-backed graphs
preserve both parts of the package reference. Configuration belongs to
each graph instance. See `Migration61to62Test`.

## Backup and restore

Committed data can still live in the WAL. A failed checkpoint must fail a
main-file backup. Closing Room and copying over the active file is unsafe
while workers, flows and reminder observers can still access it.

Validate a private copy with SQLite integrity checks and the real Room
migration path with destructive fallback disabled. Reject future versions
and version zero, which Room may interpret as a new database. Let Room
validate the migrated schema instead of maintaining a second table list.

`PendingDatabaseRestore` stages the flushed copy beside the live file for
atomic rename on next process start, before `TrackAndGraphDatabase` opens.
Only the marker authorises installation. It must outlive replacement until
old WAL, SHM and journal files are gone. A crash between rename and cleanup
must resume cleanup before Room opens. Keep staging files out of cloud
backup. There is no post-install rollback.
