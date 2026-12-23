package com.lalo.search.internal.query;

import com.lalo.shared.ApiException;
import com.lalo.shared.CursorCodec;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.OrgId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
class SearchCursors {
    static final Pattern DIGEST = Pattern.compile("[a-zA-Z0-9_-]{22}");
    private final CursorCodec codec;

    SearchCursors(CursorCodec codec) {
        this.codec = codec;
    }

    static String digest(Object... fields) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            for (var field : fields) {
                if (field == null) {
                    hash.update((byte) 0);
                    continue;
                }
                hash.update((byte) 1);
                var bytes = field.toString().getBytes(StandardCharsets.UTF_8);
                hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                hash.update(bytes);
            }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(hash.digest(), 16));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException invalid() {
        return ApiException.validation(
                List.of(new FieldViolation("cursor", "INVALID_FORMAT", "Start the search again.")));
    }

    String member(OrgId org, String text, MemberSortKey key) {
        return codec.encode(
                new MemberPosition(1, "members", org.value(), digest("members", text), key.score(), key.userId()));
    }

    MemberSortKey member(String cursor, OrgId org, String text) {
        var p = codec.decode(cursor, MemberPosition.class);
        if (!p.orgId().equals(org.value()) || !p.query().equals(digest("members", text))) throw invalid();
        return new MemberSortKey(p.score(), p.userId());
    }

    String message(OrgId org, MessageSort sort, String digest, MessageSortKey key) {
        return codec.encode(new MessagePosition(
                1,
                "messages",
                sort.name().toLowerCase(Locale.ROOT),
                org.value(),
                digest,
                key.score(),
                key.createdAt(),
                key.conversationId(),
                key.seq()));
    }
    // Shared rejects null constructor arguments. An explicit JSON null is valid only for a date score.
    private record WirePosition(
            int v,
            String kind,
            String sort,
            UUID orgId,
            String query,
            JsonNode score,
            long createdAt,
            UUID conversationId,
            long seq) {}

    MessageSortKey message(String cursor, OrgId org, MessageSort sort, String digest) {
        var wire = codec.decode(cursor, WirePosition.class);
        if (!wire.score().isNull() && !wire.score().isNumber()) throw invalid();
        try {
            var p = new MessagePosition(
                    wire.v(),
                    wire.kind(),
                    wire.sort(),
                    wire.orgId(),
                    wire.query(),
                    wire.score().isNull() ? null : wire.score().asDouble(),
                    wire.createdAt(),
                    wire.conversationId(),
                    wire.seq());
            if (!org.value().equals(p.orgId())
                    || !sort.name().toLowerCase(Locale.ROOT).equals(p.sort())
                    || !digest.equals(p.query())) throw invalid();
            return new MessageSortKey(p.score(), p.createdAt(), p.conversationId(), p.seq());
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }
}
