local canvas = require("tng.canvas")
local core = require("tng.core")
local theme = require("tng.theme")

return canvas.create(function(scope)
	local unit = math.min(scope.size.width, scope.size.height) / 48
	local function px(value) return value * unit end
	local left = (scope.size.width - px(48)) / 2
	local top = (scope.size.height - px(48)) / 2
	scope:drawRoundRect({
		color = theme.color.on_surface, top_left = { x = left + px(5), y = top + px(7) },
		size = { width = px(38), height = px(36) }, corner_radius = { x = px(4), y = px(4) },
		style = canvas.DRAW_STYLE.STROKE, stroke_width = scope:dp(2),
	})
	scope:drawLine({ color = theme.color.on_surface,
		start = { x = left + px(6), y = top + px(17) },
		finish = { x = left + px(42), y = top + px(17) }, stroke_width = scope:dp(2) })
	for column = 0, 4 do
		for row = 0, 2 do
			scope:drawRect({
				color = (column + row) % 3 == 0 and core.COLOR.BLUE or theme.color.data_vis_blank,
				top_left = { x = left + px(10 + column * 6), y = top + px(22 + row * 6) },
				size = { width = px(4), height = px(4) },
			})
		end
	end
end)
