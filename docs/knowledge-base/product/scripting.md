# Functions and custom graphs

A Function derives a history from trackers or other functions. People can
reuse the result anywhere a data source is needed without manually recording
it again. The visual editor lets people combine catalogue operations without
writing Lua. Several outputs feeding one input merge newest first. Cycles
would make evaluation depend on itself.

Time Since Last watches upstream changes. A function whose output changes
without an input change can leave a reminder out of date. Use deterministic
functions for these schedules.

A packaged graph should feel like another built-in graph. People should be
able to discover and configure it in the app without finding a download page
or editing source. Keep manual scripts usable, including existing installed
graphs. Replacing the source is an explicit reset. Rotating the device or
refreshing the catalogue shouldn't reset work. Saved packages can receive
compatible patch fixes automatically. Changing major or minor versions
requires an explicit choice.

The long-term aim is for Lua authors to have the same freedom as native
graph developers. Lua keeps the app footprint small and lets Track & Graph
provide focused libraries. For expensive operations such as a moving
average over a large history, favour a fast Kotlin implementation that Lua
can orchestrate. A user may choose a demanding custom graph without making
everyone else's dashboard slower.

If a problematic script prevents normal startup, the launcher shortcut
**Launch Lua disabled** lets the user remove it.

See [compatibility](../engineering/lua-compatibility.md) and
[catalogue selection](../engineering/lua-catalogues.md).
