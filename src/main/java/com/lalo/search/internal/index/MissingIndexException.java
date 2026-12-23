package com.lalo.search.internal.index;

public class MissingIndexException extends RuntimeException {
    public MissingIndexException() {
        super("A search index version does not exist");
    }
}
