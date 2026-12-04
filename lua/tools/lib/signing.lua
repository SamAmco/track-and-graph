-- Shared OpenSSL signing primitives for function and graph catalogs.
local files = require("tools.lib.file-traversal")
local shell = require("tools.lib.shell")
local json = require("tools.lib.json")
local quote = shell.quote
local M = {}

--- Base64 encode binary data using OpenSSL, cleaning up temporary files on success or failure.
--- @param data string: Raw bytes to encode
--- @return string: Base64 encoded bytes on a single line
function M.base64_encode(data)
	return shell.with_temp_dir(function(directory)
		files.write_file(directory .. "/input", data)
		return shell.capture("openssl base64 -A -in " .. quote(directory .. "/input"))
	end)
end

--- Sign catalog bytes with ECDSA P-256 SHA256.
--- OpenSSL prompts for an encrypted private key's password. The caller owns the output file.
--- @param catalog_path string: Path to the catalog to sign (Lua or ZIP)
--- @param private_key_path string: Path to the EC private key
--- @param signature_output_path string: Where to write the raw DER signature
function M.sign_catalog(catalog_path, private_key_path, signature_output_path)
	shell.run("openssl dgst -sha256 -sign " .. quote(private_key_path)
		.. " -out " .. quote(signature_output_path) .. " " .. quote(catalog_path), "Failed to sign catalog")
end

--- Verify a raw signature against the exact catalog bytes using OpenSSL.
--- @param catalog_path string: Path to the catalog that was signed
--- @param public_key_path string: Path to the PEM public key
--- @param signature_path string: Path to the raw DER signature (not the JSON envelope)
--- @return boolean: True if OpenSSL successfully verifies the signature
function M.verify_signature(catalog_path, public_key_path, signature_path)
	return shell.succeeded(os.execute("openssl dgst -sha256 -verify " .. quote(public_key_path)
		.. " -signature " .. quote(signature_path) .. " " .. quote(catalog_path)))
end

--- Generate an ephemeral ECDSA P-256 keypair for debug publishing.
--- Partial files are removed on failure; the caller owns cleanup of both returned files on success.
--- @return string: Path to the temporary PEM private key
--- @return string: Path to the temporary PEM public key
function M.generate_ephemeral_keypair()
	local private_key, public_key = os.tmpname(), os.tmpname()
	local ok, message = pcall(function()
		shell.run("openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out " .. quote(private_key))
		shell.run("openssl pkey -in " .. quote(private_key) .. " -pubout -out " .. quote(public_key))
	end)
	if not ok then os.remove(private_key); os.remove(public_key); error(message, 0) end
	return private_key, public_key
end

--- Create the signature JSON envelope consumed by the app.
--- @param key_id string: Filename identifying the bundled public key in catalog-keys/
--- @param signature_bytes string: Raw DER signature bytes to base64 encode
--- @return string: JSON containing keyId, algorithm, and signature, followed by a newline
function M.create_signature_json(key_id, signature_bytes)
	return json.encode({
		keyId = key_id, algorithm = "ECDSA-P256-SHA256", signature = M.base64_encode(signature_bytes),
	}) .. "\n"
end

--- Sign, verify with the expected public key, and return the signature JSON envelope.
--- Both publishers use this before replacing existing signature metadata. A failed command or
--- verification raises an error; temporary signature files are cleaned up in either case.
--- @param catalog string: Path to the catalog to sign (Lua or ZIP)
--- @param private_key string: Path to the EC private key
--- @param public_key string: Path to the expected PEM public key
--- @param key_id string: Filename identifying that public key in the app's catalog-keys/ assets
--- @return string: Verified signature JSON; this function does not write the final envelope file
function M.verified_signature(catalog, private_key, public_key, key_id)
	return shell.with_temp_dir(function(directory)
		local raw = directory .. "/signature.der"
		M.sign_catalog(catalog, private_key, raw)
		assert(M.verify_signature(catalog, public_key, raw), "Signature verification failed")
		return M.create_signature_json(key_id, files.read_file(raw))
	end)
end

return M
