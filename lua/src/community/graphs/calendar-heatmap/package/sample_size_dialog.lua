local sampling = require("sample_sizes")
local strings = require("strings")
local ui = require("tng.ui")
local commonui = require("tng.commonui")
local theme = require("tng.theme")

local M = {}

function M.open(state)
	local selected = sampling.selected(state)
	local quantity, unit = 1, "WEEKS"
	if state.sample_size == "CUSTOM" and state.custom_sample_size then
		quantity, unit = state.custom_sample_size.quantity, state.custom_sample_size.unit
	elseif selected and selected.period then
		for _, candidate in ipairs(sampling.units) do
			if candidate.period == selected.period then
				quantity, unit = selected.period_multiplier or 1, candidate.id
			end
		end
	end
	state.sample_size_draft = { quantity = ui.text_field_value(tostring(quantity)), unit = unit }
	state.sample_size_dialog_visible = true
end

function M.render(state)
	local draft = state.sample_size_draft
	if not state.sample_size_dialog_visible or not draft then return ui.spacer({}) end
	draft.quantity = ui.text_field_value(draft.quantity)
	local quantity = sampling.quantity(draft.quantity.text)
	local choices, selected_label = {}, strings.weeks
	for _, unit in ipairs(sampling.units) do
		local id = unit.id
		if draft.unit == id then selected_label = unit.label end
		choices[#choices + 1] = ui.dropdown_menu_item({
			key = "sample_unit_" .. id,
			child = ui.text({ text = unit.label }),
			on_click = function() draft.unit = id; draft.menu_visible = false end,
		})
	end
	local close = function() state.sample_size_dialog_visible = false; state.sample_size_draft = nil end
	return ui.continue_cancel_dialog({
		key = "custom_sample_size_dialog", visible = true, continue_text = strings.ok,
		continue_enabled = quantity ~= nil and sampling.unit(draft.unit) ~= nil,
		on_dismiss_request = close,
		on_confirm = function()
			local value = sampling.quantity(draft.quantity.text)
			if value == nil or not sampling.unit(draft.unit) then return end
			state.custom_sample_size = { quantity = value, unit = draft.unit }
			state.sample_size = "CUSTOM"
			close()
		end,
		content = ui.row({ alignment = ui.ALIGNMENT.CENTER, spacing = theme.spacing.medium, children = {
			ui.text_field({ key = "sample_quantity", value = draft.quantity, keyboard_type = "NUMBER",
				style = theme.text_style.title_medium, text_align = ui.TEXT_ALIGN.CENTER, auto_focus = true,
				modifier = ui.modifier(ui.weight(0.6)), is_error = quantity == nil,
				on_value_change = function(value) draft.quantity = value end }),
			ui.box({ modifier = ui.modifier(ui.weight(1)), children = {
				commonui.dropdown_anchor({ key = "sample_unit_button", text = selected_label,
					modifier = ui.modifier(ui.fill_width()), text_align = ui.TEXT_ALIGN.START,
					expanded = draft.menu_visible == true,
					on_click = function() draft.menu_visible = true end }),
				ui.dropdown_menu({ expanded = draft.menu_visible == true, children = choices,
					on_dismiss_request = function() draft.menu_visible = false end }),
			} }),
		} }),
	})
end

return M
