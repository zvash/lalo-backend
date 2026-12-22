package com.lalo.search.internal.index;

/** Live USER messages of one UTC day. The version sum also shows missed edits (Q4). */
public record DayTotal(long messages, long versions) {}
