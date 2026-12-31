package comms.search.internal.web;

import comms.search.internal.SearchErrorCode;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.SearchUnavailableException;
import comms.search.internal.rebuild.IndexLifecycle;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.NotIdempotent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** TRD 9.2, Operations API. The operator filter chain checks the comms-ops token and role before this class. */
@RestController
@RequestMapping("/ops/v1/search/indexes")
class SearchOperationsController {
    private final IndexLifecycle lifecycle;

    SearchOperationsController(IndexLifecycle lifecycle) {
        this.lifecycle = lifecycle;
    }

    @Operation(operationId = "listSearchIndexes", summary = "Show the search indexes and their rebuilds")
    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @GetMapping
    SearchIndexesResponse list() {
        return new SearchIndexesResponse(
                lifecycle.all().stream().map(SearchIndexResponse::of).toList());
    }

    @Operation(
            operationId = "rebuildSearchIndex",
            summary = "Rebuild one search index from PostgreSQL",
            description = "Searches keep using the current version until the new one is complete.")
    @ApiResponse(responseCode = "202", description = "The rebuild runs.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "503",
            description = "Search is not available right now. Try again later.",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @NotIdempotent(reason = "A repeated request returns the rebuild that already runs (TRD 11.4).")
    @PostMapping("/{index}/rebuild")
    ResponseEntity<SearchIndexResponse> rebuild(@PathVariable String index) {
        var kind = Arrays.stream(IndexKind.values())
                .filter(candidate -> candidate.key().equals(index))
                .findFirst()
                .orElseThrow(() -> new ApiException(CommonErrorCode.NOT_FOUND));
        try {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(SearchIndexResponse.of(lifecycle.start(kind)));
        } catch (SearchUnavailableException unavailable) {
            throw new ApiException(SearchErrorCode.SEARCH_UNAVAILABLE);
        }
    }
}
