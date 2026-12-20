package com.searchhub.catalog.service;

import com.searchhub.catalog.api.ProductDto;
import com.searchhub.catalog.api.ProductSearchResponse;
import com.searchhub.catalog.domain.ProductDocument;
import com.searchhub.catalog.domain.SearchQuery;
import com.searchhub.catalog.domain.SearchQueryParser;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ProductSearchService {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.asc("nameKey"), Sort.Order.asc("_id"));

    private final MongoTemplate mongoTemplate;

    public ProductSearchService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public ProductSearchResponse search(SearchQuery searchQuery) {
        Criteria criteria = Criteria.where("active").is(true);

        if (searchQuery.category() != null) {
            criteria = criteria.and("category").is(searchQuery.category());
        }

        if (!searchQuery.prefix().isEmpty()) {
            String prefix = searchQuery.prefix();
            Optional<String> upperBound = SearchQueryParser.upperBound(prefix);
            if (upperBound.isPresent()) {
                criteria = criteria.and("nameKey").gte(prefix).lt(upperBound.get());
            } else {
                criteria = criteria.and("nameKey").gte(prefix);
            }
        }

        long total = mongoTemplate.count(Query.query(criteria), ProductDocument.class);

        Query pageQuery = Query.query(criteria)
                .with(DEFAULT_SORT)
                .skip(searchQuery.skip())
                .limit(searchQuery.size());

        List<ProductDto> items = mongoTemplate.find(pageQuery, ProductDocument.class)
                .stream()
                .map(ProductDto::from)
                .toList();

        int totalPages = SearchQueryParser.totalPages(total, searchQuery.size());
        return new ProductSearchResponse(items, searchQuery.page(), searchQuery.size(), total, totalPages);
    }
}
