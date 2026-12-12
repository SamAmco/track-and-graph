local M = {}

--- @since (API level 5)
--- @enum UNIT
M.UNIT = { PX = "PX", DP = "DP", SP = "SP" }

--- @since (API level 5)
--- @enum COMPONENT_TYPE
M.COMPONENT_TYPE = {
	ROW = "ROW",
	FLOW_ROW = "FLOW_ROW",
	COLUMN = "COLUMN",
	BOX = "BOX",
	SPACER = "SPACER",
	TEXT = "TEXT",
	TEXT_FIELD = "TEXT_FIELD",
	ICON = "ICON",
	ICON_BUTTON = "ICON_BUTTON",
	SURFACE = "SURFACE",
	DROPDOWN_MENU = "DROPDOWN_MENU",
	DROPDOWN_MENU_ITEM = "DROPDOWN_MENU_ITEM",
	SELECT_ITEM_DIALOG = "SELECT_ITEM_DIALOG",
	DATE_PICKER_DIALOG = "DATE_PICKER_DIALOG",
	TIME_PICKER_DIALOG = "TIME_PICKER_DIALOG",
	DIALOG = "DIALOG",
	CONTINUE_CANCEL_DIALOG = "CONTINUE_CANCEL_DIALOG",
}

--- Shared native dialog sizing policies; Expanded is 90% of usable width, capped at 560dp.
--- @since (API level 5)
--- @enum DIALOG_WIDTH
M.DIALOG_WIDTH = { STANDARD = "STANDARD", EXPANDED = "EXPANDED" }

--- @since (API level 5)
--- @enum SELECTABLE_ITEM_TYPE
M.SELECTABLE_ITEM_TYPE = {
	GROUP = "GROUP",
	TRACKER = "TRACKER",
	FEATURE = "FEATURE",
	GRAPH = "GRAPH",
	FUNCTION = "FUNCTION",
}

--- @since (API level 5)
--- @enum MODIFIER_TYPE
M.MODIFIER_TYPE = {
	WIDTH = "WIDTH",
	HEIGHT = "HEIGHT",
	FILL_WIDTH = "FILL_WIDTH",
	FILL_HEIGHT = "FILL_HEIGHT",
	FILL_MAX_ROW_HEIGHT = "FILL_MAX_ROW_HEIGHT",
	WRAP_WIDTH = "WRAP_WIDTH",
	WRAP_HEIGHT = "WRAP_HEIGHT",
	WEIGHT = "WEIGHT",
	MIN_WIDTH = "MIN_WIDTH",
	MAX_WIDTH = "MAX_WIDTH",
	MIN_HEIGHT = "MIN_HEIGHT",
	MAX_HEIGHT = "MAX_HEIGHT",
	ASPECT_RATIO = "ASPECT_RATIO",
	PADDING = "PADDING",
	BACKGROUND = "BACKGROUND",
	BORDER = "BORDER",
	CLIP = "CLIP",
	ELEVATION = "ELEVATION",
	ALIGN = "ALIGN",
	ON_CLICK = "ON_CLICK",
	VERTICAL_SCROLL = "VERTICAL_SCROLL",
}

--- @since (API level 5)
--- @enum ALIGNMENT
M.ALIGNMENT = { START = "START", CENTER = "CENTER", END = "END", STRETCH = "STRETCH" }

--- @since (API level 5)
--- @enum BOX_ALIGNMENT
M.BOX_ALIGNMENT = {
	TOP_START = "TOP_START",
	TOP_CENTER = "TOP_CENTER",
	TOP_END = "TOP_END",
	CENTER_START = "CENTER_START",
	CENTER = "CENTER",
	CENTER_END = "CENTER_END",
	BOTTOM_START = "BOTTOM_START",
	BOTTOM_CENTER = "BOTTOM_CENTER",
	BOTTOM_END = "BOTTOM_END",
}

