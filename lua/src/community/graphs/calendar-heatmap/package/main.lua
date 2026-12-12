local graph = require("tng.graph")
local data = require("data")
local configuration = require("configuration")
local renderer = require("renderer")
local strings = require("strings")

return {
	id = "calendar-heatmap",
	sort_priority = 1.5,
	version = "5.0.2",
	title = strings.title,
	icon = require("icon"),
	purpose = graph.TYPE,
	type = graph.GRAPH_TYPE.CUSTOM,
	prepare_data = data,
	render_graph = renderer,
	render_configuration = configuration,
}
