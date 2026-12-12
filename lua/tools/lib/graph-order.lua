local files = require("tools.lib.file-traversal")
local loader = require("tools.lib.package-loader")
local M = {}

-- Match the client's fallback for missing, nonnumeric or non-finite priorities.
function M.priority(value)
	if type(value) == "number" and value == value and math.abs(value) < math.huge then return value end
end

function M.list(root)
	local graphs = {}
	for _, path in ipairs(files.find_packages(root)) do
		local descriptor = loader.load(path)
		assert(descriptor.purpose == "GRAPH" and type(descriptor.id) == "string", "Invalid graph descriptor: " .. path)
		graphs[#graphs + 1] = { id = descriptor.id, version = descriptor.version,
			priority = M.priority(descriptor.sort_priority) }
	end
	table.sort(graphs, function(a, b)
		local first, second = a.priority or math.huge, b.priority or math.huge
		if first ~= second then return first < second end
		if a.id ~= b.id then return a.id < b.id end
		return a.version < b.version
	end)
	return graphs
end

return M