--- @since (API level 5)
--- @enum ARRANGEMENT
M.ARRANGEMENT = {
	START = "START",
	CENTER = "CENTER",
	END = "END",
	SPACE_BETWEEN = "SPACE_BETWEEN",
	SPACE_AROUND = "SPACE_AROUND",
	SPACE_EVENLY = "SPACE_EVENLY",
}

--- @since (API level 5)
--- @enum TEXT_ALIGN
M.TEXT_ALIGN = { START = "START", CENTER = "CENTER", END = "END" }

--- @since (API level 5)
--- @enum TEXT_OVERFLOW
M.TEXT_OVERFLOW = {
	CLIP = "CLIP",
	ELLIPSIS = "ELLIPSIS",
	START_ELLIPSIS = "START_ELLIPSIS",
}

--- @since (API level 5)
--- @enum FONT_WEIGHT
M.FONT_WEIGHT = { NORMAL = "NORMAL", MEDIUM = "MEDIUM", BOLD = "BOLD" }

--- @since (API level 5)
--- @class Dimension
--- @field unit UNIT
--- @field value number
M.Dimension = {}

--- @since (API level 5)
--- @class LayoutParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field children? table[]: Child components in display order.
--- @field spacing? Dimension|string: Explicit dimension or spacing token between adjacent children.
--- @field arrangement? ARRANGEMENT: Main-axis arrangement.
--- @field alignment? ALIGNMENT: Cross-axis alignment.
M.LayoutParams = {}

--- @since (API level 5)
--- @class FlowRowParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field children? table[]: Child components in display order.
--- @field horizontal_arrangement? ARRANGEMENT
--- @field vertical_arrangement? ARRANGEMENT
--- @field horizontal_spacing? Dimension|string: Space between items in a row.
--- @field vertical_spacing? Dimension|string: Space between rows.
--- @field item_vertical_alignment? ALIGNMENT
--- @field max_items_in_each_row? integer
--- @field max_lines? integer
M.FlowRowParams = {}

--- @since (API level 5)
--- @class BoxParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field children? table[]: Stacked child components.
--- @field alignment? BOX_ALIGNMENT: Default alignment for children.
M.BoxParams = {}

--- @since (API level 5)
--- @class TextParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field text string|table<string,string>: Text to display, either directly or as translations keyed by BCP 47 language tag.
--- @field style? string: Text style token from `tng.theme.text_style`.
--- @field color? Color|string: Raw or theme color token.
--- @field font_size? Dimension: Text size, normally expressed in sp.
--- @field font_weight? FONT_WEIGHT
--- @field text_align? TEXT_ALIGN
--- @field max_lines? integer
--- @field overflow? TEXT_OVERFLOW
M.TextParams = {}

--- A single-line outlined text input. Compose owns live editing state; ordinary Lua
--- renders do not overwrite it. Use `value:mutate(...)` to request a replacement.
--- @since (API level 5)
--- @class TextFieldParams
--- @field key string: Stable field identity; never use a changing list position.
--- @field modifier? table[]
--- @field value TextFieldValue
--- @field on_value_change fun(value: TextFieldValue): Store the supplied value, including acknowledgements of Lua replacements.
--- @field label? string|table<string,string>
--- @field keyboard_type? string: TEXT, NUMBER, or DECIMAL. This is a keyboard hint, not validation.
--- @field style? string: Text style token from tng.theme.text_style.
--- @field text_align? TEXT_ALIGN
--- @field auto_focus? boolean: Request focus once when this field enters composition; defaults to false.
--- @field is_error? boolean
--- @field enabled? boolean
M.TextFieldParams = {}

--- Plain serializable editing data. Selection offsets are zero-based UTF-16 code
--- units, matching Compose (not Lua byte offsets). Methods live on the metatable.
--- @since (API level 5)
--- @class TextFieldValue
--- @field text string
--- @field selection table: `{ start = integer, ["end"] = integer }`; reversed selections are supported.
--- @field revision integer: Managed by the bridge and mutation helper; do not edit directly.
--- @field base_revision? integer: Base of an explicit replacement request; do not edit directly.
M.TextFieldValue = {}

