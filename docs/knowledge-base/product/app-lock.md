# App lock

App lock discourages casual access to the main UI on an unlocked device.
It leaves widgets, reminders and background work usable. The database and
SQLite backup files remain unencrypted. Android backup rules still apply.
Avoid promising that lock protects data at rest or hides notifications.

A dismissed biometric prompt should leave the same password screen ready
for use. There is no password recovery. If neither method works, recovery
depends on an existing backup after reinstalling. Uninstalling risks losing
any data since that backup.

See [app lifecycle](../engineering/navigation.md#app-lock-and-recreation).
