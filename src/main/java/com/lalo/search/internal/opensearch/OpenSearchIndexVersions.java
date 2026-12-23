package com.lalo.search.internal.opensearch;

import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexVersions;
import com.lalo.search.internal.index.SearchUnavailableException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.regex.Pattern;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch.generic.Requests;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class OpenSearchIndexVersions implements IndexVersions {
    private static final Logger log = LoggerFactory.getLogger(OpenSearchIndexVersions.class);

    private final EngineGate gate;
    private final OpenSearchClient client;

    OpenSearchIndexVersions(EngineGate gate, @Qualifier("searchAdministration") OpenSearchClient client) {
        this.gate = gate;
        this.client = client;
    }

    @Override
    public void ensure(IndexKind kind, int version) {
        if (!exists(kind.index(version))) {
            put(kind, version);
            log.warn("Search index {} was missing and is empty now. Run a rebuild to fill it.", kind.index(version));
        }
        var published = gate.call(() -> client.indices().getAlias(get -> get.index(kind.alias() + "-v*")))
                .result();
        boolean onlyThis = published.entrySet().stream()
                .allMatch(entry -> entry.getValue().aliases().containsKey(kind.alias())
                        == entry.getKey().equals(kind.index(version)));
        if (!onlyThis) publish(kind, version);
    }

    @Override
    public void create(IndexKind kind, int version) {
        if (exists(kind.index(version))) delete(kind.index(version));
        put(kind, version);
    }

    /** The exact JSON of src/main/resources/search is the reviewed definition (TRD 11.1, 11.2). */
    private void put(IndexKind kind, int version) {
        var response = gate.call(() -> client.generic()
                .execute(Requests.builder()
                        .method("PUT")
                        .endpoint("/" + kind.index(version))
                        .json(definition(kind))
                        .build()));
        try (response) {
            // Another instance may have created the same version first.
            var body = response.getBody().map(b -> b.bodyAsString()).orElse("");
            if (response.getStatus() >= 300 && !body.contains("resource_already_exists_exception"))
                throw new IllegalStateException("Cannot create a search index: HTTP " + response.getStatus());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    static String definition(IndexKind kind) {
        try {
            return new ClassPathResource("search/" + kind.alias() + ".json").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException missing) {
            throw new UncheckedIOException(missing);
        }
    }

    @Override
    public void refresh(IndexKind kind, int version) {
        var response = gate.call(() -> client.indices().refresh(refresh -> refresh.index(kind.index(version))));
        if (response.shards().failed() != 0)
            throw new SearchUnavailableException("The search index refresh did not finish");
    }

    /** Both actions apply together, so a search never sees zero or two versions. */
    @Override
    public void publish(IndexKind kind, int version) {
        var response = gate.call(() -> client.indices().updateAliases(update -> update.actions(action -> action.remove(
                        remove -> remove.index(kind.alias() + "-v*").alias(kind.alias())))
                .actions(action ->
                        action.add(add -> add.index(kind.index(version)).alias(kind.alias())))));
        if (!response.acknowledged()) throw new SearchUnavailableException("The alias change was not confirmed");
    }

    @Override
    public void retireOthers(IndexKind kind, Set<Integer> keep) {
        var names = gate.call(() -> client.indices().get(get -> get.index(kind.alias() + "-v*")))
                .result()
                .keySet();
        var version = Pattern.compile(Pattern.quote(kind.alias()) + "-v([0-9]{1,9})");
        for (var name : names) {
            var match = version.matcher(name);
            if (match.matches() && !keep.contains(Integer.valueOf(match.group(1)))) delete(name);
        }
    }

    private boolean exists(String index) {
        return gate.call(() -> client.indices().exists(exists -> exists.index(index)))
                .value();
    }

    private void delete(String index) {
        gate.call(() -> client.indices().delete(delete -> delete.index(index).ignoreUnavailable(true)));
    }
}
