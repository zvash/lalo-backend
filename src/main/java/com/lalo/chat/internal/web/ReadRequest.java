package com.lalo.chat.internal.web;

import jakarta.validation.constraints.*;
import tools.jackson.core.*;
import tools.jackson.databind.*;
import tools.jackson.databind.annotation.JsonDeserialize;

record ReadRequest(
        @NotNull @Min(0) @JsonDeserialize(using = StrictLong.class)
        Long lastReadSeq) {
    // Reject coercion of strings and decimals, and report overflow against this field.
    static final class StrictLong extends ValueDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                var value = parser.getBigIntegerValue();
                if (value.bitLength() <= 63) return value.longValue();
            }
            return context.reportInputMismatch(Long.class, "Use a whole number.");
        }
    }
}
