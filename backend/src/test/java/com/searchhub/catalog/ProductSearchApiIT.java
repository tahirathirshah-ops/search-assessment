package com.searchhub.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchhub.catalog.domain.Category;
import com.searchhub.catalog.domain.ProductDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ProductSearchApiIT {

    private static final String COLLECTION = "products";
    private static final Set<String> PUBLIC_FIELDS = Set.of("id", "name", "category", "priceCents");

    @Container
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", () -> MONGO.getReplicaSetUrl("catalog"));
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void seedCollection() {
        mongoTemplate.dropCollection(COLLECTION);

        mongoTemplate.indexOps(COLLECTION).createIndex(
                new Index()
                        .on("active", Sort.Direction.ASC)
                        .on("nameKey", Sort.Direction.ASC)
                        .on("_id", Sort.Direction.ASC)
                        .named("idx_active_nameKey_id")
        );
        mongoTemplate.indexOps(COLLECTION).createIndex(
                new Index()
                        .on("active", Sort.Direction.ASC)
                        .on("category", Sort.Direction.ASC)
                        .on("nameKey", Sort.Direction.ASC)
                        .on("_id", Sort.Direction.ASC)
                        .named("idx_active_category_nameKey_id")
        );

        List<ProductDocument> docs = new ArrayList<>();
        docs.add(doc("FIX-001", "Alpha Drill", Category.TOOLS, 10000, true));
        docs.add(doc("FIX-002", "Alpha Drill", Category.TOOLS, 12000, true));
        docs.add(doc("FIX-003", "Alpha Driver", Category.TOOLS, 15000, true));
        docs.add(doc("FIX-004", "Alpha Hidden", Category.TOOLS, 9900, false));
        docs.add(doc("FIX-005", "A+B Adapter", Category.ELECTRONICS, 2500, true));
        docs.add(doc("FIX-006", "AB Adapter", Category.ELECTRONICS, 2900, true));
        docs.add(doc("FIX-007", "Alpha Notebook", Category.OFFICE, 1200, true));

        Category[] categories = Category.values();
        for (int i = 1; i <= 25; i++) {
            String padded = String.format("%05d", i);
            docs.add(doc(
                    "ITEM-" + padded,
                    "Item " + padded,
                    categories[(i - 1) % categories.length],
                    500 + ((i * 37) % 25000),
                    i % 20 != 0
            ));
        }

        mongoTemplate.insertAll(docs);
    }

    @Test
    void a3_trimmedUppercasePrefixAndCategoryReturnOrderedActiveFixtures() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("q", " ALPHA ")
                        .param("category", "TOOLS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn();

        assertEquals(List.of("FIX-001", "FIX-002", "FIX-003"), itemIds(result));
    }

    @Test
    void a4_literalPlusMatchesOnlyFix005AndRegexWildcardMatchesNothing() throws Exception {
        MvcResult plusResult = mockMvc.perform(get("/api/products/search")
                        .param("q", "A+B"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn();

        assertEquals(List.of("FIX-005"), itemIds(plusResult));

        MvcResult wildcardResult = mockMvc.perform(get("/api/products/search")
                        .param("q", ".*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andReturn();

        assertEquals(List.of(), itemIds(wildcardResult));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[", "(", "\\", "^", "$", "a.c", "a|b", "?"})
    void regexMetacharactersAreTreatedLiterallyAndMatchNothing(String rawQ) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("q", rawQ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andReturn();

        assertEquals(List.of(), itemIds(result));
    }

    @Test
    void eightyOneSpacesQueryAndBlankCategoryMatchAllActiveProducts() throws Exception {
        MvcResult baseline = mockMvc.perform(get("/api/products/search"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(30))
                .andReturn();
        List<String> expectedIds = itemIds(baseline);

        MvcResult spacesQ = mockMvc.perform(get("/api/products/search")
                        .param("q", " ".repeat(81)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(30))
                .andReturn();
        assertEquals(expectedIds, itemIds(spacesQ));

        MvcResult blankCategory = mockMvc.perform(get("/api/products/search")
                        .param("category", "   "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(30))
                .andReturn();
        assertEquals(expectedIds, itemIds(blankCategory));
    }

    @Test
    void a5_officeCategoryWithAlphaReturnsOnlyFix007() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("category", "OFFICE")
                        .param("q", "alpha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn();

        assertEquals(List.of("FIX-007"), itemIds(result));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TO", "tools", "Office", "UNKNOWN"})
    void a5_invalidCategoryReturns400(String category) throws Exception {
        mockMvc.perform(get("/api/products/search")
                        .param("category", category))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isString());
    }

    @Test
    void a6_paginationReturnsExactSlicesAndEmptyOutOfRangePage() throws Exception {
        MvcResult page0 = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha")
                        .param("category", "TOOLS")
                        .param("size", "2")
                        .param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();
        assertEquals(List.of("FIX-001", "FIX-002"), itemIds(page0));

        MvcResult page1 = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha")
                        .param("category", "TOOLS")
                        .param("size", "2")
                        .param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();
        assertEquals(List.of("FIX-003"), itemIds(page1));

        MvcResult page2 = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha")
                        .param("category", "TOOLS")
                        .param("size", "2")
                        .param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();
        assertEquals(List.of(), itemIds(page2));
    }

    @ParameterizedTest
    @MethodSource("invalidQueryParams")
    void a7_invalidInputReturns400(String paramName, String paramValue) throws Exception {
        mockMvc.perform(get("/api/products/search")
                        .param(paramName, paramValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isString());
    }

    static Stream<Arguments> invalidQueryParams() {
        return Stream.of(
                Arguments.of("page", "-1"),
                Arguments.of("page", "1001"),
                Arguments.of("page", "abc"),
                Arguments.of("page", ""),
                Arguments.of("size", "0"),
                Arguments.of("size", "101"),
                Arguments.of("size", "abc"),
                Arguments.of("size", ""),
                Arguments.of("q", "a".repeat(81))
        );
    }

    @Test
    void a7_noMatchesReturnsZeroTotalAndZeroTotalPages() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("q", "no-such-product"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andReturn();

        assertEquals(List.of(), itemIds(result));
    }

    @Test
    void responseItemsContainOnlyPublicFields() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha")
                        .param("category", "TOOLS"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString()).get("items");
        assertEquals(3, items.size());
        for (JsonNode item : items) {
            Set<String> keys = new HashSet<>();
            item.fieldNames().forEachRemaining(keys::add);
            assertEquals(PUBLIC_FIELDS, keys);
        }
    }

    @Test
    void inactiveFix004NeverAppearsForAnyQuery() throws Exception {
        MvcResult allActive = mockMvc.perform(get("/api/products/search")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(30))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn();
        List<String> allIds = itemIds(allActive);
        assertFalse(allIds.contains("FIX-004"));
        assertFalse(allIds.contains("ITEM-00020"));

        MvcResult alphaAllCategories = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andReturn();
        assertEquals(List.of("FIX-001", "FIX-002", "FIX-003", "FIX-007"), itemIds(alphaAllCategories));

        MvcResult exactHidden = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha hidden"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andReturn();
        assertEquals(List.of(), itemIds(exactHidden));
    }

    @Test
    void duplicateAlphaDrillNamesSortDeterministicallyByIdAscending() throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            MvcResult result = mockMvc.perform(get("/api/products/search")
                            .param("q", "alpha drill"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(2))
                    .andExpect(jsonPath("$.items[0].priceCents").value(10000))
                    .andExpect(jsonPath("$.items[1].priceCents").value(12000))
                    .andReturn();

            assertEquals(List.of("FIX-001", "FIX-002"), itemIds(result));
        }
    }

    @Test
    void tieBreakerOrdersByIdEvenWithoutCompoundIndex() throws Exception {
        mongoTemplate.dropCollection(COLLECTION);
        mongoTemplate.insert(doc("FIX-002", "Alpha Drill", Category.TOOLS, 12000, true));
        mongoTemplate.insert(doc("FIX-001", "Alpha Drill", Category.TOOLS, 10000, true));

        MvcResult result = mockMvc.perform(get("/api/products/search")
                        .param("q", "alpha drill"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].priceCents").value(10000))
                .andExpect(jsonPath("$.items[1].priceCents").value(12000))
                .andReturn();

        assertEquals(List.of("FIX-001", "FIX-002"), itemIds(result));
    }

    @Test
    void defaultBroadQueryPagesDeterministicallyOverActiveItems() throws Exception {
        MvcResult page0 = mockMvc.perform(get("/api/products/search"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(30))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();

        List<String> expectedPage0 = new ArrayList<>(List.of(
                "FIX-005", "FIX-006", "FIX-001", "FIX-002", "FIX-003", "FIX-007"
        ));
        for (int i = 1; i <= 14; i++) {
            expectedPage0.add(String.format("ITEM-%05d", i));
        }
        assertEquals(expectedPage0, itemIds(page0));

        MvcResult page1 = mockMvc.perform(get("/api/products/search")
                        .param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(30))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();

        List<String> expectedPage1 = new ArrayList<>();
        for (int i = 15; i <= 25; i++) {
            if (i != 20) {
                expectedPage1.add(String.format("ITEM-%05d", i));
            }
        }
        assertEquals(expectedPage1, itemIds(page1));
    }

    private static ProductDocument doc(String id, String name, Category category, int priceCents, boolean active) {
        return new ProductDocument(id, name, name.trim().toLowerCase(Locale.ROOT), category, priceCents, active);
    }

    private List<String> itemIds(MvcResult result) throws Exception {
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString()).get("items");
        List<String> ids = new ArrayList<>();
        for (JsonNode item : items) {
            ids.add(item.get("id").asText());
        }
        return ids;
    }
}
