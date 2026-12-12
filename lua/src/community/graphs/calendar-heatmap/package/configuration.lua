local strings = require("strings")
local commonui = require("tng.commonui")
local core = require("tng.core")
local icons = require("tng.icons")
local theme = require("tng.theme")
local ui = require("tng.ui")
local sample_sizes = require("sample_sizes")
local sample_size_dialog = require("sample_size_dialog")

local function initial_state(state)
	state = state or {}
	if state.show_legend == nil then state.show_legend = true end
	if state.sources == nil then state.sources = {} end
	if state.next_source_key == nil then state.next_source_key = 0 end
	if state.sample_ending_at == nil then state.sample_ending_at = "LATEST" end
	if state.sample_size == nil then state.sample_size = "ALL_DATA" end
	return state
end

local function dropdown_setting(state, field, label, choices, on_selected, selected_text)
	local items, selected = {}, choices[1].label
	local visible_key = field .. "_menu_visible"
	for _, choice in ipairs(choices) do
		local value, text = choice.id, choice.label
		if state[field] == value then selected = text end
		items[#items + 1] = ui.dropdown_menu_item({
			key = field .. "_" .. tostring(value),
			child = ui.text({ text = text }),
			on_click = function()
				if on_selected then on_selected(value) else state[field] = value end
				state[visible_key] = false
			end,
		})
	end
	return ui.row({
		key = field, alignment = ui.ALIGNMENT.CENTER,
		modifier = ui.modifier(ui.fill_width(), ui.padding({ start = theme.spacing.medium })),
		spacing = theme.spacing.large,
		children = {
			ui.text({ text = label, style = theme.text_style.title_small }),
			ui.box({ modifier = ui.modifier(ui.weight(1)), children = {
				commonui.dropdown_anchor({
					key = field .. "_button", text = selected_text or selected,
					expanded = state[visible_key] == true,
					on_click = function() state[visible_key] = true end,
				}),
				ui.dropdown_menu({
					expanded = state[visible_key] == true, children = items,
					on_dismiss_request = function() state[visible_key] = false end,
				}),
			} }),
		},
	})
end

local function initial_sources(feature_map)
	local sources = {}
	if feature_map == nil then return sources end
	if feature_map.source ~= nil then
		sources[1] = { selection = feature_map.source, color = 0 }
		return sources
	end
	local index = 1
	while feature_map["source_" .. index] ~= nil do
		sources[index] = {
			selection = feature_map["source_" .. index],
			color = ((index - 1) * 7) % 12,
		}
		index = index + 1
	end
	return sources
end

local function valid_range(source)
	local minimum, maximum = tonumber(source.minimum.text), tonumber(source.maximum.text)
	return minimum ~= nil and maximum ~= nil
		and minimum > -math.huge and maximum < math.huge and maximum > minimum
end

local function range_field(source, field, label)
	return ui.text_field({
		key = field,
		value = source[field],
		label = label,
		-- Some decimal keyboards omit minus; the text keyboard permits signed ranges.
		keyboard_type = "TEXT",
		is_error = not valid_range(source),
		on_value_change = function(value) source[field] = value end,
		modifier = ui.modifier(ui.weight(1)),
	})
end

