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
receiving a newer catalogue shouldn't reset work or upgrade a saved graph.

If a problematic script prevents normal startup, the launcher shortcut
**Launch Lua disabled** lets the user remove it.

See [compatibility](../engineering/lua-compatibility.md) and
[catalogue selection](../engineering/lua-catalogues.md).
