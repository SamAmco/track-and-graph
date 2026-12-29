local helpers = require("src.tng.test.test_helpers")
local files = require("tools.lib.file-traversal")
local shell = require("tools.lib.shell")
local catalog = require("tools.lib.graph-catalog")
local loader = require("tools.lib.package-loader")
local zip = require("tools.lib.zip")
local json = require("tools.lib.json")
local publishing = require("tools.lib.catalog-publishing")
local signing = require("tools.lib.signing")
local order = require("tools.lib.graph-order")
local graph_strings = require("tools.lib.graph-strings")
local languages = require("tools.lib.languages")
local quote = shell.quote

local function write(path, value)
	shell.run("mkdir -p " .. quote(path:match("^(.*)/")))
	files.write_file(path, value)
end

local function graph(root, directory, id, version, extra)
	local package = root .. "/" .. directory .. "/package"
	write(package .. "/strings.lua", 'return {title={en="Fixture graph"}}')
	write(package .. "/main.lua", string.format('return {title=require("strings").title,purpose="GRAPH",id=%q,version=%q%s}',
		id or "test-graph", version or "5.0.0", extra or ""))
	return package
end

local function rejects(pattern, action)
	local ok, message = pcall(action)
	assert(not ok, "Expected failure: " .. pattern)
	assert(tostring(message):find(pattern, 1, true), tostring(message))
end

local function test(name, action)
	helpers.test(name, function() shell.with_temp_dir(action) end)
end

test("graph listing sorts finite priorities then IDs and leaves unspecified or invalid values last", function(directory)
	graph(directory, "b", "second", nil, ",sort_priority=1.5")
	graph(directory, "a", "first", nil, ",sort_priority=-2.25")
	graph(directory, "d", "tie-z", nil, ",sort_priority=1.5")
	graph(directory, "c", "tie-a", nil, ",sort_priority=1.5")
	graph(directory, "e", "missing")
	graph(directory, "f", "invalid", nil, ',sort_priority="0"')
	graph(directory, "g", "infinite", nil, ",sort_priority=math.huge")
	graph(directory, "h", "nan", nil, ",sort_priority=0/0")
	local result = order.list(directory)
	local expected = { "first", "second", "tie-a", "tie-z", "infinite", "invalid", "missing", "nan" }
	for index, id in ipairs(expected) do assert(result[index].id == id) end
	assert(result[1].priority == -2.25 and result[2].priority == 1.5 and result[5].priority == nil)
	assert(order.priority(0) == 0 and order.priority(-math.huge) == nil)
	local output = shell.capture("lua tools/list-graphs.lua " .. quote(directory))
	assert(output:find("PRIORITY\tID\tVERSION", 1, true))
	assert(output:find("1.5\tsecond\t5.0.0", 1, true))
	assert(output:find("last\tmissing\t5.0.0", 1, true))
end)

test("nested ZIPs preserve binary assets, exclude tests and contain minimal metadata", function(directory)
	local root, output = directory .. "/graphs 'with spaces'", directory .. "/catalog.zip"
	local package = graph(root, "one", nil, nil, ',deprecated=6.0')
	local texture = string.rep("\0\1\255abc", 300000) -- More than 1 MiB per entry is supported.
	write(package .. "/assets/texture.bin", texture)
	write(root .. "/one/test/test_example.lua", "error('Do not execute or ship tests')")
	graph(root, "one/test/fixture", "not-a-real-graph")
	catalog.pack(root, output)
	assert(zip.read(output, "catalog.json") == json.encode({ graphs = {{
		id = "test-graph", version = "5.0.0", deprecated = 6, archive = "test-graph-5.0.0.zip",
	}} }) .. "\n")
	local names = zip.names(output)
	assert(names["catalog.json"] and names["test-graph-5.0.0.zip"])
	local inner = directory .. "/inner.zip"
	files.write_file(inner, zip.read(output, "test-graph-5.0.0.zip"))
	assert(zip.read(inner, "assets/texture.bin") == texture)
	assert(zip.names(inner)["main.lua"] and not zip.names(inner)["test/test_example.lua"])
	assert(shell.capture("unzip -lv " .. quote(inner)):find("Defl", 1, true))
	assert(shell.capture("unzip -lv " .. quote(output)):find("Defl", 1, true))
end)

