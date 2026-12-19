package com.searchhub.catalog.domain;

public record SearchQuery(
        String prefix,
        Category category,
        int page,
        int size
) {
    public long skip() {
        return (long) page * size;
    }
}
