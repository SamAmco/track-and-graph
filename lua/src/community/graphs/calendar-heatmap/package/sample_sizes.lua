local core = require("tng.core")
local strings = require("strings")

-- Match GraphStatDurationSpinner's preset order and calendar-based periods.
return {
	{ id = "ALL_DATA", label = strings.all_data },
	{ id = "A_DAY", label = strings.a_day, period = core.PERIOD.DAY },
	{ id = "A_WEEK", label = strings.a_week, period = core.PERIOD.WEEK },
	{ id = "A_MONTH", label = strings.a_month, period = core.PERIOD.MONTH },
	{ id = "THREE_MONTHS", label = strings.three_months, period = core.PERIOD.MONTH, period_multiplier = 3 },
	{ id = "SIX_MONTHS", label = strings.six_months, period = core.PERIOD.MONTH, period_multiplier = 6 },
	{ id = "A_YEAR", label = strings.a_year, period = core.PERIOD.YEAR },
}
