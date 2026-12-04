-- Quoted shell commands shared by authoring, archiving and signing tools.
local M = {}

function M.quote(value)
	return "'" .. tostring(value):gsub("'", "'\\''") .. "'"
end

function M.succeeded(result)
	return result == true or result == 0 -- Lua 5.2+ and Lua 5.1 exit conventions.
end

function M.run(command, message)
	assert(M.succeeded(os.execute(command)), message or ("Command failed: " .. command))
end

function M.capture(command)
	local pipe = assert(io.popen(command, "r"))
	local output = pipe:read("*a")
	assert(M.succeeded(pipe:close()), "Command failed: " .. command)
	return output
end

-- Cleanup is restricted to the exact directory just allocated by mktemp.
function M.with_temp_dir(action)
	local directory = M.capture("mktemp -d /tmp/tng-lua-tools.XXXXXXXX"):match("^([^\n]+)\n?$")
	assert(directory and directory:match("^/tmp/tng%-lua%-tools%.[%w]+$"), "Invalid temporary directory")
	local ok, result = pcall(action, directory)
	M.run("rm -rf -- " .. M.quote(directory))
	if not ok then error(result, 0) end
	return result
end

-- Report command-line failures on stderr and exit unsuccessfully.
function M.run_with_error_handling(action)
	local ok, message = pcall(action)
	if not ok then io.stderr:write("ERROR: " .. tostring(message) .. "\n"); os.exit(1) end
end

return M
