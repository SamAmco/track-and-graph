# Group membership and ordering

## Which identity matters?

- Data points and function inputs refer to a feature. Trackers and functions
  have separate primary keys. Confusing them can silently associate a group
  with a different component when IDs happen to coincide.
- A component in `group_items_table` is identified by type and `child_id`
  (the type-specific primary key). Numeric IDs overlap across tables.
- For drag, move, delete, scroll and list keys, use `groupItemId`. Even
  group + type + child ID can match multiple rows. Migration 59→60 removed
  that uniqueness constraint deliberately.

A placement has an order within its parent. Putting a single parent or index
on a component DTO would lose the other locations. During drag the local
order should win until the persisted projection catches up, or the grid
will briefly jump back on release.

## Shared descendants

The group hierarchy is a directed acyclic graph. A recursive delete must
account for parents outside the deletion set before removing a descendant.
See `GroupHelperImplTest` and the [group behaviour](../product/groups.md).

A reminder's required null-group row is its global position. It doesn't
count as a surviving parent during group deletion. The optional group row
also doesn't make a reminder eligible for symlinks. Enforce that even for
callers that bypass the picker. See `ReminderHelperImplTest` and
[notification cancellation](notifications.md).

## Paths

Feature selectors can collapse equivalent paths. The symlinks dialog needs
all distinct locations, including graphs and reminders. See `FeaturePathProvider`
and `ComponentPathProvider`. Identical displayed paths may collapse even when
the underlying rows must remain separately addressable for [navigation](navigation.md).
