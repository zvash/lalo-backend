package comms.search.internal.web;

import java.util.List;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"items"})
record SearchIndexesResponse(List<SearchIndexResponse> items) {}
