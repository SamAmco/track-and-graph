local files = require("tools.lib.file-traversal")
local loader = require("tools.lib.package-loader")
local validation = require("tools.lib.validation")
local semver = require("tools.lib.semver")
local api_specs = require("tools.lib.api-specs")
local json = require("tools.lib.json")
local zip = require("tools.lib.zip")
local shell = require("tools.lib.shell")
local graph_strings = require("tools.lib.graph-strings")
local M = {}

-- Structural package rules apply to every catalog build; complete copy is a release gate.
function M.validate_package(path, complete)
	local descriptor = loader.load(path)
	local ok, errors = validation.validate_catalog_metadata(descriptor, path)
	assert(ok, table.concat(errors, "\n"))
	assert(descriptor.purpose == "GRAPH", "Package purpose must be GRAPH: " .. path)
	assert(descriptor.id:match("^[a-z0-9]+[a-z0-9-]*$") and not descriptor.id:find("--", 1, true)
		and descriptor.id:sub(-1) ~= "-", "Graph id must be descriptive kebab-case: " .. path)
	local max_level = assert(api_specs.get_max_level())
	local major = semver.parse(descriptor.version).major
	assert(major >= 1 and major <= max_level, "Graph version major must be between 1 and API level " .. max_level)
	graph_strings.validate(path, complete, descriptor.title)
	return descriptor
end

function M.package_archive(root)
	assert(shell.capture("find " .. shell.quote(root) .. " -type l -print -quit") == "",
		"Package symlinks are not supported: " .. root)
	local entries, expanded = {}, 0
	for _, path in ipairs(files.find_files(root)) do
		local content = files.read_file(path)
		-- Lua source must be UTF-8, matching the client accessor.
		if path:match("%.lua$") then assert(utf8.len(content), "Lua source is not UTF-8: " .. path) end
		expanded = expanded + #content
		entries[#entries + 1] = { name = path:sub(#root + 2), content = content }
	end
	assert(#entries <= 256 and expanded <= 8 * 1024 * 1024, "Package exceeds client entry/expanded-size limits")
	local archive = zip.create(entries)
	assert(#archive <= 5 * 1024 * 1024, "Package exceeds client compressed-size limit")
	return archive
end

function M.pack(root, output)
	local packages = files.find_packages(root)
	assert(#packages > 0, "No graph packages found in " .. root)
	local graphs, entries, identities = {}, {}, {}
	local previous = files.file_exists(output) and zip.names(output) or {}
	for _, path in ipairs(packages) do
		-- Validate/archive before executing the descriptor, including symlink checks.
		local content = M.package_archive(path)
		local descriptor = M.validate_package(path, false)
		local name = descriptor.id .. "-" .. descriptor.version .. ".zip"
		assert(not identities[name], "Duplicate graph identity: " .. name)
		identities[name] = true
		if previous[name] then
			assert(zip.read(output, name) == content, name .. " changed without a version bump")
		end
		graphs[#graphs + 1] = {
			id = descriptor.id, version = descriptor.version,
			deprecated = descriptor.deprecated and math.floor(descriptor.deprecated), archive = name,
		}
		entries[#entries + 1] = { name = name, content = content }
	end
	table.sort(graphs, function(a, b)
		if a.id == b.id then return a.version < b.version end
		return a.id < b.id
	end)
	entries[#entries + 1] = { name = "catalog.json", content = json.encode({ graphs = graphs }) .. "\n" }
	-- Fast DEFLATE keeps the already-compressed packages cheap to wrap while retaining
	-- stream compatibility: bsdtar's STORED entries use unsupported data descriptors.
	files.write_atomic(output, zip.create(entries, 1))
	print("Packed " .. #graphs .. " graph(s): " .. output)
end

return M