local text_field_value_metatable = { __index = M.TextFieldValue }
local max_text_revision = 9007199254740991

local function text_revision(value)
	assert(type(value) == "number" and value >= 0 and value <= max_text_revision and value % 1 == 0,
		"text field revision must be a non-negative safe integer")
	return value
end

local function copy_text_field_value(value)
	assert(type(value) == "table" and type(value.text) == "string", "expected a text field value")
	local selection = value.selection or { start = 0, ["end"] = 0 }
	assert(type(selection.start) == "number" and type(selection["end"]) == "number",
		"text field selection requires start and end offsets")
	return setmetatable({
		text = value.text,
		selection = { start = selection.start, ["end"] = selection["end"] },
		revision = text_revision(value.revision or 0),
		base_revision = value.base_revision ~= nil and text_revision(value.base_revision) or nil,
	}, text_field_value_metatable)
end

--- Creates editing state from a string, or reattaches methods to restored editing data.
--- All selection and revision fields survive ordinary JSON persistence unchanged.
--- A new string starts with its cursor at the end, measured in UTF-16 code units.
--- @since (API level 5)
--- @param value string|TextFieldValue
--- @return TextFieldValue
M.text_field_value = function(value)
	if type(value) == "string" then
		local length = 0
		for index = 1, #value do
			local byte = value:byte(index)
			if byte < 128 or byte >= 192 then length = length + (byte >= 240 and 2 or 1) end
		end
		value = { text = value, selection = { start = length, ["end"] = length }, revision = 0 }
	elseif getmetatable(value) == text_field_value_metatable then
		return value
	end
	return copy_text_field_value(value)
end

--- Returns a replacement request without modifying this value or its selection table.
--- Multiple mutations before a render retain the original base revision.
--- Native code clamps selection offsets to the resulting text length.
--- @since (API level 5)
--- @param change fun(value: TextFieldValue)
--- @return TextFieldValue
M.TextFieldValue.mutate = function(self, change)
	assert(type(change) == "function", "text field mutation requires a function")
	local result = copy_text_field_value(self)
	change(result)
	assert(type(result.text) == "string", "text field value text must be a string")
	result.base_revision = self.base_revision or self.revision
	result.revision = text_revision(self.revision + 1)
	return copy_text_field_value(result)
end

--- @since (API level 5)
--- @class IconParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field icon string: Semantic token from `tng.icons.ICON`.
--- @field content_description? string|table<string,string>: Localized accessibility description, or nil for a decorative icon.
--- @field tint? Color|string: Raw or theme color token. Defaults to the current content color.
M.IconParams = {}

--- @since (API level 5)
--- @class IconButtonParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field child table: Content drawn inside the standard icon button touch target.
--- @field on_click fun(): Called when the enabled button is selected.
--- @field enabled? boolean: Defaults to true.
M.IconButtonParams = {}

--- @since (API level 5)
--- @class SurfaceParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field child? table: Surface content.
--- @field color? Color|string: Raw or theme background color token.
--- @field content_color? Color|string: Raw or theme content color token.
--- @field shape? string: Shape token.
--- @field tonal_elevation? Dimension
--- @field shadow_elevation? Dimension
M.SurfaceParams = {}

--- @since (API level 5)
--- @class CanvasParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers.
--- @field draw fun(draw_scope): Callback invoked after the canvas has been measured.
M.CanvasParams = {}

--- @since (API level 5)
--- @class DropdownMenuParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers applied to the popup menu.
--- @field expanded boolean: Whether the popup is visible.
--- @field on_dismiss_request fun(): Called when the user requests that the popup close.
--- @field children? table[]: Menu content, normally `dropdown_menu_item` components.
M.DropdownMenuParams = {}

