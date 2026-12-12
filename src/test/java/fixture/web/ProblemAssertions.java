package fixture.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

public final class ProblemAssertions {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private ProblemAssertions() {}

    public static String assertProblem(ResponseEntity<String> response, int status, String expectedJson) {
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        var actual = (ObjectNode) JSON.readTree(response.getBody());
        var traceId = actual.remove("traceId").asString();
        assertThat(traceId).matches("[0-9a-f]{32}");
        assertThat(actual).isEqualTo(JSON.readTree(expectedJson));
        return traceId;
    }
}
