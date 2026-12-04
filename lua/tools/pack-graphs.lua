#!/usr/bin/env lua
local shell = require("tools.lib.shell")
local catalog = require("tools.lib.graph-catalog")
shell.run_with_error_handling(function()
	catalog.pack(arg[1] or "src/community/graphs", arg[2] or "catalog/community-graphs.zip")
end)