--- @since (API level 5)
--- @class DropdownMenuItemParams
--- @field key? string: Stable identity across renders.
--- @field modifier? table[]: Ordered modifiers applied to the menu item.
--- @field child table: Arbitrary UI content drawn inside the item.
--- @field on_click fun(): Called when the enabled item is selected.
--- @field enabled? boolean: Defaults to true.
M.DropdownMenuItemParams = {}

--- Mirrors CustomDialog. The modifier applies to its surface, not to content.
--- @since (API level 5)
--- @class DialogParams
--- @field key? string: Stable identity across renders.
--- @field visible boolean
--- @field content table: Arbitrary UI component rendered inside the dialog.
--- @field on_dismiss_request fun(): Lua must update visible state to close the dialog.
--- @field scroll_content? boolean: Defaults to true; disable for content with its own scrolling.
--- @field padding_values? Dimension|string|table: Same dimension/token/edge syntax as ui.padding; defaults to 20dp.
--- @field dismiss_on_click_outside? boolean: Defaults to true.
--- @field dismiss_on_back_press? boolean: Defaults to true.
--- @field background_color? Color|string
--- @field width? DIALOG_WIDTH: Defaults to STANDARD.
--- @field support_smooth_height_animation? boolean: Defaults to false.
--- @field modifier? table[]: Ordered surface modifiers.
M.DialogParams = {}

--- Mirrors CustomContinueCancelDialog, including native footer and scrolling behaviour.
--- @since (API level 5)
--- @class ContinueCancelDialogParams
--- @field key? string: Stable identity across renders.
--- @field visible boolean
--- @field content table: Arbitrary UI component above the fixed action footer.
--- @field on_dismiss_request fun(): Invoked by Cancel, Back or an enabled outside tap.
--- @field on_confirm fun(): Does not dismiss automatically; Lua controls visible state.
--- @field continue_text? string|table<string,string>: Defaults to the app's localized Continue label.
--- @field cancel_text? string|table<string,string>: Defaults to the app's localized Cancel label.
--- @field continue_enabled? boolean: Defaults to true.
--- @field cancel_visible? boolean: Defaults to true.
--- @field scroll_content? boolean: Defaults to true; only the body scrolls.
--- @field dismiss_on_click_outside? boolean: Defaults to true.
--- @field background_color? Color|string
--- @field width? DIALOG_WIDTH: Defaults to STANDARD.
M.ContinueCancelDialogParams = {}

--- @since (API level 5)
--- @class SelectItemDialogParams
--- @field key? string: Stable identity of this UI node across renders.
--- @field visible boolean
--- @field title string|table<string,string>
--- @field picker_scope? string: Dialogs with the same scope share retained picker navigation state.
--- @field selectable_types SELECTABLE_ITEM_TYPE[]
--- @field hidden_items? table[]: Items expressed as `{ type = ..., id = ... }`.
--- @field disabled_items? table[]: Items expressed as `{ type = ..., id = ... }`.
--- @field on_group_selected? fun(params)
--- @field on_tracker_selected? fun(params)
--- @field on_feature_selected? fun(params)
--- @field on_graph_selected? fun(params)
--- @field on_function_selected? fun(params)
--- @field on_dismiss_request? fun()
--- @field reset_on_close? boolean
M.SelectItemDialogParams = {}

local dimension = function(unit, value)
	assert(type(value) == "number", "dimension value must be a number")
	return { unit = unit, value = value }
end

M.px = function(value)
	return dimension(M.UNIT.PX, value)
end

M.dp = function(value)
	return dimension(M.UNIT.DP, value)
end

M.sp = function(value)
	return dimension(M.UNIT.SP, value)
end

--- Creates an ordered modifier list.
M.modifier = function(...)
	return { ... }
end

local value_modifier = function(modifier_type, value)
	return { type = modifier_type, value = value }
end

M.width = function(value)
	return value_modifier(M.MODIFIER_TYPE.WIDTH, value)
end

