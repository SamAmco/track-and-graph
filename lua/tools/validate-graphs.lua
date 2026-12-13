#!/usr/bin/env lua
local files = require("tools.lib.file-traversal")
local catalog = require("tools.lib.graph-catalog")
local shell = require("tools.lib.shell")

shell.run_with_error_handling(function()
    local packages = files.find_packages(arg[1] or "src/community/graphs")
    assert(#packages > 0, "No graph packages found")
    table.sort(packages)
    local failed = false
    for _, path in ipairs(packages) do
        local ok, message = pcall(catalog.validate_package, path, true)
        if not ok then
            io.stderr:write(tostring(message), "\n")
            failed = true
        end
    end
    assert(not failed, "Graph catalog validation failed")
    print("Validated " .. #packages .. " graph package(s), including complete translations")
end)
