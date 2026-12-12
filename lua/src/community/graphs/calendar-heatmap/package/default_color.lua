local core = require("tng.core")

-- Alternate warm and cool palette tokens for distinguishable neighbouring sources.
local colors = {
	core.COLOR.RED_DARK, core.COLOR.BLUE, core.COLOR.ORANGE_DARK, core.COLOR.BLUE_NAVY,
	core.COLOR.YELLOW, core.COLOR.GREEN_DARK, core.COLOR.BLUE_SKY, core.COLOR.RED,
	core.COLOR.BLUE_DARK, core.COLOR.ORANGE, core.COLOR.GREEN_LIGHT, core.COLOR.BLUE_LIGHT,
}

return function(index)
	return colors[(index - 1) % #colors + 1]
end