M.height = function(value)
	return value_modifier(M.MODIFIER_TYPE.HEIGHT, value)
end

M.fill_width = function(fraction)
	return { type = M.MODIFIER_TYPE.FILL_WIDTH, fraction = fraction or 1 }
end

M.fill_height = function(fraction)
	return { type = M.MODIFIER_TYPE.FILL_HEIGHT, fraction = fraction or 1 }
end

--- Makes a FlowRow child fill a fraction of the tallest item in its row.
M.fill_max_row_height = function(fraction)
	fraction = fraction or 1
	assert(type(fraction) == "number" and fraction >= 0 and fraction <= 1, "fraction must be between 0 and 1")
	return { type = M.MODIFIER_TYPE.FILL_MAX_ROW_HEIGHT, fraction = fraction }
end

M.wrap_width = function()
	return { type = M.MODIFIER_TYPE.WRAP_WIDTH }
end

M.wrap_height = function()
	return { type = M.MODIFIER_TYPE.WRAP_HEIGHT }
end

--- Gives this component a remembered vertical scroll position when its content exceeds its viewport.
--- @since (API level 5)
M.vertical_scroll = function()
	return { type = M.MODIFIER_TYPE.VERTICAL_SCROLL }
end

M.weight = function(value, fill)
	assert(type(value) == "number" and value > 0, "weight must be positive")
	return { type = M.MODIFIER_TYPE.WEIGHT, value = value, fill = fill ~= false }
end

M.min_width = function(value)
	return value_modifier(M.MODIFIER_TYPE.MIN_WIDTH, value)
end

M.max_width = function(value)
	return value_modifier(M.MODIFIER_TYPE.MAX_WIDTH, value)
end

M.min_height = function(value)
	return value_modifier(M.MODIFIER_TYPE.MIN_HEIGHT, value)
end

M.max_height = function(value)
	return value_modifier(M.MODIFIER_TYPE.MAX_HEIGHT, value)
end

M.aspect_ratio = function(value)
	assert(type(value) == "number" and value > 0, "aspect ratio must be positive")
	return value_modifier(M.MODIFIER_TYPE.ASPECT_RATIO, value)
end

--- Pass one dimension/token for all sides, or an edge table containing all, horizontal, vertical, start, top, end, and/or bottom.
M.padding = function(value)
	assert(type(value) == "table" or type(value) == "string", "padding must be a dimension, token, or edge table")
	if type(value) == "string" or value.unit ~= nil then
		return { type = M.MODIFIER_TYPE.PADDING, all = value }
	end
	return {
		type = M.MODIFIER_TYPE.PADDING,
		all = value.all,
		horizontal = value.horizontal,
		vertical = value.vertical,
		start = value.start,
		top = value.top,
		["end"] = value["end"],
		bottom = value.bottom,
	}
end

M.background = function(color, background_shape)
	return { type = M.MODIFIER_TYPE.BACKGROUND, color = color, shape = background_shape }
end

M.border = function(params)
	assert(type(params) == "table", "border params must be a table")
	return { type = M.MODIFIER_TYPE.BORDER, width = params.width, color = params.color, shape = params.shape }
end

M.clip = function(clip_shape)
	return { type = M.MODIFIER_TYPE.CLIP, shape = clip_shape }
end

M.elevation = function(value)
	return value_modifier(M.MODIFIER_TYPE.ELEVATION, value)
end

M.align = function(alignment)
	return value_modifier(M.MODIFIER_TYPE.ALIGN, alignment)
end

--- Invokes a function when the component is clicked, then rerenders the containing Lua UI session.
M.on_click = function(callback)
	assert(type(callback) == "function", "on_click callback must be a function")
	return { type = M.MODIFIER_TYPE.ON_CLICK, callback = callback }
end

local component = function(component_type, params)
	params = params or {}
	return { type = component_type, key = params.key, modifier = params.modifier or {} }
end

