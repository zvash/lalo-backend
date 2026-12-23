package com.lalo.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.search.internal.index.IndexKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The two JSON definitions on a real node with analysis-icu (TRD 11.1, 11.2). Milestone 17 tests the queries. */
class SearchIndexDefinitionIT extends SearchFixture {

    @ParameterizedTest
    @CsvSource({"members, 2", "messages, 6"})
    @DisplayName("TRD 11.1: shards, refresh interval, required routing and strict mapping")
    void settings(String key, int shards) {
        var kind = IndexKind.valueOf(key.toUpperCase(java.util.Locale.ROOT));
        var name = index(kind);
        var definition = engine.call("GET", "/" + name, null).get(name);
        assertThat(definition.at("/settings/index/number_of_shards").asString()).isEqualTo("" + shards);
        assertThat(definition.at("/settings/index/refresh_interval").asString()).isEqualTo("1s");
        assertThat(definition.at("/mappings/dynamic").asString()).isEqualTo("strict");
        assertThat(definition.at("/mappings/_routing/required").asBoolean()).isTrue();
        assertThat(definition.get("aliases").propertyNames()).containsExactly(kind.alias());
        engine.call("PUT", "/" + name + "/_doc/no-routing", "{}", 400);
    }

    @ParameterizedTest
    @DisplayName("SRC-06: one word has one form in Persian, Arabic, German, Turkish and French spelling")
    @CsvSource({
        "كتاب, کتاب", // Arabic and Persian kaf
        "علي, علی", // Arabic and Persian yeh
        "می\u200cروم, میروم", // zero-width non-joiner
        "Straße, strasse",
        "Müller, muller",
        "İstanbul, istanbul",
        "Élève, eleve"
    })
    void sameToken(String one, String other) {
        var index = index(IndexKind.MESSAGES);
        assertThat(engine.tokens(index, "body", one)).hasSize(1).isEqualTo(engine.tokens(index, "body", other));
        var members = index(IndexKind.MEMBERS);
        assertThat(engine.tokens(members, "nickname", one)).isEqualTo(engine.tokens(members, "nickname", other));
    }

    @Test
    void englishStemsInTheirOwnField() {
        var index = index(IndexKind.MESSAGES);
        assertThat(engine.tokens(index, "body.en", "The team's meetings")).contains("team", "meet");
        assertThat(engine.tokens(index, "body", "meetings")).containsExactly("meetings");
    }

    @Test
    @DisplayName("SRC-10: names match from their start, usernames also from each part, emails by local part")
    void memberPrefixes() {
        var index = index(IndexKind.MEMBERS);
        assertThat(engine.tokens(index, "username.prefix", "Mehmet.Kaya")).contains("m", "mehmet.k", "mehmet.kaya");
        assertThat(engine.tokens(index, "username.part", "Mehmet.Kaya")).contains("mehmet", "ka", "kaya");
        assertThat(engine.tokens(index, "nickname.prefix", "محمد کایا")).contains("مح", "محمد", "کا");
        assertThat(engine.tokens(index, "email.prefix", "Mehmet@acme.test"))
                .contains("meh", "mehmet")
                .noneMatch(token -> token.contains("acme"));
    }
}
