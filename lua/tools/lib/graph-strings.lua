-- Catalog packages own a data-only strings.lua map. Runtime imports have no such restriction.
local files = require("tools.lib.file-traversal")
local M = {}

function M.read(root)
    local path = root .. "/strings.lua"
    assert(files.file_exists(path), "Catalog package is missing strings.lua: " .. root)
    local strings = assert(load(files.read_file(path), "@" .. path, "t", {}))()
    assert(type(strings) == "table" and next(strings), "strings.lua must return a non-empty map: " .. root)
    for key, translations in pairs(strings) do
        assert(type(key) == "string" and key ~= "", "String keys must be non-empty strings: " .. root)
        assert(type(translations) == "table", "Expected a translation table for " .. key)
        assert(type(translations.en) == "string" and translations.en:match("%S"), "Missing English for " .. key)
        for locale, text in pairs(translations) do
            assert(type(locale) == "string" and locale ~= "" and type(text) == "string" and text:match("%S"),
                "Invalid translation for " .. key)
        end
    end
    return strings
end

return M