local layout = function(component_type, params)
	params = params or {}
	local result = component(component_type, params)
	result.children = params.children or {}
	result.spacing = params.spacing or M.dp(0)
	result.arrangement = params.arrangement or M.ARRANGEMENT.START
	result.alignment = params.alignment or M.ALIGNMENT.START
	return result
end

M.row = function(params)
	return layout(M.COMPONENT_TYPE.ROW, params)
end

--- Creates a wrapping row. Items flow onto a new row when horizontal space is exhausted.
--- @param params FlowRowParams
M.flow_row = function(params)
	params = params or {}
	if params.max_items_in_each_row ~= nil then
		assert(
			type(params.max_items_in_each_row) == "number"
				and params.max_items_in_each_row > 0
				and params.max_items_in_each_row % 1 == 0,
			"max_items_in_each_row must be a positive integer"
		)
	end
	if params.max_lines ~= nil then
		assert(
			type(params.max_lines) == "number" and params.max_lines > 0 and params.max_lines % 1 == 0,
			"max_lines must be a positive integer"
		)
	end
	local result = component(M.COMPONENT_TYPE.FLOW_ROW, params)
	result.children = params.children or {}
	result.horizontal_arrangement = params.horizontal_arrangement or M.ARRANGEMENT.START
	result.vertical_arrangement = params.vertical_arrangement or M.ARRANGEMENT.START
	result.horizontal_spacing = params.horizontal_spacing or M.dp(0)
	result.vertical_spacing = params.vertical_spacing or M.dp(0)
	result.item_vertical_alignment = params.item_vertical_alignment or M.ALIGNMENT.START
	result.max_items_in_each_row = params.max_items_in_each_row
	result.max_lines = params.max_lines
	return result
end

M.column = function(params)
	return layout(M.COMPONENT_TYPE.COLUMN, params)
end

M.box = function(params)
	params = params or {}
	local result = component(M.COMPONENT_TYPE.BOX, params)
	result.children = params.children or {}
	result.alignment = params.alignment or M.BOX_ALIGNMENT.TOP_START
	return result
end

M.spacer = function(params)
	return component(M.COMPONENT_TYPE.SPACER, params)
end

M.text = function(params)
	assert(type(params) == "table", "text params must be a table")
	assert(type(params.text) == "string" or type(params.text) == "table", "text must be a string or translations table")
	local result = component(M.COMPONENT_TYPE.TEXT, params)
	result.text = params.text
	result.style = params.style
	result.color = params.color
	result.font_size = params.font_size
	result.font_weight = params.font_weight
	result.text_align = params.text_align
	result.max_lines = params.max_lines
	result.overflow = params.overflow
	return result
end

--- Draws one of the app's stable semantic icon tokens.
--- @param params IconParams
M.icon = function(params)
	assert(type(params) == "table", "icon params must be a table")
	assert(type(params.icon) == "string", "icon token must be a string")
	assert(
		params.content_description == nil
			or type(params.content_description) == "string"
			or type(params.content_description) == "table",
		"content_description must be a string or translations table"
	)
	local result = component(M.COMPONENT_TYPE.ICON, params)
	result.icon = params.icon
	result.content_description = params.content_description
	result.tint = params.tint
	return result
end

--- Creates a Material icon button with arbitrary UI content.
--- @param params IconButtonParams
M.icon_button = function(params)
	assert(type(params) == "table", "icon_button params must be a table")
	assert(type(params.child) == "table", "icon_button child is required")
	assert(type(params.on_click) == "function", "icon_button on_click must be a function")
	local result = component(M.COMPONENT_TYPE.ICON_BUTTON, params)
	result.child = params.child
	result.on_click = params.on_click
	result.enabled = params.enabled ~= false
	return result
end

M.surface = function(params)
	params = params or {}
	local result = component(M.COMPONENT_TYPE.SURFACE, params)
	result.child = params.child
	result.color = params.color
	result.content_color = params.content_color
	result.shape = params.shape
	result.tonal_elevation = params.tonal_elevation
	result.shadow_elevation = params.shadow_elevation
	return result
