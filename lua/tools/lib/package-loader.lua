-- An isolated module environment per package, using the same require path rules
-- as the app. Executes trusted authoring code, not a security sandbox.
local files = require("tools.lib.file-traversal")
local M = {}

function M.load(root)
	local loaded, loading = {}, {}
	local environment = setmetatable({}, { __index = _G })
	environment._G = environment
	local function chunk(path)
		if not files.file_exists(path) then return nil end
		return assert(load(files.read_file(path), "@" .. path, "t", environment))
	end
	environment.require = function(name)
		assert(type(name) == "string" and name:match("^[%w_-][%w_.-]*$")
			and not name:find("..", 1, true) and name:sub(-1) ~= ".", "Invalid module name")
		if loaded[name] ~= nil then return loaded[name] end
		assert(not loading[name], "Circular require: " .. name)
		loading[name] = true
		local base = name:match("^tng%.") and "src/" or (root .. "/")
		local path = base .. name:gsub("%.", "/")
		local load_module = chunk(path .. ".lua") or chunk(path .. "/init.lua")
		assert(load_module, "Module not found: " .. name)
		local value = load_module()
		if value == nil then value = true end
		loaded[name], loading[name] = value, nil
		return value
	end
	return assert(chunk(root .. "/main.lua"), "Missing main.lua")()
end

return M
