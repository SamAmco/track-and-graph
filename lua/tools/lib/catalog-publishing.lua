-- Function and graph catalogs share one signing/publishing workflow. "Publish"
-- creates local artifacts only: this module never uploads or deploys anything.
local files = require("tools.lib.file-traversal")
local shell = require("tools.lib.shell")
local signing = require("tools.lib.signing")
local M = {}
local KEY_ID = "prod-key-1-pub.pem"
local PUBLIC_KEY = "../app/app/src/main/assets/catalog-keys/" .. KEY_ID

local function signature_name(catalog)
	return catalog:match("([^/]+)$"):gsub("%.[^.]+$", ".sig.json")
end

function M.debug(catalog, output, keys_output, key_id)
	assert(files.file_exists(catalog), "Catalog not found; pack it before signing: " .. catalog)
	local private_key, public_key = signing.generate_ephemeral_keypair()
	local ok, message = pcall(function()
		local envelope = signing.verified_signature(catalog, private_key, public_key, key_id)
		files.write_atomic(output .. "/" .. catalog:match("([^/]+)$"), files.read_file(catalog))
		files.write_atomic(output .. "/" .. signature_name(catalog), envelope)
		files.write_atomic(keys_output .. "/" .. key_id, files.read_file(public_key))
	end)
	os.remove(private_key)
	os.remove(public_key)
	if not ok then error(message, 0) end
	print("Signed debug catalog: " .. output .. " (key " .. key_id .. ")")
end

function M.production(catalog, private_key_path_file, public_key, key_id)
	assert(files.file_exists(catalog), "Catalog not found; pack it before signing: " .. catalog)
	local private_key = files.read_file(private_key_path_file or ".private-key-path"):match("^%s*(.-)%s*$")
	assert(private_key:sub(1, 1) == "/" and files.file_exists(private_key),
		".private-key-path must name an existing absolute private-key path")
	local envelope = signing.verified_signature(catalog, private_key, public_key or PUBLIC_KEY, key_id or KEY_ID)
	local parent = catalog:match("^(.*)/") or "."
	local output = parent .. "/" .. signature_name(catalog)
	files.write_atomic(output, envelope)
	print("Signed production catalog: " .. output)
end

function M.publish_from_args(kind, mode)
	shell.run_with_error_handling(function()
		assert(kind == "functions" or kind == "graphs", "Unknown catalog kind")
		local extension = kind == "functions" and ".lua" or ".zip"
		local catalog = arg[1] or ("catalog/community-" .. kind .. extension)
		if mode == "debug" then
			local output = arg[2] or ("../app/app/src/debug/assets/" .. kind .. "-catalog")
			local keys_output = arg[3] or "../app/app/src/debug/assets/catalog-keys"
			M.debug(catalog, output, keys_output, "debug-" .. kind .. ".pub")
		else
			assert(mode == "prod", "Unknown signing mode")
			M.production(catalog)
		end
	end)
end

return M
