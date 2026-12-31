package comms;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SearchErrorCodesContractTests {
    @Test
    void searchErrors() {
        var paths = new tools.jackson.databind.json.JsonMapper()
                .readTree(new java.io.File("api/openapi.json"))
                .path("paths");
        for (var route : List.of("members", "messages")) {
            var responses = paths.path("/v1/workspaces/{workspaceId}/search/" + route)
                    .path("get")
                    .path("responses");
            for (var code :
                    Map.of("429", "RATE_LIMITED", "503", "SEARCH_UNAVAILABLE").entrySet()) {
                var response = responses.path(code.getKey());
                assertThat(response.path("description").asString("")).contains(code.getValue());
                assertThat(response.path("headers").has("Retry-After")).isTrue();
            }
        }
    }
}
