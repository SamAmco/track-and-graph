-- Catalog packages own a data-only strings.lua map. Runtime imports have no such restriction.
local files = require("tools.lib.file-traversal")
local languages = require("tools.lib.languages")
local M = {}
local locales, supported = languages.codes(), {}
for _, locale in ipairs(locales) do supported[locale] = true end

local function format_tokens(text)
    local tokens = {}
    for token in text:gmatch("%%[-+ #0]*%d*%.?%d*[cdiouxXaAeEfgGqs%%]") do tokens[#tokens + 1] = token end
    return table.concat(tokens, "\0")
end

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
            if locale == "markdown" or locale == "lua_format" then
                assert(type(text) == "boolean", key .. "." .. locale .. " must be a boolean")
            else
                assert(supported[locale], "Unknown locale " .. tostring(locale) .. " for " .. key)
                assert(type(text) == "string" and text:match("%S"), "Invalid translation for " .. key)
            end
        end
    end
    return strings
end

function M.validate(root, complete, title)
    local strings, errors, keys = M.read(root), {}, {}
    for key in pairs(strings) do keys[#keys + 1] = key end
    table.sort(keys)
    local title_found = false
    for _, key in ipairs(keys) do
        local translations, missing = strings[key], {}
        -- Publishing validates targets. Extraction must still work after an English format
        -- change makes the old target placeholders stale, so this check is not in read().
        if translations.lua_format then
            local expected = format_tokens(translations.en)
            for locale, text in pairs(translations) do
                if supported[locale] and format_tokens(text) ~= expected then
                    errors[#errors + 1] = "Changed Lua format placeholders for " .. key .. "/" .. locale
                end
            end
        end
        local matches = type(title) == "table"
        if matches then
            for locale, value in pairs(title) do if translations[locale] ~= value then matches = false end end
            for locale, value in pairs(translations) do if title[locale] ~= value then matches = false end end
        end
        title_found = title_found or matches
        if complete then
            for _, locale in ipairs(locales) do
                if translations[locale] == nil then missing[#missing + 1] = locale end
            end
            if #missing > 0 then errors[#errors + 1] = key .. " missing translations: " .. table.concat(missing, ", ") end
        end
    end
    if not title_found then errors[#errors + 1] = "Graph title must use a translation table from strings.lua" end
    assert(#errors == 0, root .. "\n" .. table.concat(errors, "\n"))
    return strings
end

return M
