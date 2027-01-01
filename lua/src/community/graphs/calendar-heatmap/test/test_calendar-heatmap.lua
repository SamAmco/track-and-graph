local core = require("tng.core")
local ui = require("tng.ui")

local M = {}
local portrait = { density = 2, font_scale = 1, theme = "LIGHT", layout_direction = "LTR",
    constraints = { max_width = 764, max_height = 1200 } }

M.sort_priority_places_heatmap_after_line_graph = function(h)
    assert(h.descriptor.sort_priority == 1.5)
end

M.icon_records_theme_aware_calendar_without_graph_inputs = function(h)
    local result = h:call(h.descriptor.icon, { bounds = { width = 48, height = 48 }, density = 1, font_scale = 1 })
    assert(#result.instructions == 12)
    assert(result.instructions[1].type == "ROUND_RECT" and result.instructions[1].color == "THEME_ON_SURFACE")
    assert(result.instructions[2].type == "LINE")
    for index = 5, #result.instructions do
        local tile = result.instructions[index]
        assert(tile.type == "RECT" and tile.color == "THEME_ON_SURFACE")
        assert(tile.top_left.x >= 0 and tile.top_left.x + tile.size.width <= 48)
        assert(tile.top_left.y >= 0 and tile.top_left.y + tile.size.height <= 48)
    end
end

M.icon_uses_measured_bounds_and_real_density = function(h)
    for _, bounds in ipairs({ { width = 84, height = 84 }, { width = 120, height = 84 } }) do
        local result = h:call(h.descriptor.icon, { bounds = bounds, density = 3, font_scale = 1.15 })
        local frame = result.instructions[1]
        assert(frame.stroke_width == 7, "Stroke scales with the measured icon, like native vectors")
        assert(frame.size.width == 18 * 84 / 24, "Geometry fits the actual measured icon size")
        assert(frame.top_left.x == (bounds.width - 84) / 2 + 3 * 84 / 24,
            "Centre the calendar within non-square bounds")
        for index = 5, #result.instructions do
            local tile = result.instructions[index]
            assert(tile.top_left.x >= 0 and tile.top_left.x + tile.size.width <= bounds.width)
            assert(tile.top_left.y >= 0 and tile.top_left.y + tile.size.height <= bounds.height)
        end
    end
end

local function point(year, month, day, value)
    return { timestamp = core.time({ year = year, month = month, day = day, hour = 12 }).timestamp,
        value = value, label = "Test" }
end

local function visit(node, action)
    action(node)
    if node.child then visit(node.child, action) end
    for _, child in ipairs(node.children or {}) do visit(child, action) end
end

local function matching(node, predicate)
    local found
    visit(node, function(child) if found == nil and predicate(child) then found = child end end)
    return assert(found, "No matching component")
end

local function configure_with_steps(h)
    local screen = h:configure({ context = portrait })
    screen:invoke("add_source_dialog", "on_feature_selected", { id = 42, name = "Steps", path = "/Health/Steps" })
    return screen
end

M.configuration_requires_an_input = function(h)
    local screen = h:configure({ context = portrait })
    assert(screen.result.configuration_error.en == "Select a feature for the calendar heatmap")
    assert(#screen.result.feature_inputs == 0)
    screen:invoke("add_source_button", "on_click")
    assert(screen:find("add_source_dialog").visible)
    screen:invoke("add_source_dialog", "on_feature_selected", { id = 42, path = "/Health/Steps" })
    assert(screen.result.configuration_error == nil)
    assert(screen.result.feature_inputs[1].feature_id == 42)
end

M.configuration_callbacks_and_json_round_trip = function(h)
    local screen = configure_with_steps(h)
    screen:invoke("source_1_feature_dialog", "on_feature_selected", { id = 99, path = "/Health/Sleep" })
    screen:invoke("source_1_color_color_7", "on_click")
    screen:invoke("source_1_mode_RANGE", "on_click")
    -- LuaK currently parses a lone minus as zero, unlike standard Lua. Use an
    -- unambiguously nonnumeric value here; that engine discrepancy is separate.
    screen:invoke("minimum", "on_value_change", ui.text_field_value("invalid"))
    assert(screen.result.configuration_error ~= nil, "Nonnumeric range is invalid")
    screen:invoke("minimum", "on_value_change", ui.text_field_value("-3.1253"))
    screen:invoke("maximum", "on_value_change", ui.text_field_value("234.12"))
    screen:invoke("show_legend_false", "on_click")
    assert(screen.result.configuration_error == nil, "Complete range is valid")
    local saved = screen:save()
    assert(saved.sources[1].key == "source_1" and saved.sources[1].selection.id == 99)
    assert(type(saved.sources[1].minimum.text) == "string", "Numeric text persists as text")
    local reopened = h:configure({ context = portrait, state = saved,
        feature_map = { source_1 = saved.sources[1].selection } })
    assert(reopened.state.sources[1].color == 7, "Saved source colour")
    assert(reopened.result.feature_inputs[1].feature_id == 99, "Saved feature selection")
    assert(reopened.state.sources[1].minimum.text == "-3.1253", "Saved range minimum")
    assert(type(reopened.state.sources[1].minimum.mutate) == "function", "Restored text-field methods")
    assert(reopened.state.show_legend == false, "Saved legend preference")
    reopened:invoke("add_source_button", "on_click")
    reopened:invoke("add_source_dialog", "on_feature_selected", { id = 123, path = "/Mood" })
    local delete = matching(reopened:find("source_1"), function(node) return node.type == "ICON_BUTTON" end)
    reopened:invoke(delete, "on_click")
    assert(#reopened.result.feature_inputs == 1 and reopened.result.feature_inputs[1].feature_id == 123,
        "Deleting the first source preserves the second")
    assert(reopened.result.feature_inputs[1].key == "source_2")
    assert(reopened:find("source_2") ~= nil, "Source keys remain stable")
end

M.reconcile_missing_moved_and_duplicate_features_by_key = function(h)
    local old = { id = 42, name = "Steps", path = "/Steps" }
    local current = { id = 42, name = "Walk", path = "/Health/Walk" }
    local state = { next_source_key = 4, sources = {
        { key = "missing", selection = { id = 7 }, color = 1 },
        { key = "walking", selection = old, name = { text = "Steps" }, color = 7 },
        { key = "weekly", selection = old, name = { text = "Custom" }, color = 3 },
    } }
    local data = h:prepare({ state = state, sources = {
        weekly = { point(2026, 11, 14, 1) }, walking = { point(2026, 11, 14, 1) },
    } }).data
    assert(#data.sources == 2 and data.sources[1].color == 7 and data.sources[2].color == 3)
    local screen = h:configure({ context = portrait, state = state,
        feature_map = { walking = current, weekly = current } })
    local inputs = screen.result.feature_inputs
    assert(#inputs == 2 and inputs[1].key == "walking" and inputs[2].key == "weekly")
    assert(inputs[1].feature_id == 42 and inputs[2].feature_id == 42)
    assert(screen.state.sources[1].selection.path == "/Health/Walk")
    assert(screen.state.sources[1].name.text == "Walk" and screen.state.sources[2].name.text == "Custom")
    screen:invoke("add_source_dialog", "on_feature_selected", old)
    assert(screen.result.feature_inputs[3].key == "source_5")
    local empty = h:configure({ context = portrait, state = screen:save(), feature_map = {} })
    assert(#empty.result.feature_inputs == 0 and empty.result.configuration_error)
end

M.opening_feature_map_is_only_applied_once_per_session = function(h)
    local steps = { id = 42, name = "Steps" }
    local saved = { next_source_key = 4, sources = { { key = 4, selection = steps, color = 1 } } }
    local screen = h:configure({ state = saved, feature_map = { source_4 = steps } })
    assert(screen.state.sources[1].key == "source_4")
    screen:invoke("source_4_feature_dialog", "on_feature_selected", { id = 99, name = "Sleep" })
    screen:render()
    assert(screen.result.feature_inputs[1].feature_id == 99)
    local reopened = h:configure({ state = screen:save(), feature_map = {
        source_4 = { id = 99, name = "Rest", path = "/Health/Rest" },
    } })
    assert(reopened.state.sources[1].selection.name == "Rest")
    assert(reopened.state.sources[1].key == "source_4")
end

M.reopen_positional_inputs_with_gaps_in_old_card_keys = function(h)
    local selection = { id = 42, name = "Steps" }
    local saved = { feature_inputs_initialized = true, next_source_key = 3,
        sources = { { key = 3, selection = selection, color = 5 } } }
    local data = h:prepare({ state = saved, sources = { source_1 = { point(2026, 11, 14, 1) } } }).data
    assert(data.sources[1].color == 5)
    local screen = h:configure({ context = portrait, state = saved, feature_map = { source_1 = selection } })
    assert(screen.result.feature_inputs[1].key == "source_1" and screen.state.sources[1].color == 5)
end

M.source_cards_match_the_native_line_graph_layout = function(h)
    local screen = configure_with_steps(h)
    local card = screen:find("source_1")
    local rows = card.child.children
    assert(#rows == 2 and rows[1].type == "ROW" and rows[2].type == "ROW")
    assert(rows[1].children[1].key == "source_1_name" and rows[1].children[1].label == "",
        "Unlabelled name field is first, as in the native card")
    assert(rows[1].children[2].type == "ICON_BUTTON", "Delete sits beside the name")
    assert(rows[2].children[1].key == "source_1_color", "Colour control sits beside the settings")
    local settings = rows[2].children[2]
    assert(settings.type == "COLUMN" and settings.children[1].key == "source_1_feature",
        "Feature selector starts the settings column")
    assert(card.child.spacing == "SPACING_MEDIUM", "Separate the name and feature settings by 10dp")
    assert(settings.spacing == "SPACING_MEDIUM", "Keep 10dp between the feature and intensity controls")
    local intensity = settings.children[2]
    assert(intensity.modifier[1].type == "FILL_WIDTH", "Intensity uses the whole settings width")
    assert(intensity.children[1].style == "TEXT_STYLE_TITLE_SMALL", "Consistent settings label weight")
    assert(#intensity.children[1].modifier == 0, "Native label keeps its natural width")
    assert(intensity.children[2].modifier[1].type == "WEIGHT", "Dropdown fills remaining row width")
end

M.source_names_follow_features_unless_edited = function(h)
    local screen = configure_with_steps(h)
    assert(screen:find("source_1_name").value.text == "Steps")
    screen:invoke("source_1_feature_dialog", "on_feature_selected",
        { id = 99, name = "Sleep 😴", path = "/Health/Sleep 😴" })
    local name = screen:find("source_1_name").value
    assert(name.text == "Sleep 😴" and name.revision == 1 and name.base_revision == 0,
        "Default name changes through the native text replacement contract")
    assert(name.selection.start == 8 and name.selection["end"] == 8, "Cursor uses UTF-16 offsets")
    assert(screen.result.feature_inputs[1].key == "source_1", "Display names do not change input keys")

    screen:invoke("source_1_name", "on_value_change", ui.text_field_value("Rest"))
    screen:invoke("source_1_feature_dialog", "on_feature_selected",
        { id = 123, name = "Mood", path = "/Mood" })
    assert(screen:find("source_1_name").value.text == "Rest", "Preserve custom labels")
    local saved = screen:save()
    local reopened = h:configure({ context = portrait, state = saved,
        feature_map = { source_1 = saved.sources[1].selection } })
    assert(reopened:find("source_1_name").value.text == "Rest", "Persist custom labels")
    assert(type(reopened.state.sources[1].name.mutate) == "function", "Restore editing methods")

    reopened:invoke("source_1_name", "on_value_change", ui.text_field_value(""))
    reopened:invoke("source_1_feature_dialog", "on_feature_selected",
        { id = 42, name = "Steps", path = "/Health/Steps" })
    assert(reopened:find("source_1_name").value.text == "", "An intentionally blank label is custom")
    reopened:invoke("source_1_name", "on_value_change", ui.text_field_value("Steps"))
    reopened:invoke("source_1_feature_dialog", "on_feature_selected",
        { id = 123, name = "Mood", path = "/Mood" })
    assert(reopened:find("source_1_name").value.text == "Mood", "Matching the feature name resumes defaults")
end

M.new_sources_default_to_the_selected_feature_name = function(h)
    local screen = h:configure({ context = portrait })
    screen:invoke("add_source_button", "on_click")
    screen:invoke("add_source_dialog", "on_feature_selected",
        { id = 42, name = "Steps", path = "/Health/Steps" })
    assert(screen:find("source_1_name").value.text == "Steps")
end

M.legend_uses_saved_source_names = function(h)
    for _, name in ipairs({ "Walking", "" }) do
        local prepared = h:prepare({ sources = { source_1 = { point(2026, 11, 14, 1) } },
            state = { sources = { { name = ui.text_field_value(name) } } } })
        assert(prepared.data.sources[1].name == name, "Preparation keeps the configured display name")
        for _, mode in ipairs({ "LIST", "FULL_SCREEN" }) do
            local graph = prepared:render({ context = portrait, view_mode = mode })
            assert(matching(graph.ui, function(node) return node.type == "TEXT" and node.text == name end),
                "Both legend layouts use the configured display name")
        end
    end
    local prepared = h:prepare({ sources = { source_1 = { point(2026, 11, 14, 1) } },
        state = { sources = { { selection = { name = "Steps" } } } } })
    assert(prepared.data.sources[1].name == "Steps", "Unnamed saved sources use the selected feature name")
end

M.sampling_controls_support_cancellation_and_selected_dates = function(h)
    local screen = h:configure({ context = portrait })
    screen:invoke("ending_at_NOW", "on_click")
    screen:invoke("ending_at_CUSTOM", "on_click")
    assert(screen:find("ending_at_date").visible)
    screen:invoke("ending_at_date", "on_dismiss_request")
    assert(screen.state.sample_ending_at == "NOW")
    screen:invoke("ending_at_CUSTOM", "on_click")
    local dialog = screen:find("ending_at_date")
    -- Native date selection and dismissal run in order before the next root render.
    h:call(dialog.on_date_selected, { year = 2024, month = 1, day = 3 })
    h:call(dialog.on_dismiss_request)
    screen:render()
    assert(screen.state.sample_ending_at == "CUSTOM" and not screen.state.ending_at_date_visible)
    assert(screen:find("ending_at_button").children[1].text == "3 Jan 2024")
end

M.sample_size_and_legend_dropdowns_follow_native_order = function(h)
    local screen = h:configure({ context = portrait })
    assert(screen.ui.children[1].key == "sample_size")
    assert(screen.ui.children[2].key == "sample_ending_at")
    assert(screen.ui.children[3].key == "show_legend", "Legend follows ending-at, above sources")
    assert(screen.ui.spacing.value == 0, "Native settings rows rely on control padding, without extra column gaps")
    for index = 1, 3 do
        local row = screen.ui.children[index]
        assert(row.children[1].style == "TEXT_STYLE_TITLE_SMALL", "Match native LabeledRow typography")
        assert(row.modifier[2].start == "SPACING_MEDIUM", "Match native 10dp label inset")
        assert(#row.children[1].modifier == 0 and row.children[2].modifier[1].type == "WEIGHT",
            "Native LabeledRow reserves label width before measuring the dropdown")
    end
    local divider = screen:find("settings_divider")
    assert(divider == screen.ui.children[4], "Separate settings and sources with a divider, not a heading")
    assert(divider.modifier[2].vertical == "SPACING_MEDIUM", "Native 10dp spacing above and below divider")
    assert(divider.modifier[3].value.value == 1, "Native divider thickness")
    assert(divider.modifier[4].color == "THEME_OUTLINE_VARIANT", "Native divider colour")
    assert(screen.ui.children[5].children[1].key == "add_source_control", "No data-sources heading")
    local bottom_spacing = screen.ui.children[6]
    assert(bottom_spacing.key == "configuration_bottom_spacing"
        and bottom_spacing.modifier[1].type == "HEIGHT"
        and bottom_spacing.modifier[1].value == "SPACING_MEDIUM",
        "Match the native trailing DialogInputSpacing after the add button")
    local choices = screen:find("sample_size_dropdown").children
    local expected = { "ALL_DATA", "A_DAY", "A_WEEK", "A_MONTH", "THREE_MONTHS", "SIX_MONTHS", "A_YEAR" }
    assert(#choices == #expected + 1 and choices[#choices].key == "sample_size_CUSTOM",
        "Custom follows the native presets")
    for index, id in ipairs(expected) do
        assert(choices[index].key == "sample_size_" .. id)
        screen:invoke("sample_size_" .. id, "on_click")
        assert(screen.state.sample_size == id)
    end
    screen:invoke("show_legend_false", "on_click")
    assert(screen:find("show_legend_button").children[1].text.en == "No")
    local reopened = h:configure({ context = portrait, state = screen:save() })
    assert(reopened.state.sample_size == "A_YEAR" and reopened.state.show_legend == false)
end

M.custom_sample_size_edits_a_draft_confirms_and_restores = function(h)
    local screen = h:configure({ context = portrait })
    screen:invoke("sample_size_THREE_MONTHS", "on_click")
    screen:invoke("sample_size_CUSTOM", "on_click")
    assert(screen.state.sample_size == "THREE_MONTHS", "Opening does not apply Custom")
    assert(screen:find("sample_quantity").value.text == "3")
    assert(screen:find("sample_quantity").style == "TEXT_STYLE_TITLE_MEDIUM")
    assert(screen:find("sample_quantity").text_align == "CENTER" and screen:find("sample_quantity").auto_focus)
    local anchor = screen:find("sample_unit_button")
    assert(anchor.children[1].text_align == "START" and anchor.children[1].modifier[1].type == "WEIGHT",
        "Native unit text occupies remaining width and the arrow sits at the trailing edge")
    local dialog = screen:find("custom_sample_size_dialog")
    local units = screen:find("sample_unit_dropdown").children
    local ids = { "SECONDS", "MINUTES", "HOURS", "DAYS", "WEEKS", "MONTHS", "YEARS" }
    for index, id in ipairs(ids) do assert(units[index].key == "sample_unit_" .. id) end
    for _, text in ipairs({ "", "-1", "1.5", "no", "9999999999999999999999" }) do
        screen:invoke("sample_quantity", "on_value_change", ui.text_field_value(text))
        assert(not screen:find("custom_sample_size_dialog").continue_enabled)
    end
    screen:invoke("sample_quantity", "on_value_change", ui.text_field_value("14"))
    screen:invoke("sample_unit_DAYS", "on_click")
    assert(screen:find("custom_sample_size_dialog").continue_enabled)
    screen:invoke("custom_sample_size_dialog", "on_confirm")
    assert(screen.state.sample_size == "CUSTOM" and not screen.state.sample_size_dialog_visible)
    assert(screen.state.custom_sample_size.quantity == 14 and screen.state.custom_sample_size.unit == "DAYS")
    assert(screen:find("sample_size_button").children[1].text.en == "14 Day(s)")
    screen = h:configure({ context = portrait, state = screen:save() })
    screen:invoke("sample_size_CUSTOM", "on_click")
    assert(screen:find("sample_quantity").value.text == "14")
    screen:invoke("sample_quantity", "on_value_change", ui.text_field_value("2"))
    screen:invoke("sample_unit_YEARS", "on_click")
    screen:invoke("custom_sample_size_dialog", "on_dismiss_request")
    assert(screen.state.custom_sample_size.quantity == 14 and screen.state.custom_sample_size.unit == "DAYS",
        "Cancel, Back and outside dismissal discard edits")
    screen:invoke("sample_size_CUSTOM", "on_click")
    assert(screen:find("sample_quantity").value.text == "14", "Reopening discards the cancelled draft")
    screen:invoke("custom_sample_size_dialog", "on_dismiss_request")
    screen:invoke("sample_size_ALL_DATA", "on_click")
    screen:invoke("sample_size_CUSTOM", "on_click")
    assert(screen:find("sample_quantity").value.text == "1" and screen.state.sample_size_draft.unit == "WEEKS",
        "All Data defaults to one week, as in the native dialog")
end

M.custom_sample_size_filters_duration_and_calendar_units = function(h)
    local units = {
        { "SECONDS", core.DURATION.SECOND }, { "MINUTES", core.DURATION.MINUTE },
        { "HOURS", core.DURATION.HOUR }, { "DAYS", core.PERIOD.DAY },
        { "WEEKS", core.PERIOD.WEEK }, { "MONTHS", core.PERIOD.MONTH }, { "YEARS", core.PERIOD.YEAR },
    }
    local ending = point(2024, 5, 31, 1).timestamp
    for _, unit in ipairs(units) do
        local cutoff = core.shift(ending, unit[2], -2).timestamp
        local prepared = h:prepare({ sources = { source_1 = {
            { timestamp = ending, value = 0 }, { timestamp = cutoff, value = 1 },
            { timestamp = cutoff - 1, value = 9 },
        } }, state = { sample_size = "CUSTOM", custom_sample_size = { quantity = 2, unit = unit[1] },
            sources = { { mode = "RANGE", minimum = ui.text_field_value("0"), maximum = ui.text_field_value("10") } } } })
        local key = core.format(cutoff, "yyyy-MM-dd")
        assert(prepared.data.sources[1].values[key] == 0.1, unit[1] .. " respects the cutoff before daily aggregation")
    end
end

M.sample_sizes_filter_before_aggregation_using_a_shared_calendar_cutoff = function(h)
    local endpoints = {
        { "A_DAY", 2024, 5, 30 }, { "A_WEEK", 2024, 5, 24 },
        { "A_MONTH", 2024, 4, 30 }, { "THREE_MONTHS", 2024, 2, 29 },
        { "SIX_MONTHS", 2023, 11, 30 }, { "A_YEAR", 2023, 5, 31 },
    }
    for _, option in ipairs(endpoints) do
        local boundary = point(option[2], option[3], option[4], 1)
        local before = { timestamp = boundary.timestamp - 1, value = 9 }
        local prepared = h:prepare({ sources = {
            source_1 = { point(2024, 5, 31, 1), point(2020, 1, 1, 1) },
            source_2 = { boundary, before },
        }, state = { sample_size = option[1], sources = {
            {}, { mode = "RANGE", minimum = ui.text_field_value("0"), maximum = ui.text_field_value("10") },
        } } })
        local key = string.format("%04d-%02d-%02d", option[2], option[3], option[4])
        assert(prepared.data.sources[2].values[key] == 0.1,
            option[1] .. " shares the latest endpoint and excludes pre-cutoff points before daily summing")
        assert(prepared.data.sources[1].values["2020-01-01"] == nil)
        assert(prepared.data.years[#prepared.data.years].year == option[2])
    end
    local custom = h:prepare({ sources = { source_1 = {
        point(2024, 6, 1, 1), point(2024, 5, 31, 1), point(2024, 4, 29, 1), point(2020, 1, 1, 1),
    } }, state = { sample_size = "A_MONTH", sample_ending_at = "CUSTOM",
        sample_end_date = { year = 2024, month = 5, day = 31 } } })
    assert(custom.data.sources[1].values["2024-06-01"] == nil)
    assert(custom.data.sources[1].values["2024-04-29"] == nil)
    assert(custom.data.sources[1].values["2024-05-31"] == 1)
    local empty = h:prepare({ sources = {}, state = { sample_size = "A_YEAR" } })
    assert(empty.data.total_weeks == 1 and #empty.data.years == 1)
end

M.preparation_uses_binary_nonzero_and_signed_range_sums = function(h)
    local prepared = h:prepare({
        sources = {
            source_1 = { point(2026, 11, 14, 5), point(2026, 11, 14, -5) },
            source_2 = { point(2026, 11, 14, -2), point(2026, 11, 14, 3) },
        },
        state = { sources = {
            { color = 0, mode = "BINARY" },
            { color = 7, mode = "RANGE", minimum = { text = "-3" }, maximum = { text = "5" } },
        } },
    })
    assert(prepared.data.sources[1].values["2026-11-14"] == 1)
    assert(prepared.data.sources[2].values["2026-11-14"] == 0.5)
    assert(prepared.data.sources[2].color == 7)
end

M.sampling_endpoints_filter_future_data_and_keep_all_history = function(h)
    local sources = { source_1 = {
        point(2026, 12, 1, 1), point(2026, 11, 14, 1), point(2024, 1, 1, 0),
    } }
    local latest = h:prepare({ sources = sources })
    assert(latest.data.sources[1].values["2026-12-01"] == 1)
    assert(latest.data.years[1].months[#latest.data.years[1].months].month == 12)
    local now = h:prepare({ sources = sources, state = { sample_ending_at = "NOW" } })
    assert(now.data.sources[1].values["2026-12-01"] == nil)
    assert(#now.data.years == 3 and now.data.years[3].year == 2024)
    local custom = h:prepare({ sources = sources, state = {
        sample_ending_at = "CUSTOM", sample_end_date = { year = 2026, month = 11, day = 13 },
    } })
    assert(custom.data.sources[1].values["2026-11-14"] == nil)
    assert(custom.data.sources[1].values["2024-01-01"] == 0)
end

M.list_mode_records_fixed_tiles_and_optional_legend = function(h)
    local graph = h:prepare({ sources = { source_1 = { point(2026, 11, 14, 1) } },
        state = { show_legend = false } }):render({ context = portrait, view_mode = "LIST" })
    assert(#graph.ui.children == 1)
    local recording = graph:draw("calendar", { bounds = { width = 700, height = 275 }, density = 2 })
    local blanks = {}
    for _, instruction in ipairs(recording.instructions) do
        if instruction.type == "RECT" and instruction.color == "THEME_DATA_VIS_BLANK" then
            blanks[#blanks + 1] = instruction
            assert(instruction.size.width == 32 and instruction.size.height == 32)
        end
    end
    assert(#blanks > 7)
    assert(blanks[2].top_left.y - blanks[1].top_left.y == 33)
    assert(blanks[8].top_left.x - blanks[1].top_left.x == 33)
end

M.list_header_only_reserves_a_year_line_when_needed = function(h)
    local function render(month)
        return h:prepare({ sources = { source_1 = { point(2026, month, 14, 1) } },
            state = { show_legend = false } }):render({ context = portrait, view_mode = "LIST" })
    end
    local function height(graph)
        for _, modifier in ipairs(graph:find("calendar").modifier) do
            if modifier.type == "HEIGHT" then return modifier.value.value end
        end
        error("Missing canvas height")
    end
    local november, january = render(11), render(1)
    assert(height(november) == 36 + 7 * 33 - 1, "Month-only header has one line")
    assert(height(january) == height(november) + 36, "January reserves a year line")
    for _, graph in ipairs({ november, january }) do
        local recording = graph:draw("calendar", {
            bounds = { width = portrait.constraints.max_width, height = height(graph) }, density = 2,
        })
        local year_seen = false
        for _, instruction in ipairs(recording.instructions) do
            if instruction.type == "TEXT" then
                assert(instruction.text_style == "TEXT_STYLE_BODY_SMALL" and instruction.font_size == nil,
                    "Calendar labels use theme typography, not a hard-coded font size")
                if instruction.text == "2026" then
                    year_seen = true
                    assert(instruction.top_left.y == 0)
                elseif instruction.text == "Nov" and graph == november then
                    assert(instruction.top_left.y == 0, "Month starts at canvas top without a year")
                elseif instruction.text == "Jan" then
                    assert(instruction.top_left.y == 36, "Month sits below the year")
                end
            end
        end
        assert(year_seen == (graph == january))
    end
end

M.full_screen_packs_whole_months_and_centres_year_sections = function(h)
    local graph = h:prepare({ sources = { source_1 = {
        point(2026, 11, 14, 1), point(2024, 1, 1, 1),
    } } }):render({ context = portrait, view_mode = "FULL_SCREEN" })
    local years = graph.ui.children[1].children[1].children
    assert(#years == 3 and years[1].children[1].text == "2026" and years[3].children[1].text == "2024")
    assert(graph.ui.children[1].arrangement == "CENTER")
    local weekday_count, blank_count, boundary_count, canvas_count = 0, 0, 0, 0
    local weekdays = { Mon = true, Tue = true, Wed = true, Thu = true, Fri = true, Sat = true, Sun = true }
    visit(graph.ui, function(node)
        if node.type ~= "CANVAS" then return end
        canvas_count = canvas_count + 1
        local recording = graph:draw(node.key, { bounds = { width = 700, height = 250 }, density = 2 })
        local rows = {}
        for _, instruction in ipairs(recording.instructions) do
            if instruction.type == "TEXT" and weekdays[instruction.text] then weekday_count = weekday_count + 1 end
            if instruction.type == "RECT" and instruction.color == "THEME_DATA_VIS_BLANK" then
                blank_count = blank_count + 1
                local x, y = instruction.top_left.x, instruction.top_left.y
                assert(x >= 0 and x + 28 <= 700 and y >= 48 and y + 28 <= 250)
                rows[y] = rows[y] or {}
                rows[y][#rows[y] + 1] = x
            end
        end
        for _, row in pairs(rows) do
            table.sort(row)
            for index = 2, #row do
                local gap = row[index] - row[index - 1] - 28
                assert(gap == 1 or gap == 5)
                if gap == 5 then boundary_count = boundary_count + 1 end
            end
        end
    end)
    assert(weekday_count == 7 and blank_count == 366 + 365 + 334 and boundary_count > 0)
    local wide = { density = 2, font_scale = 1, theme = "DARK", constraints = { max_width = 1600, max_height = 700 } }
    graph:render({ context = wide, view_mode = "FULL_SCREEN" })
    local wide_count = 0
    visit(graph.ui, function(node) if node.type == "CANVAS" then wide_count = wide_count + 1 end end)
    assert(wide_count < canvas_count)
end

return M