end

--- @param params TextFieldParams
M.text_field = function(params)
	assert(type(params) == "table", "text_field params must be a table")
	assert(type(params.key) == "string", "text_field requires a stable key")
	assert(type(params.value) == "table", "text_field value must be a TextFieldValue")
	assert(type(params.on_value_change) == "function", "text_field on_value_change is required")
	local result = component(M.COMPONENT_TYPE.TEXT_FIELD, params)
	result.value = M.text_field_value(params.value)
	result.on_value_change = function(value)
		params.on_value_change(M.text_field_value(value))
	end
	result.label = params.label
	result.keyboard_type = params.keyboard_type or "TEXT"
	result.style = params.style
	result.text_align = params.text_align
	result.auto_focus = params.auto_focus == true
	result.is_error = params.is_error == true
	result.enabled = params.enabled ~= false
	return result
end

M.canvas = function(params)
	assert(type(params) == "table", "canvas params must be a table")
	local canvas = require("tng.canvas")
	local result = component(canvas.TYPE, params)
	result.draw = canvas.create(params.draw)
	return result
end

local dialog = function(component_type, params)
	assert(type(params) == "table", "dialog params must be a table")
	assert(type(params.visible) == "boolean", "dialog visible must be a boolean")
	assert(type(params.content) == "table", "dialog content is required")
	assert(type(params.on_dismiss_request) == "function", "on_dismiss_request must be a function")
	local result = component(component_type, params)
	result.visible = params.visible
	result.content = params.content
	result.on_dismiss_request = params.on_dismiss_request
	result.scroll_content = params.scroll_content ~= false
	result.dismiss_on_click_outside = params.dismiss_on_click_outside ~= false
	result.background_color = params.background_color
	result.width = params.width or M.DIALOG_WIDTH.STANDARD
	return result
end

--- Displays the shared native general-purpose dialog; Lua owns its visibility.
--- @param params DialogParams
M.dialog = function(params)
	local result = dialog(M.COMPONENT_TYPE.DIALOG, params)
	result.padding_values = params.padding_values
	result.dismiss_on_back_press = params.dismiss_on_back_press ~= false
	result.support_smooth_height_animation = params.support_smooth_height_animation == true
	return result
end

--- Displays the shared native Continue/Cancel dialog. Confirmation does not implicitly dismiss.
--- @param params ContinueCancelDialogParams
M.continue_cancel_dialog = function(params)
	local result = dialog(M.COMPONENT_TYPE.CONTINUE_CANCEL_DIALOG, params)
	assert(type(params.on_confirm) == "function", "on_confirm must be a function")
	result.modifier = nil
	result.on_confirm = params.on_confirm
	result.continue_text = params.continue_text
	result.cancel_text = params.cancel_text
	result.continue_enabled = params.continue_enabled ~= false
	result.cancel_visible = params.cancel_visible ~= false
	return result
end

--- Creates a controlled popup menu anchored by its parent layout.
--- @param params DropdownMenuParams
M.dropdown_menu = function(params)
	assert(type(params) == "table", "dropdown_menu params must be a table")
	assert(type(params.expanded) == "boolean", "expanded must be a boolean")
	assert(type(params.on_dismiss_request) == "function", "on_dismiss_request must be a function")
	local result = component(M.COMPONENT_TYPE.DROPDOWN_MENU, params)
	result.expanded = params.expanded
	result.on_dismiss_request = params.on_dismiss_request
	result.children = params.children or {}
	return result
end

--- Creates a selectable menu item whose child supplies its content.
--- @param params DropdownMenuItemParams
M.dropdown_menu_item = function(params)
	assert(type(params) == "table", "dropdown_menu_item params must be a table")
	assert(type(params.child) == "table", "dropdown_menu_item child is required")
	assert(type(params.on_click) == "function", "dropdown_menu_item on_click must be a function")
	local result = component(M.COMPONENT_TYPE.DROPDOWN_MENU_ITEM, params)
	result.child = params.child
	result.on_click = params.on_click
	result.enabled = params.enabled ~= false
	return result
