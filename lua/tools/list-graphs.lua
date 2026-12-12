#!/usr/bin/env lua
local order = require("tools.lib.graph-order")
local shell = require("tools.lib.shell")

shell.run_with_error_handling(function()
	print("PRIORITY\tID\tVERSION")
	for _, graph in ipairs(order.list(arg[1] or "src/community/graphs")) do
		local priority = graph.priority and string.format("%.17g", graph.priority) or "last"
		print(string.format("%s\t%s\t%s", priority, graph.id, graph.version))
	end
end)
