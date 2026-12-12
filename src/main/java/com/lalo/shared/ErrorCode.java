package com.lalo.shared;

/**
 * Each module implements this with its own enum.
 */
public interface ErrorCode {
    /** Stable upper-snake-case identifier that clients use for translation. */
    String code();

    int httpStatus();

    /** A short, fixed title in simple English. */
    String title();
}
