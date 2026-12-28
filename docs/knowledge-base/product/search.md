# Search

Group search helps people navigate. Rank fuzzy matches so weaker guesses
fall below close matches. Show one result with a choice of routes when
several paths reach it, even if only an ancestor is shared. Tapping a
placeholder should work as soon as its location is known. Loaded tracker
cards still support quick entry and timers without exposing a management menu.

History and notes filter a chronological record. Weak fuzzy matches would
be scattered among the useful results, so use case-insensitive substring
matching and preserve date order. Search what the user sees, including
formatted durations and dates. Accept both decimal separators for values.
Respect note visibility filters before matching.

Clearing a query should restore the usual list. Distinguish a query with no
matches from a genuinely empty history. Keep search and multi-select mutually
exclusive so the top bar has one owner.

See [live results](../engineering/data-updates.md) and [navigation](../engineering/navigation.md).
