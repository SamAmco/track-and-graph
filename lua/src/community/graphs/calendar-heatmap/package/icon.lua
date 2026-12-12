local canvas = require("tng.canvas")
local theme = require("tng.theme")

-- Match the native selector icons' 24-unit grid and two-unit strokes.
return canvas.create(function(scope)
	local unit = math.min(scope.size.width, scope.size.height) / 24
	local left = (scope.size.width - 24 * unit) / 2
	local top = (scope.size.height - 24 * unit) / 2
	local function point(x, y) return { x = left + x * unit, y = top + y * unit } end
	local function line(x1, y1, x2, y2)
		scope:drawLine({ color = theme.color.on_surface,
			start = point(x1, y1), finish = point(x2, y2),
			stroke_width = 2 * unit, cap = canvas.STROKE_CAP.ROUND })
	end
	scope:drawRoundRect({
		color = theme.color.on_surface, top_left = point(3, 5),
		size = { width = 18 * unit, height = 16 * unit },
		corner_radius = { x = 2 * unit, y = 2 * unit },
		style = canvas.DRAW_STYLE.STROKE, stroke_width = 2 * unit,
	})
	line(3, 9, 21, 9)
	line(8, 3, 8, 6)
	line(16, 3, 16, 6)
	local levels = { 0.3, 1, 0.55, 1, 0.55, 0.3, 0.3, 0.55 }
	for row = 0, 1 do
		for column = 0, 3 do
			scope:drawRect({
				color = theme.color.on_surface, alpha = levels[row * 4 + column + 1],
				top_left = point(4.5 + column * 4, 11.5 + row * 5),
				size = { width = 3 * unit, height = 3 * unit },
			})
		end
	end
end)
