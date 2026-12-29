# Recording and keeping data

## Quick tracking

Match the effort to what changes between entries. If the usual value is
known, one tap should record it. For several common values, offer direct
choices before asking someone to type. Timers let people record a duration
as it happens. Tracker widgets remove the need to open the app at all.
Keep manual entry available for exceptions.

## A common contract for graphs

Each timestamped data point has one numeric value (`Double`), at most one
label and one note. This gives any graph a meaningful input from any tracker
or function. Combining sources can support richer analysis. Changing the
shape of a point would affect every consumer, so treat it as a product
decision even when the immediate change looks local to data entry.

## CSV and backups

People may automate around CSV exports. Keep existing exports readable by
those tools and continue importing older files. A format change needs a
compelling reason. Check both directions in `CSVReadWriterImplTest`.

SQLite backups let people inspect their own data with standard tools.
The internal schema can evolve even if someone queries it directly.
Preserve [restore compatibility](../engineering/database.md) through
migrations.

Database encryption is a longer-term goal. The intended trade-off is
user-held credentials with no server recovery. Losing the password could
mean losing access permanently. [App lock](app-lock.md) provides a different
protection today.
