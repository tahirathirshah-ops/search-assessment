package com.searchhub.catalog.api;

import com.searchhub.catalog.domain.SearchQuery;
import com.searchhub.catalog.domain.SearchQueryParser;
import com.searchhub.catalog.service.ProductSearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductSearchController {

    private final ProductSearchService productSearchService;

    public ProductSearchController(ProductSearchService productSearchService) {
        this.productSearchService = productSearchService;
    }

    @GetMapping("/search")
    public ProductSearchResponse search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size
    ) {
        SearchQuery searchQuery = SearchQueryParser.parse(q, category, page, size);
        return productSearchService.search(searchQuery);
    }
}
