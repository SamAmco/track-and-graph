local core = require("tng.core")
local strings = require("strings")

-- Match GraphStatDurationSpinner's preset order and calendar-based periods.
local M = {}
M.presets = {
	{ id = "ALL_DATA", label = strings.all_data },
	{ id = "A_DAY", label = strings.a_day, period = core.PERIOD.DAY },
	{ id = "A_WEEK", label = strings.a_week, period = core.PERIOD.WEEK },
	{ id = "A_MONTH", label = strings.a_month, period = core.PERIOD.MONTH },
	{ id = "THREE_MONTHS", label = strings.three_months, period = core.PERIOD.MONTH, period_multiplier = 3 },
	{ id = "SIX_MONTHS", label = strings.six_months, period = core.PERIOD.MONTH, period_multiplier = 6 },
	{ id = "A_YEAR", label = strings.a_year, period = core.PERIOD.YEAR },
}

M.units = {
	{ id = "SECONDS", label = strings.seconds, period = core.DURATION.SECOND },
	{ id = "MINUTES", label = strings.minutes, period = core.DURATION.MINUTE },
	{ id = "HOURS", label = strings.hours, period = core.DURATION.HOUR },
	{ id = "DAYS", label = strings.days, period = core.PERIOD.DAY },
	{ id = "WEEKS", label = strings.weeks, period = core.PERIOD.WEEK },
	{ id = "MONTHS", label = strings.months, period = core.PERIOD.MONTH },
	{ id = "YEARS", label = strings.years, period = core.PERIOD.YEAR },
}

function M.unit(id)
	for _, unit in ipairs(M.units) do if unit.id == id then return unit end end
end

function M.quantity(text)
	if type(text) ~= "string" or not text:match("^%d+$") then return nil end
	local number = tonumber(text)
	-- core.shift's period multiplier is an Android Int, as for native calendar periods.
	if number and number >= 0 and number <= 2147483647 then return number end
end

function M.selected(state)
	if state.sample_size == "CUSTOM" then
		local custom = state.custom_sample_size
		local unit = custom and M.unit(custom.unit)
		local quantity = custom and M.quantity(tostring(custom.quantity))
		if unit and quantity then return { period = unit.period, period_multiplier = quantity } end
	else
		for _, preset in ipairs(M.presets) do
			if preset.id == state.sample_size then return preset end
		end
	end
end

function M.label(custom)
	local unit = custom and M.unit(custom.unit)
	if not unit then return strings.custom end
	local label = {}
	for language, format in pairs(strings.sample_amount) do
		if type(format) == "string" then
			label[language] = string.format(format, tostring(custom.quantity), unit.label[language] or unit.label.en)
		end
	end
	return label
end

return M