local function source_row(state, index, source)
	if source.key == nil then
		state.next_source_key = state.next_source_key + 1
		source.key = state.next_source_key
	end
	local source_key = source.key
	source.name = ui.text_field_value(source.name or (source.selection and source.selection.name) or "")
	source.mode = source.mode or "BINARY"
	source.minimum = ui.text_field_value(source.minimum or "0")
	source.maximum = ui.text_field_value(source.maximum or "100")
	local mode_menu = {}
	for _, mode in ipairs({ "BINARY", "RANGE" }) do
		mode_menu[#mode_menu + 1] = ui.dropdown_menu_item({
			on_click = function()
				source.mode = mode
				source.mode_menu_visible = false
			end,
			child = ui.text({ text = mode == "BINARY" and strings.binary or strings.range }),
		})
	end
	local settings = {
		commonui.feature_selector({
			key = "source_feature_" .. source_key,
			state = state,
			title = strings.select_feature,
			placeholder = strings.choose_feature,
			selected = source.selection,
			picker_scope = "feature_inputs",
			on_selected = function(selection)
				if source.name.text == (source.selection and source.selection.name or "") then
					local replacement = ui.text_field_value(selection.name or "")
					source.name = source.name:mutate(function(value)
						value.text = replacement.text
						value.selection = replacement.selection
					end)
				end
				source.selection = selection
			end,
			modifier = ui.modifier(ui.fill_width()),
		}),
		ui.row({
			modifier = ui.modifier(ui.fill_width()),
			alignment = ui.ALIGNMENT.CENTER,
			spacing = theme.spacing.medium,
			children = {
				ui.text({ text = strings.intensity, style = theme.text_style.title_small }),
				ui.box({
					modifier = ui.modifier(ui.weight(1)),
					children = {
						commonui.dropdown_anchor({
							text = source.mode == "RANGE" and strings.range or strings.binary,
							expanded = source.mode_menu_visible == true,
							on_click = function() source.mode_menu_visible = true end,
						}),
						ui.dropdown_menu({
							expanded = source.mode_menu_visible == true,
							on_dismiss_request = function() source.mode_menu_visible = false end,
							children = mode_menu,
						}),
					},
				}),
			},
		}),
	}
	if source.mode == "RANGE" then
		settings[#settings + 1] = ui.row({
			spacing = theme.spacing.medium,
			children = {
				range_field(source, "minimum", strings.minimum),
				range_field(source, "maximum", strings.maximum),
			},
		})
	end
	-- Match the native line-graph card: name/delete above colour and feature settings.
	local children = {
		ui.row({
			alignment = ui.ALIGNMENT.CENTER,
			children = {
				ui.text_field({
					key = "source_name_" .. source_key,
					label = "",
					value = source.name,
					on_value_change = function(value) source.name = value end,
					modifier = ui.modifier(ui.weight(1)),
				}),
				ui.icon_button({
					on_click = function() table.remove(state.sources, index) end,
					child = ui.icon({ icon = icons.ICON.DELETE, content_description = strings.remove_feature }),
				}),
			},
		}),
		ui.row({
			alignment = ui.ALIGNMENT.CENTER,
			children = {
				commonui.color_spinner({
					key = "source_color_" .. source_key,
					state = state,
					selected_color = source.color,
					on_color_selected = function(color) source.color = color end,
				}),
				ui.column({
					modifier = ui.modifier(ui.weight(1)),
					spacing = theme.spacing.medium,
					children = settings,
				}),
			},
		}),
	}
	return ui.surface({
		key = "source_" .. source_key,
		modifier = ui.modifier(ui.fill_width()),
		color = theme.color.surface,
		shape = theme.shape.medium,
		shadow_elevation = ui.dp(4),
		child = ui.column({
			modifier = ui.modifier(ui.padding(theme.spacing.medium)),
			spacing = theme.spacing.medium,
			children = children,
		}),
	})
end

local function add_source_control(state)
	local close = function() state.add_source_dialog_visible = false end
	return ui.box({
		key = "add_source_control",
		modifier = ui.modifier(ui.fill_width()),
		alignment = ui.BOX_ALIGNMENT.TOP_CENTER,
		children = {
			commonui.add_bar_button({
				key = "add_source_button",
				content_description = strings.add_feature,
				on_click = function() state.add_source_dialog_visible = true end,
			}),
			ui.select_item_dialog({
				key = "add_source_dialog",
				visible = state.add_source_dialog_visible == true,
				title = strings.select_feature,
				picker_scope = "feature_inputs",
				selectable_types = { ui.SELECTABLE_ITEM_TYPE.FEATURE },
				on_feature_selected = function(selection)
					local index = #state.sources + 1
					state.sources[index] = { selection = selection, color = ((index - 1) * 7) % 12 }
					close()
				end,
				on_dismiss_request = close,
			}),
		},
	})
end

