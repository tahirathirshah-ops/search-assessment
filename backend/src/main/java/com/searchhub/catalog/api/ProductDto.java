package com.searchhub.catalog.api;

import com.searchhub.catalog.domain.Category;
import com.searchhub.catalog.domain.ProductDocument;

public record ProductDto(
        String id,
        String name,
        Category category,
        int priceCents
) {
    public static ProductDto from(ProductDocument doc) {
        return new ProductDto(doc.id(), doc.name(), doc.category(), doc.priceCents());
    }
}
