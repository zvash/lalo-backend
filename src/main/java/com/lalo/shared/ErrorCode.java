package com.lalo.shared;

/**
 * Each module implements this with its own enum.
 */
public interface ErrorCode {
    String code();

    int httpStatus();
}
