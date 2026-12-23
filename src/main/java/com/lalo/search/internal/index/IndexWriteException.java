package com.lalo.search.internal.index;

/** The engine rejected a document for good. Carries only the engine's error type: its reason can quote text. */
public class IndexWriteException extends RuntimeException {
    public IndexWriteException(String type) {
        super("The search engine rejected a document: " + type);
    }
}
