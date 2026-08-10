package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductAttributeValue;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.portal.domain.PmsPortalProductDetail;
import com.macro.mall.portal.service.PmsPortalProductService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortalProductCatalogAdapterTest {

    private static final Instant NOW = Instant.parse("2026-08-09T08:00:00Z");

    @Mock
    private PmsPortalProductService products;

    private PortalProductCatalogAdapter adapter;

    @BeforeEach
    void setUp() {
        AgentClock clock = () -> NOW;
        adapter = new PortalProductCatalogAdapter(products, clock);
    }

    @Test
    void forwardsCriteriaAndUsesFrozenSortMapping() {
        Map<ProductSort, Integer> expectedSorts = Map.of(
                ProductSort.RELEVANCE, 0,
                ProductSort.NEWEST, 1,
                ProductSort.SALES, 2,
                ProductSort.PRICE_ASC, 3,
                ProductSort.PRICE_DESC, 4);
        PmsProduct matched = product(90L, "Java laptop", new BigDecimal("6999.00"), 5);
        when(products.search("Java laptop", 5L, 7L, 3, 19, 0)).thenReturn(List.of(matched));
        when(products.search("Java laptop", 5L, 7L, 3, 19, 1)).thenReturn(List.of(matched));
        when(products.search("Java laptop", 5L, 7L, 3, 19, 2)).thenReturn(List.of(matched));
        when(products.search("Java laptop", 5L, 7L, 3, 19, 3)).thenReturn(List.of(matched));
        when(products.search("Java laptop", 5L, 7L, 3, 19, 4)).thenReturn(List.of(matched));

        expectedSorts.forEach((sort, mallSort) -> adapter.search(new ProductSearchCriteria(
                "Java laptop", 5L, 7L, null, null, sort, 2, 19)));

        expectedSorts.forEach((sort, mallSort) ->
                verify(products).search("Java laptop", 5L, 7L, 3, 19, mallSort));
    }

    @Test
    void appliesInclusivePriceBoundsNullSafelyAndPreservesMallOrder() {
        PmsProduct upper = product(1L, "Upper", new BigDecimal("7000.00"), 1);
        PmsProduct missing = product(2L, "Missing", null, 4);
        PmsProduct lower = product(3L, "Lower", new BigDecimal("5000.00"), 2);
        PmsProduct below = product(4L, "Below", new BigDecimal("4999.99"), 3);
        when(products.search("laptop", null, 7L, 1, 20, 3))
                .thenReturn(Arrays.asList(upper, null, missing, lower, below));

        List<ProductSummary> result = adapter.search(new ProductSearchCriteria(
                "laptop", null, 7L, new BigDecimal("5000"), new BigDecimal("7000"),
                ProductSort.PRICE_ASC, 0, 20));

        assertThat(result).extracting(ProductSummary::productId).containsExactly(1L, 3L);
        assertThat(result).allSatisfy(summary -> assertThat(summary.inStock()).isTrue());
    }

    @Test
    void nullMallSearchResultIsAnEmptyStableResult() {
        when(products.search(null, null, null, 1, 20, 0)).thenReturn(null);

        assertThat(adapter.search(new ProductSearchCriteria(
                null, null, null, null, null, ProductSort.RELEVANCE, 0, 20))).isEmpty();
    }

    @Test
    void searchFallsBackToModelTokenWhenWholePhraseMisses() {
        PmsProduct matched = product(88L, "Logitech Wireless Touch Keyboard K400", new BigDecimal("158.04"), 12);
        doReturn(List.of(), List.of(matched)).when(products)
                .search(anyString(), eq(null), eq(null), eq(1), eq(20), eq(0));

        List<ProductSummary> result = adapter.search(new ProductSearchCriteria(
                "Logitech wireless touch keyboard K400 purchase", null, null, null, null,
                ProductSort.RELEVANCE, 0, 20));

        assertThat(result).extracting(ProductSummary::productId).containsExactly(88L);
        InOrder order = inOrder(products);
        order.verify(products).search("Logitech wireless touch keyboard K400 purchase",
                null, null, 1, 20, 0);
        order.verify(products).search("K400", null, null, 1, 20, 0);
    }

    @Test
    void summaryMappingDoesNotExposeUnsafeImageAndRequiresUsableStock() {
        PmsProduct unsafe = product(1L, "Safe name", new BigDecimal("1.00"), 0);
        unsafe.setSubTitle("subtitle");
        unsafe.setPic("javascript:alert(1)");
        when(products.search(null, null, null, 1, 20, 0)).thenReturn(List.of(unsafe));

        ProductSummary summary = adapter.search(new ProductSearchCriteria(
                null, null, null, null, null, ProductSort.RELEVANCE, 0, 20)).get(0);

        assertThat(summary.imageUrl()).isNull();
        assertThat(summary.inStock()).isFalse();
        assertThat(summary.subtitle()).isEqualTo("subtitle");
    }

    @Test
    void summaryMappingAllowsTheControlledLocalCatalogImagePath() {
        PmsProduct local = product(2L, "Local image", new BigDecimal("6299.00"), 3);
        local.setPic("/local/products/2003.jpg");
        when(products.search("computer", null, null, 1, 8, 2)).thenReturn(List.of(local));

        ProductSummary summary = adapter.search(new ProductSearchCriteria(
                "computer", null, null, null, new BigDecimal("8000"),
                ProductSort.SALES, 0, 8)).get(0);

        assertThat(summary.imageUrl()).isEqualTo("/local/products/2003.jpg");
    }

    @Test
    void detailLookupKeepsFirstOrderDeduplicatesAndCapsAtEightPositiveIds() {
        List<Long> requested = Arrays.asList(null, -1L, 4L, 4L, 2L, 0L, 9L, 8L, 7L, 6L,
                5L, 3L, 1L, 10L);
        for (long id : List.of(4L, 2L, 9L, 8L, 7L, 6L, 5L, 3L)) {
            when(products.detail(id)).thenReturn(id == 9L ? null : detail(product(id, "P" + id,
                    new BigDecimal("10.00"), 1)));
        }

        List<ProductDetails> result = adapter.details(requested);

        assertThat(result).extracting(ProductDetails::productId)
                .containsExactly(4L, 2L, 8L, 7L, 6L, 5L, 3L);
        verify(products, never()).detail(null);
        verify(products, never()).detail(-1L);
        verify(products, never()).detail(0L);
        verify(products, never()).detail(1L);
        verify(products, never()).detail(10L);
    }

    @Test
    void nullOrEmptyDetailIdsDoNoWork() {
        assertThat(adapter.details(null)).isEmpty();
        assertThat(adapter.details(List.of())).isEmpty();
        verify(products, never()).detail(anyLong());
    }

    @Test
    void mapsSafeTypedDetailSkuStockAndDeterministicBoundedAttributes() {
        PmsProduct product = product(11L, "Developer Laptop", new BigDecimal("6899"), 9);
        product.setDescription("portable workstation");
        PmsPortalProductDetail detail = detail(product);
        PmsSkuStock normal = sku(101L, "SKU-101", "[{\"key\":\"RAM\",\"value\":\"32G\"}]",
                new BigDecimal("6899"), 10, 3);
        PmsSkuStock nullStock = sku(102L, "SKU-102", "<script>secret</script>",
                null, null, null);
        PmsSkuStock overLocked = sku(103L, "SKU-103", "gray", new BigDecimal("6999"), 2, 8);
        detail.setSkuStockList(Arrays.asList(normal, null, nullStock, overLocked));

        List<PmsProductAttribute> attributes = new ArrayList<>();
        List<PmsProductAttributeValue> values = new ArrayList<>();
        for (int i = 20; i >= 1; i--) {
            PmsProductAttribute attribute = new PmsProductAttribute();
            attribute.setId((long) i);
            attribute.setName(i == 2 ? "<b>unsafe</b>" : "attribute-" + i);
            attribute.setSort(i);
            attributes.add(attribute);
            PmsProductAttributeValue value = new PmsProductAttributeValue();
            value.setProductAttributeId((long) i);
            value.setValue(i == 3 ? "<img src=x>" : "value-" + i);
            values.add(value);
        }
        detail.setProductAttributeList(attributes);
        detail.setProductAttributeValueList(values);
        when(products.detail(11L)).thenReturn(detail);

        ProductDetails mapped = adapter.details(List.of(11L)).get(0);

        assertThat(mapped.observedAt()).isEqualTo(NOW);
        assertThat(mapped.skus()).hasSize(3);
        assertThat(mapped.skus()).extracting(sku -> sku.stock()).containsExactly(7, 0, 0);
        assertThat(mapped.skus().get(1).specification()).isNull();
        assertThat(mapped.attributes()).hasSizeLessThanOrEqualTo(16);
        assertThat(mapped.attributes()).doesNotContainKeys("<b>unsafe</b>", "attribute-3");
        assertThat(mapped.attributes().keySet()).containsExactly(
                "attribute-1", "attribute-4", "attribute-5", "attribute-6",
                "attribute-7", "attribute-8", "attribute-9", "attribute-10",
                "attribute-11", "attribute-12", "attribute-13", "attribute-14",
                "attribute-15", "attribute-16", "attribute-17", "attribute-18");
    }

    @Test
    void missingProductAndNullCollectionsAreSkippedOrMappedSafely() {
        PmsPortalProductDetail missingProduct = new PmsPortalProductDetail();
        PmsPortalProductDetail nullCollections = detail(product(2L, "P2", BigDecimal.ONE, 1));
        nullCollections.setSkuStockList(null);
        nullCollections.setProductAttributeList(null);
        nullCollections.setProductAttributeValueList(null);
        when(products.detail(1L)).thenReturn(missingProduct);
        when(products.detail(2L)).thenReturn(nullCollections);

        List<ProductDetails> result = adapter.details(List.of(1L, 2L));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).skus()).isEmpty();
        assertThat(result.get(0).attributes()).isEmpty();
    }

    @Test
    void unexpectedDetailNullDereferencePropagates() {
        NullPointerException failure = new NullPointerException("internal mapper failure");
        when(products.detail(1L)).thenThrow(failure);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> adapter.details(List.of(1L, 2L)))
                .isSameAs(failure);
    }

    private static PmsProduct product(Long id, String name, BigDecimal price, Integer stock) {
        PmsProduct product = new PmsProduct();
        product.setId(id);
        product.setName(name);
        product.setPrice(price);
        product.setStock(stock);
        product.setPic("https://cdn.example.test/" + id + ".png");
        return product;
    }

    private static PmsPortalProductDetail detail(PmsProduct product) {
        PmsPortalProductDetail detail = new PmsPortalProductDetail();
        detail.setProduct(product);
        detail.setSkuStockList(List.of());
        detail.setProductAttributeList(List.of());
        detail.setProductAttributeValueList(List.of());
        return detail;
    }

    private static PmsSkuStock sku(Long id, String code, String specification, BigDecimal price,
                                   Integer stock, Integer locked) {
        PmsSkuStock sku = new PmsSkuStock();
        sku.setId(id);
        sku.setSkuCode(code);
        sku.setSpData(specification);
        sku.setPrice(price);
        sku.setStock(stock);
        sku.setLockStock(locked);
        return sku;
    }
}
