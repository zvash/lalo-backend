package comms.identity.internal.token;

import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Decodes tokens of realm comms-ops for /ops/v1 only (TRD 12.1). Not a JwtDecoder bean, so the end-user chain,
 *  springdoc and tests keep exactly one. */
public record OperatorTokens(JwtDecoder decoder) {}
