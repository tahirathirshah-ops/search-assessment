package com.searchhub.catalog.domain;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "products")
public record ProductDocument(
        @Id String id,
        String name,
        String nameKey,
        Category category,
        int priceCents,
        boolean active
) {
}