test("real package modules resolve once, with isolated state and real tng APIs", function(directory)
	for _, id in ipairs({ "first-graph", "second-graph" }) do
		local package = graph(directory, id)
		write(package .. "/meta/init.lua", string.format('return {id=%q,version="5.0.0"}', id))
		write(package .. "/main.lua", [[
local metadata = require("meta")
assert(require("meta") == metadata)
assert(require("tng.ui").text({text="Fixture"}).type == "TEXT")
metadata.purpose = require("tng.graph").TYPE
metadata.title = require("strings").title
return metadata
]])
		assert(loader.load(package).id == id)
	end
	catalog.pack(directory, directory .. "/catalog.zip")
end)

test("ZIP compression cannot silently fall back to non-streamable STORED entries", function()
	for _, level in ipairs({ 0, -1, 10, 1.5, true, "store" }) do
		rejects("ZIP compression level", function() zip.create({}, level) end)
	end
end)

test("ZIP metadata is reproducible across time and supports long file names", function(directory)
	local entries = {{ name = string.rep("x", 120) .. "/asset.bin", content = "abc" }}
	local first = zip.create(entries)
	shell.run("sleep 1") -- Catch accidentally encoded filesystem access/change times.
	assert(first == zip.create(entries))
	local package = graph(directory, "one")
	local output = directory .. "/catalog.zip"
	catalog.pack(directory, output)
	first = files.read_file(output)
	shell.run("touch -t 200001010000 " .. quote(package .. "/main.lua"))
	shell.run("chmod 600 " .. quote(package .. "/main.lua"))
	catalog.pack(directory, output)
	assert(first == files.read_file(output))
end)

test("asset changes require a version bump and failure preserves the previous catalog", function(directory)
	local package = graph(directory, "one")
	local output = directory .. "/catalog.zip"
	catalog.pack(directory, output)
	local previous = files.read_file(output)
	write(package .. "/texture.bin", "new asset")
	rejects("version bump", function() catalog.pack(directory, output) end)
	assert(files.read_file(output) == previous)
	write(package .. "/main.lua", files.read_file(package .. "/main.lua"):gsub("5%.0%.0", "5.0.1"))
	catalog.pack(directory, output)
	assert(zip.names(output)["test-graph-5.0.1.zip"])
end)

test("duplicate identities fail while multiple versions of one ID are supported", function(directory)
	graph(directory, "one")
	local package = graph(directory, "two")
	local output = directory .. "/catalog.zip"
	rejects("Duplicate", function() catalog.pack(directory, output) end)
	write(package .. "/main.lua", files.read_file(package .. "/main.lua"):gsub("5%.0%.0", "4.0.0"))
	catalog.pack(directory, output)
	assert(zip.names(output)["test-graph-4.0.0.zip"] and zip.names(output)["test-graph-5.0.0.zip"])
end)

test("bad descriptors and missing modules fail without writing a catalog", function(directory)
	local package = graph(directory, "one")
	local output = directory .. "/catalog.zip"
	for _, source in ipairs({
		"return function() end",
		'return {purpose="FUNCTION",id="x",version="5.0.0"}',
		'return {purpose="GRAPH",id="../unsafe",version="5.0.0"}',
		'return {purpose="GRAPH",id="x",version="5.0"}',
		'return {purpose="GRAPH",id="x",version="5.0.0-01"}',
		'return {purpose="GRAPH",id="x",version="999.0.0"}',
		'return {purpose="GRAPH",id="x",version="5.0.0",deprecated="6"}',
		'return {purpose="GRAPH",id="x",version="5.0.0",deprecated=0}',
		'return require("missing")',
	}) do
		write(package .. "/main.lua", source)
		assert(not pcall(catalog.pack, directory, output), source)
		assert(not files.file_exists(output))
	end
end)

test("empty catalogs and package symlinks are rejected", function(directory)
	local output = directory .. "/catalog.zip"
	rejects("No graph packages", function() catalog.pack(directory, output) end)
	local package = graph(directory, "one")
	shell.run("ln -s " .. quote(package .. "/main.lua") .. " " .. quote(package .. "/link.lua"))
	rejects("symlinks", function() catalog.pack(directory, output) end)
end)

test("client size and entry limits are retained", function(directory)
	local package = graph(directory, "one")
	write(package .. "/asset", string.rep("x", 8 * 1024 * 1024 + 1))
	rejects("expanded-size", function() catalog.package_archive(package) end)
	local random = assert(io.open("/dev/urandom", "rb"))
	write(package .. "/asset", assert(random:read(5 * 1024 * 1024)))
	random:close()
	rejects("compressed-size", function() catalog.package_archive(package) end)
	os.remove(package .. "/asset")
	for index = 1, 256 do write(package .. "/asset-" .. index, "") end
	rejects("entry/expanded-size", function() catalog.package_archive(package) end)
end)

