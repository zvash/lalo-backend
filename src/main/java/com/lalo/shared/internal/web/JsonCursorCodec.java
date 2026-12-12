package com.lalo.shared.internal.web;

import static tools.jackson.databind.DeserializationFeature.*;

import com.lalo.shared.CursorCodec;
import com.lalo.shared.CursorQuery;
import java.util.Base64;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TokenStreamFactory;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

@Component
class JsonCursorCodec implements CursorCodec {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    // Cursor positions have a fixed shape, even when the public API accepts extra request fields.
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
                    .disable(TokenStreamFactory.Feature.CHARSET_DETECTION)
                    .build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(
                    FAIL_ON_UNKNOWN_PROPERTIES,
                    FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    FAIL_ON_NULL_CREATOR_PROPERTIES,
                    FAIL_ON_NULL_FOR_PRIMITIVES,
                    FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(ACCEPT_FLOAT_AS_INT)
            .withCoercionConfig(
                    LogicalType.Textual, config -> config.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                            .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                            .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    @Override
    public String encode(Object position) {
        var cursor = ENCODER.encodeToString(JSON.writeValueAsBytes(position));
        if (cursor.length() > CursorQuery.MAX_CURSOR_LENGTH) {
            throw new IllegalArgumentException("Cursor position is too large");
        }
        return cursor;
    }

    @Override
    public <P> P decode(String cursor, Class<P> positionType) {
        if (cursor.isEmpty() || cursor.length() > CursorQuery.MAX_CURSOR_LENGTH) {
            throw ValidationErrors.invalid("cursor");
        }
        try {
            var bytes = Base64.getUrlDecoder().decode(cursor);
            // The JDK decoder accepts padding and non-zero unused bits.
            if (!ENCODER.encodeToString(bytes).equals(cursor)) {
                throw ValidationErrors.invalid("cursor");
            }
            var position = JSON.readValue(bytes, positionType);
            if (position == null) {
                throw ValidationErrors.invalid("cursor");
            }
            return position;
        } catch (IllegalArgumentException | JacksonException invalid) {
            throw ValidationErrors.invalid("cursor");
        }
    }
}
