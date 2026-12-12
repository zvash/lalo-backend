package com.lalo.shared;

/**
 * Unpadded base64url of a small JSON position record (TRD §9.1). Include a unique tie-breaker and
 * validate the version, expected sort and bounds in the record constructor.
 *
 * <p>Cursors are unsigned. Include only non-sensitive sort values. Apply the caller's current access
 * and query filters on every page, independently of the position.
 */
public interface CursorCodec {
    String encode(Object position);

    /** Throws {@link ApiException} with VALIDATION_FAILED on field {@code cursor} for an invalid position. */
    <P> P decode(String cursor, Class<P> positionType);
}