local function ending_at_control(state)
	local choices = { { "LATEST", strings.ending_at_latest }, { "NOW", strings.ending_at_now },
		{ "CUSTOM", strings.ending_at_custom } }
	local items, selected = {}, strings.ending_at_latest
	for _, choice in ipairs(choices) do
		local mode, text = choice[1], choice[2]
		if state.sample_ending_at == mode then selected = text end
		items[#items + 1] = ui.dropdown_menu_item({
			key = "ending_at_" .. mode,
			child = ui.text({ text = text }),
			on_click = function()
				state.ending_at_menu_visible = false
				if mode == "CUSTOM" then state.ending_at_date_visible = true
				else state.sample_ending_at = mode end
			end,
		})
	end
	if state.sample_ending_at == "CUSTOM" and state.sample_end_date then
		selected = core.format(state.sample_end_date, "d MMM yyyy")
	end
	return ui.row({
		key = "sample_ending_at", alignment = ui.ALIGNMENT.CENTER,
		modifier = ui.modifier(ui.fill_width(), ui.padding({ start = theme.spacing.medium })),
		spacing = theme.spacing.large,
		children = {
			ui.text({ text = strings.ending_at, style = theme.text_style.title_small }),
			ui.box({ modifier = ui.modifier(ui.weight(1)), children = {
				commonui.dropdown_anchor({
					key = "ending_at_button", text = selected,
					expanded = state.ending_at_menu_visible == true,
					on_click = function() state.ending_at_menu_visible = true end,
				}),
				ui.dropdown_menu({
					expanded = state.ending_at_menu_visible == true, children = items,
					on_dismiss_request = function() state.ending_at_menu_visible = false end,
				}),
				ui.date_picker_dialog({
					key = "ending_at_date", visible = state.ending_at_date_visible == true,
					initial_date = state.sample_end_date,
					on_date_selected = function(date)
						state.sample_end_date = date
						state.sample_ending_at = "CUSTOM"
					end,
					on_dismiss_request = function() state.ending_at_date_visible = false end,
				}),
			} }),
		},
	})
end

return function(params)
	local state = params.state
	state = initial_state(state)
	if state.feature_inputs_initialized ~= true then
		state.sources = initial_sources(params.feature_map)
		state.feature_inputs_initialized = true
	end
	local configuration_error = #state.sources == 0 and strings.feature_required or nil
	local feature_inputs = {}
	local source_controls = {}
	for index, source in ipairs(state.sources) do
		feature_inputs[index] = { name = "source_" .. index, feature_id = source.selection.id }
		source_controls[index] = source_row(state, index, source)
		if source.mode == "RANGE" and not valid_range(source) then configuration_error = strings.invalid_range end
	end
	table.insert(source_controls, add_source_control(state))
	local sample_choices = {}
	for _, choice in ipairs(sample_sizes.presets) do sample_choices[#sample_choices + 1] = choice end
	sample_choices[#sample_choices + 1] = { id = "CUSTOM", label = strings.custom }
	return {
		ui = ui.column({
			key = "calendar_heatmap_configuration",
			modifier = ui.modifier(ui.fill_width()),
			children = {
				dropdown_setting(state, "sample_size", strings.sample_size, sample_choices, function(value)
					if value == "CUSTOM" then sample_size_dialog.open(state) else state.sample_size = value end
				end, state.sample_size == "CUSTOM" and sample_sizes.label(state.custom_sample_size) or nil),
				ending_at_control(state),
				dropdown_setting(state, "show_legend", strings.show_legend, {
					{ id = true, label = strings.yes }, { id = false, label = strings.no },
				}),
				-- Native line graphs separate settings and source cards with a 1dp
				-- HorizontalDivider and 10dp of space on each side.
				ui.spacer({
					key = "settings_divider",
					modifier = ui.modifier(ui.fill_width(), ui.padding({ vertical = theme.spacing.medium }),
						ui.height(ui.dp(1)), ui.background(theme.color.outline_variant)),
				}),
				ui.column({ spacing = theme.spacing.medium, children = source_controls }),
				sample_size_dialog.render(state),
			},
		}),
		state = state,
		feature_inputs = feature_inputs,
		configuration_error = configuration_error,
	}
end
