-- ZIP creation through libarchive's bsdtar; unzip is used for existing entries.
local files = require("tools.lib.file-traversal")
local shell = require("tools.lib.shell")
local quote = shell.quote
local M = {}

--- Entries are { name = relative ZIP path, content = binary string }.
--- Stage copies so normalization never modifies source files.
--- Use DEFLATE at levels 1-9; level 0 selects STORED in bsdtar and breaks JVM streaming.
function M.create(entries, compression_level)
	compression_level = compression_level or 6
	assert(type(compression_level) == "number" and compression_level % 1 == 0
		and compression_level >= 1 and compression_level <= 9, "ZIP compression level must be an integer between 1 and 9")
	return shell.with_temp_dir(function(directory)
		table.sort(entries, function(a, b) return a.name < b.name end)
		local names = {}
		for _, entry in ipairs(entries) do
			assert(not entry.name:match("^/") and not entry.name:find("\\", 1, true), "Invalid ZIP path")
			for part in (entry.name .. "/"):gmatch("(.-)/") do
				assert(part ~= "" and part ~= "." and part ~= "..", "Invalid ZIP path")
			end
			local path = directory .. "/files/" .. entry.name
			shell.run("mkdir -p " .. quote(path:match("^(.*)/")))
			files.write_file(path, entry.content)
			shell.run("chmod 644 " .. quote(path))
			names[#names + 1] = entry.name .. "\0"
		end
		files.write_file(directory .. "/entries", table.concat(names))
		-- A normalized tar stream drops filesystem access/change times before ZIP
		-- conversion. Otherwise bsdtar includes those changing times in ZIP extras.
		-- GNU tar format supports long paths without PAX atime/ctime metadata.
		shell.run("TZ=UTC bsdtar -c --format gnutar"
			.. " --mtime '1980-01-01 00:00:00Z' --uid 0 --gid 0 --no-acls --no-xattrs --no-fflags"
			.. " -f " .. quote(directory .. "/normalized.tar") .. " -C " .. quote(directory .. "/files")
			.. " --null --no-recursion -T " .. quote(directory .. "/entries"))
		shell.run("TZ=UTC bsdtar -c --format zip --options zip:compression=deflate,zip:compression-level=" .. compression_level
			.. " -f " .. quote(directory .. "/archive.zip") .. " " .. quote("@" .. directory .. "/normalized.tar"))
		return files.read_file(directory .. "/archive.zip")
	end)
end

function M.names(path)
	local names = {}
	for name in shell.capture("unzip -Z1 " .. quote(path)):gmatch("[^\n]+") do names[name] = true end
	return names
end

function M.read(path, name)
	return shell.capture("unzip -p " .. quote(path) .. " " .. quote(name))
end

return M