test("real heatmap and command-line signing wrapper work without Python", function(directory)
	local output = directory .. "/community-graphs.zip"
	catalog.pack("src/community/graphs", output)
	local descriptor = loader.load("src/community/graphs/calendar-heatmap/package")
	assert(zip.names(output)[descriptor.id .. "-" .. descriptor.version .. ".zip"])
	local keys_output = directory .. "/catalog-keys"
	shell.run("lua tools/publish-graphs-debug.lua " .. quote(output) .. " " .. quote(directory .. "/debug") .. " " .. quote(keys_output))
	assert(files.file_exists(keys_output .. "/debug-graphs.pub"))
	assert(not files.file_exists(directory .. "/debug/debug-graphs.pub"))
	local graph_key = files.read_file(keys_output .. "/debug-graphs.pub")
	local functions = directory .. "/community-functions.lua"
	write(functions, "return { functions = {} }")
	shell.run("lua tools/publish-functions-debug.lua " .. quote(functions) .. " " .. quote(directory .. "/functions-debug") .. " " .. quote(keys_output))
	assert(files.file_exists(directory .. "/functions-debug/community-functions.sig.json"))
	assert(files.read_file(keys_output .. "/debug-graphs.pub") == graph_key)
	local function_key = files.read_file(keys_output .. "/debug-functions.pub")
	local envelope = files.read_file(directory .. "/functions-debug/community-functions.sig.json")
	assert(envelope:find('"keyId":"debug-functions.pub"', 1, true))
	-- Republishing replaces this catalog's key, without changing the other catalog's key.
	shell.run("lua tools/publish-functions-debug.lua " .. quote(functions) .. " " .. quote(directory .. "/functions-debug") .. " " .. quote(keys_output))
	assert(files.read_file(keys_output .. "/debug-functions.pub") ~= function_key)
	assert(files.read_file(keys_output .. "/debug-graphs.pub") == graph_key)
end)

test("shared debug publishing signs both catalog kinds and tampering invalidates signatures", function(directory)
	for _, extension in ipairs({ "lua", "zip" }) do
		local input = directory .. "/community-test." .. extension
		write(input, "catalog bytes\0\255")
		local output = directory .. "/debug-" .. extension
		local keys_output = directory .. "/catalog-keys"
		local key_id = "debug-" .. extension .. ".pub"
		publishing.debug(input, output, keys_output, key_id)
		local envelope = files.read_file(output .. "/community-test.sig.json")
		assert(envelope:find('"algorithm":"ECDSA-P256-SHA256"', 1, true))
		write(directory .. "/base64", assert(envelope:match('"signature":"([^"]+)"')))
		write(directory .. "/raw", shell.capture("openssl base64 -d -A -in " .. quote(directory .. "/base64")))
		assert(signing.verify_signature(input, keys_output .. "/" .. key_id, directory .. "/raw"))
		write(input, "tampered")
		assert(not signing.verify_signature(input, keys_output .. "/" .. key_id, directory .. "/raw"))
	end
	assert(files.file_exists(directory .. "/catalog-keys/debug-lua.pub"))
	assert(files.file_exists(directory .. "/catalog-keys/debug-zip.pub"))
end)

test("production publisher verifies before replacing signatures and uses configured keys", function(directory)
	local input, private, public = directory .. "/catalog.zip", directory .. "/private.pem", directory .. "/public.pem"
	write(input, "test catalog")
	local function generate()
		shell.run("openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out " .. quote(private))
	end
	generate()
	shell.run("openssl pkey -in " .. quote(private) .. " -pubout -out " .. quote(public))
	write(directory .. "/key-path", private)
	publishing.production(input, directory .. "/key-path", public, "test-key")
	local before = files.read_file(directory .. "/catalog.sig.json")
	generate()
	rejects("Signature verification failed", function()
		publishing.production(input, directory .. "/key-path", public, "test-key")
	end)
	assert(before == files.read_file(directory .. "/catalog.sig.json"))
end)

