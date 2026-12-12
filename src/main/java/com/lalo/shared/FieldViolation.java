package com.lalo.shared;

/** A public field path, a stable reason code and a short message that omits the rejected value. */
public record FieldViolation(String field, String reason, String message) {}
