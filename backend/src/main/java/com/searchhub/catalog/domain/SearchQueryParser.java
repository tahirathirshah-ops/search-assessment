package com.searchhub.catalog.domain;

import java.util.Locale;
import java.util.Optional;

public final class SearchQueryParser {

    public static final int MAX_QUERY_LENGTH = 80;
    public static final int DEFAULT_PAGE = 0;
    public static final int MIN_PAGE = 0;
    public static final int MAX_PAGE = 1000;
    public static final int DEFAULT_SIZE = 20;
    public static final int MIN_SIZE = 1;
    public static final int MAX_SIZE = 100;

    private SearchQueryParser() {
    }

    public static SearchQuery parse(String rawQ, String rawCategory, String rawPage, String rawSize) {
        String prefix = parseQuery(rawQ);
        Category category = parseCategory(rawCategory);
        int page = parseBoundedInt(rawPage, "page", DEFAULT_PAGE, MIN_PAGE, MAX_PAGE);
        int size = parseBoundedInt(rawSize, "size", DEFAULT_SIZE, MIN_SIZE, MAX_SIZE);
        return new SearchQuery(prefix, category, page, size);
    }

    public static Optional<String> upperBound(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return Optional.empty();
        }
        int end = prefix.length();
        while (end > 0) {
            int cp = prefix.codePointBefore(end);
            int charLen = Character.charCount(cp);
            if (cp < Character.MAX_CODE_POINT) {
                int next = cp == Character.MIN_SURROGATE - 1 ? Character.MAX_SURROGATE + 1 : cp + 1;
                return Optional.of(prefix.substring(0, end - charLen) + new String(Character.toChars(next)));
            }
            end -= charLen;
        }
        return Optional.empty();
    }

    public static int totalPages(long total, int size) {
        if (total <= 0) {
            return 0;
        }
        return (int) Math.ceilDiv(total, (long) size);
    }

    private static String parseQuery(String rawQ) {
        if (rawQ == null) {
            return "";
        }
        String trimmed = rawQ.trim();
        if (trimmed.length() > MAX_QUERY_LENGTH) {
            throw new InvalidSearchException("q must be at most " + MAX_QUERY_LENGTH + " characters after trimming");
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    private static Category parseCategory(String rawCategory) {
        if (rawCategory == null) {
            return null;
        }
        String trimmed = rawCategory.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Category.valueOf(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new InvalidSearchException("category must be one of TOOLS, OFFICE, ELECTRONICS");
        }
    }

    private static int parseBoundedInt(String raw, String name, int defaultValue, int min, int max) {
        if (raw == null) {
            return defaultValue;
        }
        if (!isAsciiDigits(raw)) {
            throw new InvalidSearchException(name + " must be an integer between " + min + " and " + max);
        }
        final int value;
        try {
            value = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new InvalidSearchException(name + " must be an integer between " + min + " and " + max);
        }
        if (value < min || value > max) {
            throw new InvalidSearchException(name + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static boolean isAsciiDigits(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