test("debug publishing defaults to Android assets for both catalog kinds", function()
	local original_debug, original_arg = publishing.debug, arg
	local captured
	publishing.debug = function(catalog_path, output, keys_output, key_id)
		captured = { catalog_path, output, keys_output, key_id }
	end
	arg = {}
	for _, kind in ipairs({ "functions", "graphs" }) do
		publishing.publish_from_args(kind, "debug")
		assert(captured[2] == "../app/app/src/debug/assets/" .. kind .. "-catalog")
		assert(captured[3] == "../app/app/src/debug/assets/catalog-keys")
		assert(captured[4] == "debug-" .. kind .. ".pub")
	end
	publishing.debug, arg = original_debug, original_arg
end)

test("Make signing targets rebuild before signing", function()
	for _, mode in ipairs({ "debug", "prod" }) do
		local commands = shell.capture("cd .. && make -n lua-publish-graphs-" .. mode)
		assert(commands:find("pack-graphs.lua", 1, true) < commands:find("publish-graphs-" .. mode .. ".lua", 1, true))
		if mode == "prod" then
			assert(commands:find("validate-graphs.lua", 1, true) < commands:find("pack-graphs.lua", 1, true))
		end
	end
end)

test("flagged strings reject malformed English on export and malformed translations on pack", function(directory)
	local package = graph(directory, "one")
	for _, malformed in ipairs({ "%s %", "%z %s", "%s %2%", "%999s", "%s %." }) do
		write(package .. "/strings.lua", string.format('return {title={lua_format=true,en=%q}}', malformed))
		rejects("Invalid Lua format for title/en", function() graph_strings.read(package) end)
		write(package .. "/strings.lua", string.format('return {title={lua_format=true,en="%%s",fr=%q}}', malformed))
		assert(graph_strings.read(package).title.en == "%s")
		rejects("Invalid Lua format for title/fr", function() catalog.validate_package(package, false) end)
	end
	write(package .. "/strings.lua", 'return {title={lua_format=true,en="%.2f%%%s",fr="%.2f%%%s"}}')
	assert(catalog.validate_package(package, false).id == "test-graph")
end)

test("every catalog package requires a structured strings map even in debug builds", function(directory)
	local package = graph(directory, "one")
	os.remove(package .. "/strings.lua")
	rejects("strings", function() catalog.validate_package(package, false) end)
	for _, invalid in ipairs({
		"return {}",
		'return {title="Plain text"}',
		'return {[1]={en="Numeric key"}}',
		'return {title={fr="No English"}}',
		'return {title={en=""}}',
		'return {title={en="Title",fr=""}}',
		'return {title={en="Title",unknown="Unknown locale"}}',
		'return {title={en="Title",markdown="true"}}',
		'return {title={en="Title",lua_format=1}}',
	}) do
		write(package .. "/strings.lua", invalid)
		assert(not pcall(graph_strings.read, package), invalid)
	end
	write(package .. "/strings.lua", 'return {title={lua_format=true,en="%s %d",fr="%d %s"}}')
	assert(graph_strings.read(package).title.en == "%s %d") -- Regeneration can repair stale formats.
	rejects("format placeholders", function() catalog.validate_package(package, false) end)
	write(package .. "/strings.lua", [[return {
		title={en="Fixture graph",markdown=false},
		literal={en="%s",fr="Literal"},
		format={markdown=true,lua_format=true,en="%s %s",fr="%s %s"},
	}]])
	assert(catalog.validate_package(package, false).id == "test-graph")
	rejects("missing translations", function() catalog.validate_package(package, true) end)
	write(package .. "/main.lua", 'return {id="test-graph",version="5.0.0",purpose="GRAPH",title={en="Unlisted title"}}')
	rejects("title must use", function() catalog.validate_package(package, false) end)
end)

test("strict graph validation requires all manifest locales without affecting debug packing", function(directory)
	local package = graph(directory, "one")
	local entries = {}
	for _, locale in ipairs(languages.codes()) do
		entries[#entries + 1] = string.format("[%q]=%q", locale, "Fixture graph")
	end
	write(package .. "/strings.lua", "return {title={" .. table.concat(entries, ",") .. "}}")
	assert(catalog.validate_package(package, true).id == "test-graph")
	assert(shell.capture("lua tools/validate-graphs.lua " .. quote(directory)):find("Validated 1 graph", 1, true))
	write(package .. "/strings.lua", 'return {title={en="Fixture graph"}}')
	catalog.pack(directory, directory .. "/debug.zip")
	assert(not shell.succeeded(os.execute("lua tools/validate-graphs.lua " .. quote(directory) .. " >/dev/null 2>&1")))
end)

helpers.finish_tests()