end

--- Displays the app's general-purpose component picker.
--- Dialogs share picker navigation state within the same picker_scope.
--- @param params SelectItemDialogParams
M.select_item_dialog = function(params)
	assert(type(params) == "table", "select_item_dialog params must be a table")
	assert(type(params.visible) == "boolean", "visible must be a boolean")
	assert(type(params.title) == "string" or type(params.title) == "table", "title must be a string or translations table")
	assert(type(params.selectable_types) == "table", "selectable_types must be a table")
	local result = component(M.COMPONENT_TYPE.SELECT_ITEM_DIALOG, params)
	result.visible = params.visible
	result.title = params.title
	result.picker_scope = params.picker_scope
	result.selectable_types = params.selectable_types
	result.hidden_items = params.hidden_items or {}
	result.disabled_items = params.disabled_items or {}
	result.on_group_selected = params.on_group_selected
	result.on_tracker_selected = params.on_tracker_selected
	result.on_feature_selected = params.on_feature_selected
	result.on_graph_selected = params.on_graph_selected
	result.on_function_selected = params.on_function_selected
	result.on_dismiss_request = params.on_dismiss_request
	result.reset_on_close = params.reset_on_close or false
	return result
end

--- A controlled calendar date picker using the app's native dialog.
--- @since (API level 5)
--- @class DatePickerDialogParams
--- @field key? string
--- @field visible boolean
--- @field initial_date? table: Civil date `{ year = integer, month = integer, day = integer }`; defaults to today.
--- @field allow_past_dates? boolean: Defaults to true.
--- @field on_date_selected fun(date: table): Receives a civil date with year, month, and day.
--- @field on_dismiss_request fun()
M.DatePickerDialogParams = {}

--- @since (API level 5)
--- @param params DatePickerDialogParams
M.date_picker_dialog = function(params)
	assert(type(params) == "table" and type(params.visible) == "boolean", "date picker requires visible")
	assert(type(params.on_date_selected) == "function", "date picker requires on_date_selected")
	assert(type(params.on_dismiss_request) == "function", "date picker requires on_dismiss_request")
	local result = component(M.COMPONENT_TYPE.DATE_PICKER_DIALOG, params)
	result.visible = params.visible
	result.initial_date = params.initial_date
	result.allow_past_dates = params.allow_past_dates ~= false
	result.on_date_selected = params.on_date_selected
	result.on_dismiss_request = params.on_dismiss_request
	return result
end

--- A controlled local-time picker using the app's native 24-hour dialog.
--- @since (API level 5)
--- @class TimePickerDialogParams
--- @field key? string
--- @field visible boolean
--- @field initial_time? table: `{ hour = integer (0-23), minute = integer (0-59) }`; defaults to now. Invalid times also fall back to now.
--- @field on_time_selected fun(time: table): Receives hour and minute, without a date, seconds or timezone.
--- @field on_dismiss_request fun(): Runs after selection on confirm, or alone on cancel/Back/outside dismissal. Caller owns visibility.
M.TimePickerDialogParams = {}

--- @since (API level 5)
--- @param params TimePickerDialogParams
M.time_picker_dialog = function(params)
	assert(type(params) == "table" and type(params.visible) == "boolean", "time picker requires visible")
	assert(type(params.on_time_selected) == "function", "time picker requires on_time_selected")
	assert(type(params.on_dismiss_request) == "function", "time picker requires on_dismiss_request")
	local result = component(M.COMPONENT_TYPE.TIME_PICKER_DIALOG, params)
	result.visible = params.visible
	result.initial_time = params.initial_time
	result.on_time_selected = params.on_time_selected
	result.on_dismiss_request = params.on_dismiss_request
	return result
end

return M
