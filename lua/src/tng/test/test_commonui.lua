#!/usr/bin/env lua

package.path = package.path .. ";src/?.lua;src/?/init.lua"

local commonui = require("tng.commonui")
local theme = require("tng.theme")
local ui = require("tng.ui")
local helpers = require("src.tng.test.test_helpers")
local test = helpers.test

local function modifier_of_type(modifiers, modifier_type)
	for _, modifier in ipairs(modifiers) do
		if modifier.type == modifier_type then return modifier end
	end
	return nil
end

test("spinner owns menu wiring and matches native popup alignment", function()
	local state, selected = {}, nil
	local params = { key = "sample", state = state, selected = "a",
		items = { { id = "a", label = "First" }, { id = "b", label = { en = "Second" } } },
		on_selected = function(id, item) selected = id; assert(item.id == id) end }
	for _, alignment in ipairs({ ui.ALIGNMENT.START, ui.ALIGNMENT.CENTER, ui.ALIGNMENT.END }) do
		params.text_align = alignment
		local spinner = commonui.spinner(params)
		local position = spinner.children[2].modifier[1].value
		assert(position == (alignment == "START" and "TOP_START" or alignment == "END" and "TOP_END" or "CENTER"))
		local trigger = spinner.children[1]
		assert(trigger.children[1].text == "First")
		modifier_of_type(trigger.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback()
		spinner = commonui.spinner(params)
		local menu = spinner.children[2].children[1]
		assert(menu.expanded)
		assert(menu.children[2].child.alignment == alignment)
		menu.children[2].on_click()
		assert(selected == "b" and not state.__commonui.dropdowns.sample)
		modifier_of_type(trigger.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback()
		menu.on_dismiss_request()
		assert(not state.__commonui.dropdowns.sample)
	end
	params.enabled = false
	local disabled = commonui.spinner(params)
	assert(modifier_of_type(disabled.children[1].modifier, ui.MODIFIER_TYPE.ON_CLICK) == nil)
	assert(not disabled.children[2].children[1].children[1].enabled)
end)

test("selector button matches the native shared component", function()
	local clicked = function() end
	local button = commonui.selector_button({
		key = "selector",
		text = "Choose feature",
		on_click = clicked,
		modifier = ui.modifier(ui.fill_width()),
	})

	assert(button.type == ui.COMPONENT_TYPE.SURFACE)
	assert(button.key == "selector")
	assert(button.color == theme.color.selector_button)
	assert(button.content_color == theme.color.on_surface)
	assert(button.shape == theme.shape.medium)
	assert(modifier_of_type(button.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback == clicked)
	assert(modifier_of_type(button.modifier, ui.MODIFIER_TYPE.MIN_WIDTH).value.value == 58)
	assert(modifier_of_type(button.modifier, ui.MODIFIER_TYPE.MIN_HEIGHT).value.value == 40)
	local content = button.child
	assert(content.type == ui.COMPONENT_TYPE.ROW)
	assert(content.arrangement == ui.ARRANGEMENT.CENTER)
	assert(content.alignment == ui.ALIGNMENT.CENTER)
	assert(content.modifier[1].type == ui.MODIFIER_TYPE.FILL_WIDTH)
	assert(modifier_of_type(content.modifier, ui.MODIFIER_TYPE.PADDING).horizontal.value == 8)
	assert(content.children[1].style == theme.text_style.title_small)
	assert(content.children[1].overflow == ui.TEXT_OVERFLOW.START_ELLIPSIS)
end)

test("dropdown anchors match native spinner triggers without selector button styling", function()
	local clicked = false
	local params = { text = "All Data", on_click = function() clicked = true end }
	local anchor = commonui.dropdown_anchor(params)
	assert(anchor.type == ui.COMPONENT_TYPE.ROW and anchor.color == nil)
	assert(anchor.alignment == ui.ALIGNMENT.CENTER)
	assert(modifier_of_type(anchor.modifier, ui.MODIFIER_TYPE.PADDING).all == theme.spacing.medium)
	assert(anchor.children[1].style == theme.text_style.label_large)
	assert(anchor.children[1].text_align == ui.TEXT_ALIGN.END)
	assert(modifier_of_type(anchor.children[1].modifier, ui.MODIFIER_TYPE.WEIGHT).value == 1,
		"Native spinner text is weighted even without an explicit fill-width modifier")
	assert(anchor.children[2].icon == "ICON_ARROW_DROP_DOWN")
	modifier_of_type(anchor.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback()
	assert(clicked)
	params.expanded = true
	assert(commonui.dropdown_anchor(params).children[2].icon == "ICON_ARROW_DROP_UP")
	params.enabled = false
	assert(modifier_of_type(commonui.dropdown_anchor(params).modifier, ui.MODIFIER_TYPE.ON_CLICK) == nil)
	params.modifier = ui.modifier(ui.fill_width())
	params.text_align = ui.TEXT_ALIGN.START
	local wide = commonui.dropdown_anchor(params)
	assert(wide.children[1].text_align == ui.TEXT_ALIGN.START)
	assert(modifier_of_type(wide.children[1].modifier, ui.MODIFIER_TYPE.WEIGHT).value == 1)
end)

test("text chip matches native selected and unselected styling", function()
	local unselected = commonui.text_chip({ text = "Auto" })
	assert(unselected.color == theme.color.surface)
	assert(unselected.content_color == theme.color.on_surface)
	assert(unselected.shape == theme.shape.medium)
	assert(modifier_of_type(unselected.modifier, ui.MODIFIER_TYPE.MIN_WIDTH).value.value == 60)
	local border = modifier_of_type(unselected.modifier, ui.MODIFIER_TYPE.BORDER)
	assert(border.width.value == 2)
	assert(border.color == theme.color.selector_button)
	assert(unselected.child.arrangement == ui.ARRANGEMENT.CENTER)
	assert(unselected.child.alignment == ui.ALIGNMENT.CENTER)
	local padding = modifier_of_type(unselected.child.modifier, ui.MODIFIER_TYPE.PADDING)
	assert(padding.horizontal.value == 10)
	assert(padding.vertical.value == 8)
	assert(unselected.child.children[1].modifier[1].horizontal.value == 4)
	assert(unselected.child.children[1].style == theme.text_style.title_small)

	local selected = commonui.text_chip({ text = "Auto", selected = true })
	assert(selected.color == theme.color.primary)
	assert(selected.content_color == theme.color.on_primary)
	assert(modifier_of_type(selected.modifier, ui.MODIFIER_TYPE.BORDER).color == theme.color.primary)
	assert(selected.child.children[1].color == theme.color.on_primary)
end)

test("add bar button matches the native shared component", function()
	local clicked = false
	local button = commonui.add_bar_button({
		key = "add_source",
		on_click = function() clicked = true end,
		content_description = { en = "Add feature" },
	})

	assert(button.type == ui.COMPONENT_TYPE.SURFACE)
	assert(button.color == theme.color.primary)
	assert(button.content_color == theme.color.on_primary)
	assert(button.shape == theme.shape.medium)
	assert(modifier_of_type(button.modifier, ui.MODIFIER_TYPE.MIN_WIDTH).value.value == 160)
	assert(modifier_of_type(button.modifier, ui.MODIFIER_TYPE.MIN_HEIGHT).value.value == 40)
	local click = modifier_of_type(button.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback
	click()
	assert(clicked)
	assert(button.child.arrangement == ui.ARRANGEMENT.CENTER)
	assert(button.child.alignment == ui.ALIGNMENT.CENTER)
	local padding = modifier_of_type(button.child.modifier, ui.MODIFIER_TYPE.PADDING)
	assert(padding.horizontal.value == 24)
	assert(padding.vertical.value == 8)
	assert(button.child.children[1].icon == "ICON_ADD")
	assert(button.child.children[1].content_description.en == "Add feature")
end)

test("color spinner matches the native palette control and retains expanded state", function()
	local state = {}
	local selected = nil
	local spinner = commonui.color_spinner({
		key = "source_color",
		state = state,
		selected_color = 7,
		on_color_selected = function(index) selected = index end,
	})

	assert(spinner.type == ui.COMPONENT_TYPE.BOX)
	local selected_control = spinner.children[1]
	assert(modifier_of_type(selected_control.modifier, ui.MODIFIER_TYPE.PADDING).all == theme.spacing.medium)
	local selected_circle = selected_control.children[1]
	assert(selected_circle.type == ui.COMPONENT_TYPE.SURFACE)
	assert(selected_circle.color == 7)
	assert(selected_circle.shape == theme.shape.circle)
	assert(modifier_of_type(selected_circle.modifier, ui.MODIFIER_TYPE.WIDTH).value.value == 54)
	assert(modifier_of_type(selected_circle.modifier, ui.MODIFIER_TYPE.HEIGHT).value.value == 54)
	modifier_of_type(selected_control.modifier, ui.MODIFIER_TYPE.ON_CLICK).callback()
	assert(state.__commonui.dropdowns.source_color == true)

	local opened = commonui.color_spinner({
		key = "source_color",
		state = state,
		selected_color = 7,
		on_color_selected = function(index) selected = index end,
	})
	local menu = opened.children[2]
	assert(menu.expanded == true)
	assert(#menu.children == 12)
	menu.children[5].on_click()
	assert(selected == 4)
	assert(state.__commonui.dropdowns.source_color == false)
end)

test("feature selector stores visibility in configuration state and updates selection", function()
	local state = {}
	local selected = nil
	local root_modifiers = ui.modifier(ui.fill_width(), ui.weight(1), ui.padding(ui.dp(4)))
	local selector = commonui.feature_selector({
		key = "source",
		state = state,
		title = "Select a feature",
		placeholder = "Choose feature",
		picker_scope = "inputs",
		modifier = root_modifiers,
		on_selected = function(value) selected = value end,
	})

	assert(selector.modifier == root_modifiers)
	assert(modifier_of_type(selector.modifier, ui.MODIFIER_TYPE.PADDING).all.value == 4)
	assert(modifier_of_type(selector.children[1].modifier, ui.MODIFIER_TYPE.FILL_WIDTH) ~= nil)
	assert(modifier_of_type(selector.children[1].modifier, ui.MODIFIER_TYPE.WEIGHT) == nil)
	modifier_of_type(selector.children[1].modifier, ui.MODIFIER_TYPE.ON_CLICK).callback()
	assert(state.__commonui.dialogs.source == true)
	local rerendered = commonui.feature_selector({
		key = "source",
		state = state,
		title = "Select a feature",
		placeholder = "Choose feature",
		picker_scope = "inputs",
		on_selected = function(value) selected = value end,
	})
	local dialog = rerendered.children[2]
	assert(dialog.visible == true)
	assert(dialog.picker_scope == "inputs")
	dialog.on_feature_selected({ id = 42, path = "/Health/Steps" })
	assert(selected.id == 42)
	assert(state.__commonui.dialogs.source == false)
end)

test("common UI wrappers are available through the API level gate", function()
	local api_gate = require("community.test-utils.api-gate")
	local spec = dofile("src/tng/commonui.apispec.lua")
	api_gate.reset()
	local gated = api_gate.gate(commonui, spec)

	assert(gated.selector_button({ text = "Select" }).type == ui.COMPONENT_TYPE.SURFACE)
	assert(gated.dropdown_anchor({ text = "All Data" }).type == ui.COMPONENT_TYPE.ROW)
	assert(gated.text_chip({ text = "Chip" }).type == ui.COMPONENT_TYPE.SURFACE)
	assert(gated.add_bar_button({
		on_click = function() end,
		content_description = "Add",
	}).type == ui.COMPONENT_TYPE.SURFACE)
	assert(gated.color_spinner({
		key = "color",
		state = {},
		selected_color = 0,
		on_color_selected = function() end,
	}).type == ui.COMPONENT_TYPE.BOX)
	api_gate.validate(5)
end)

helpers.finish_tests()
