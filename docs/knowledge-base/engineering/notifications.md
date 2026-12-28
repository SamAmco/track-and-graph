# Reminder alarms and notifications

## Deletion can race cancellation

A child group can survive recursive deletion through another parent.
Cancelling alarms for every reminder encountered in a preliminary traversal
would silence surviving reminders. Use the committed deletion result
(`deletedReminderIds` in `GroupViewModel`). `ReminderInteractor` can reconstruct
the AlarmManager and WorkManager identity after the row is gone. Keep
[data updates](data-updates.md) targeted to each deleted reminder.

Disabling a reminder also needs to cancel any existing alarm. Merely
returning no future schedule leaves the previous platform request alive.
Older serialised parameters lack `enabled` and must default to enabled.
New optional fields need compatible defaults even when no Room schema
changes. Debug parsing is stricter about unknown keys than production.

## Notification taps after moves

Carry the reminder ID across scheduling and delivery. Moving can replace its
group placement. Give each reminder a distinct PendingIntent request code
because extras alone cannot distinguish them.

A tap starts at root. Resolve the current placement in display order at
launch (`MainActivityViewModel`). The first route suffices because all
routes lead to the same owning group. Deleted, unreachable and global-only
reminders fall back to normal launch. Hold the request through unlock or
first-run UI until navigation can consume it. Clear the intent extra to
avoid repeating it after recreation.

See [schedule semantics](../product/reminders.md).
