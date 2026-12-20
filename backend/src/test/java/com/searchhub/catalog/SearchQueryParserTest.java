package com.searchhub.catalog;

import com.searchhub.catalog.domain.Category;
import com.searchhub.catalog.domain.InvalidSearchException;
import com.searchhub.catalog.domain.SearchQuery;
import com.searchhub.catalog.domain.SearchQueryParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SearchQueryParserTest {

    @Test
    void defaultsWhenAllParametersOmitted() {
        SearchQuery query = SearchQueryParser.parse(null, null, null, null);
        assertEquals("", query.prefix());
        assertNull(query.category());
        assertEquals(0, query.page());
        assertEquals(20, query.size());
    }

    @Test
    void normalizesQueryWithTrimAndLocaleRootLowercase() {
        SearchQuery query = SearchQueryParser.parse("  ALPHA  ", null, null, null);
        assertEquals("alpha", query.prefix());
    }

    @Test
    void preservesRegexMetacharactersLiterally() {
        assertEquals("a+b", SearchQueryParser.parse("A+B", null, null, null).prefix());
        assertEquals(".*", SearchQueryParser.parse(".*", null, null, null).prefix());
        assertEquals("a[0]\\", SearchQueryParser.parse("a[0]\\", null, null, null).prefix());
    }

    @Test
    void enforcesQueryMaxLengthAfterTrim() {
        String exactly80 = "a".repeat(80);
        assertEquals(exactly80, SearchQueryParser.parse("  " + exactly80 + "  ", null, null, null).prefix());

        String eightyOneSpaces = " ".repeat(81);
        assertEquals("", SearchQueryParser.parse(eightyOneSpaces, null, null, null).prefix());

        String eightyOne = "a".repeat(81);
        assertThrows(InvalidSearchException.class, () -> SearchQueryParser.parse(eightyOne, null, null, null));
    }

    @Test
    void acceptsBlankOrExactCaseSensitiveCategory() {
        assertNull(SearchQueryParser.parse(null, "", null, null).category());
        assertNull(SearchQueryParser.parse(null, "   ", null, null).category());
        assertEquals(Category.TOOLS, SearchQueryParser.parse(null, " TOOLS ", null, null).category());
        assertEquals(Category.OFFICE, SearchQueryParser.parse(null, "OFFICE", null, null).category());
        assertEquals(Category.ELECTRONICS, SearchQueryParser.parse(null, "ELECTRONICS", null, null).category());
    }

    @ParameterizedTest
    @ValueSource(strings = {"TO", "tools", "Office", "UNKNOWN"})
    void rejectsInvalidCategory(String rawCategory) {
        assertThrows(InvalidSearchException.class, () -> SearchQueryParser.parse(null, rawCategory, null, null));
    }

    @Test
    void acceptsPageAndSizeBoundaryValues() {
        SearchQuery min = SearchQueryParser.parse(null, null, "0", "1");
        assertEquals(0, min.page());
        assertEquals(1, min.size());

        SearchQuery max = SearchQueryParser.parse(null, null, "1000", "100");
        assertEquals(1000, max.page());
        assertEquals(100, max.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "-1", "+1", "\u0663", "1001", "abc", "1.5"})
    void rejectsInvalidPage(String rawPage) {
        assertThrows(InvalidSearchException.class, () -> SearchQueryParser.parse(null, null, rawPage, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "-1", "+1", "\u0663", "101", "abc", "2.5"})
    void rejectsInvalidSize(String rawSize) {
        assertThrows(InvalidSearchException.class, () -> SearchQueryParser.parse(null, null, null, rawSize));
    }

    @Test
    void acceptsLeadingZeroAsciiDigits() {
        SearchQuery query = SearchQueryParser.parse(null, null, "01", "01");
        assertEquals(1, query.page());
        assertEquals(1, query.size());
    }

    @Test
    void computesUpperBoundByCodePoint() {
        assertEquals(Optional.empty(), SearchQueryParser.upperBound(""));
        assertEquals(Optional.of("alphb"), SearchQueryParser.upperBound("alpha"));
        assertEquals(Optional.of("a+c"), SearchQueryParser.upperBound("a+b"));
        // Supplementary character U+1F600 (😀) increments to U+1F601 (😁)
        assertEquals(Optional.of("a\uD83D\uDE01"), SearchQueryParser.upperBound("a\uD83D\uDE00"));
        // U+D7FF skips the UTF-16 surrogate range (D800..DFFF) to U+E000
        assertEquals(Optional.of("\uE000"), SearchQueryParser.upperBound("\uD7FF"));
        // Trailing U+10FFFF carries over to previous code point
        assertEquals(Optional.of("b"), SearchQueryParser.upperBound("a\uDBFF\uDFFF"));
        // All U+10FFFF has no finite upper bound
        assertEquals(Optional.empty(), SearchQueryParser.upperBound("\uDBFF\uDFFF"));
    }

    @Test
    void computesTotalPages() {
        assertEquals(0, SearchQueryParser.totalPages(0, 20));
        assertEquals(2, SearchQueryParser.totalPages(3, 2));
        assertEquals(2, SearchQueryParser.totalPages(4, 2));
        assertEquals(2375, SearchQueryParser.totalPages(47500, 20));
    }
}
