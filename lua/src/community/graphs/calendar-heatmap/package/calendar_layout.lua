-- Shared by the root sizing pass and the measured canvas drawing pass.
return function(width, density, font_scale, show_year)
	-- Weekday labels share the tile height. Allow a full bodySmall line (16sp).
	local tile = math.max(1, math.floor(14 * density), math.ceil(16 * font_scale * density))
	local step = tile + 1
	local label_width = math.ceil(34 * font_scale * density)
	local label_gap = math.ceil(6 * density)
	local weeks = math.max(0, math.floor((width - label_width - label_gap + 1) / step))
	if weeks == 0 then return nil end
	local label_height = math.ceil(18 * font_scale * density)
	local header = label_height * (show_year and 2 or 1)
	return {
		tile = tile, step = step, label_width = label_width, label_gap = label_gap,
		weeks = weeks, header = header, label_height = label_height, height = header + 7 * step - 1,
	}
end
