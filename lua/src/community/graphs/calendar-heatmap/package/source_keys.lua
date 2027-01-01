local M = {}

function M.create(state)
	state.next_source_key = state.next_source_key + 1
	return "source_" .. state.next_source_key
end

-- Older saved graphs bound inputs by position, then by numeric card ID.
-- Resolve both before the first edit, including when preparing an unopened graph.
function M.saved(state, index)
	local key = state.sources[index].key
	if state.feature_inputs_initialized then key = index end
	if type(key) == "string" then return key end
	return "source_" .. (key or index)
end

return M
