# Groups and symlinks

A group is a way of organising a dashboard. A user can put the same tracker
in a daily routine and a health dashboard without maintaining two histories.
A symlink shares the component. A duplicate is an independent copy.

A component can even appear twice in one group. Each placement has its own
position. Moving or removing one link should leave other links alone.
Removing the last link deletes the component. Deleting everywhere affects
every location, so the user needs to know where else it appears.

Groups themselves can be shared. Deleting a whole branch must preserve
anything that still belongs to a surviving group. Keep ancestors visible
but disabled in the symlink picker so users can see where they are without
being able to create a cycle.

[Reminders](reminders.md) have different ownership rules.
See [placement identity](../engineering/group-membership.md).
