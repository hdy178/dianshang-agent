package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.model.ProductModels.SkuDetails;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.portal.agent.local.LocalCatalogData.LocalProduct;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class LocalProductCatalogAdapter implements ProductCatalogPort {

    private final Clock clock;

    public LocalProductCatalogAdapter(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<ProductSummary> search(ProductSearchCriteria criteria) {
        Objects.requireNonNull(criteria, "criteria");
        String keyword = criteria.keyword() == null ? "" : criteria.keyword().strip().toLowerCase(Locale.ROOT);
        Comparator<LocalProduct> comparator = comparator(criteria.sort());
        long offset = (long) criteria.page() * criteria.size();
        return LocalCatalogData.PRODUCTS.stream()
                .filter(product -> matchesKeyword(product, keyword))
                .filter(product -> criteria.brandId() == null || criteria.brandId() == product.brandId())
                .filter(product -> criteria.categoryId() == null || criteria.categoryId() == product.categoryId())
                .filter(product -> within(product.price(), criteria.minPrice(), criteria.maxPrice()))
                .sorted(comparator)
                .skip(offset)
                .limit(criteria.size())
                .map(this::summary)
                .toList();
    }

    private static boolean matchesKeyword(LocalProduct product, String keyword) {
        if (keyword.isEmpty()
                || product.name().toLowerCase(Locale.ROOT).contains(keyword)
                || product.category().toLowerCase(Locale.ROOT).contains(keyword)) {
            return true;
        }
        return switch ((int) product.categoryId()) {
            case 7 -> containsAny(keyword, "电脑", "笔记本", "开发本", "laptop", "notebook");
            case 8 -> containsAny(keyword, "手机", "电话", "phone", "mobile");
            case 9 -> containsAny(keyword, "椅子", "办公椅", "chair");
            default -> false;
        };
    }

    private static boolean containsAny(String keyword, String... aliases) {
        for (String alias : aliases) {
            if (keyword.contains(alias)) return true;
        }
        return false;
    }

    @Override
    public List<ProductDetails> details(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) return List.of();
        LinkedHashSet<Long> ordered = new LinkedHashSet<>();
        for (Long id : productIds) {
            if (id != null && id > 0 && ordered.size() < 8) ordered.add(id);
        }
        List<ProductDetails> result = new ArrayList<>();
        for (Long id : ordered) find(id).ifPresent(product -> result.add(details(product)));
        return List.copyOf(result);
    }

    LocalProduct requireProduct(long productId, long skuId) {
        LocalProduct product = find(productId).orElseThrow(() ->
                AgentApplicationException.notFound("LOCAL_PRODUCT_NOT_FOUND"));
        if (product.skuId() != skuId || product.stock() < 1) {
            throw AgentApplicationException.notFound("LOCAL_SKU_NOT_AVAILABLE");
        }
        return product;
    }

    private Optional<LocalProduct> find(long productId) {
        return LocalCatalogData.PRODUCTS.stream().filter(item -> item.productId() == productId).findFirst();
    }

    private ProductSummary summary(LocalProduct product) {
        return new ProductSummary(product.productId(), product.name(), product.category(),
                product.price(), "/local/products/" + product.productId() + ".jpg", product.stock() > 0);
    }

    private ProductDetails details(LocalProduct product) {
        SkuDetails sku = new SkuDetails(product.skuId(), "LOCAL-" + product.skuId(),
                product.attributes().entrySet().stream()
                        .map(entry -> entry.getKey() + ":" + entry.getValue())
                        .reduce((left, right) -> left + "," + right).orElse(""),
                product.price(), product.stock());
        return new ProductDetails(product.productId(), product.name(),
                product.category() + "·本地确定性商品", List.of(sku), product.attributes(), clock.instant());
    }

    private static boolean within(BigDecimal price, BigDecimal minimum, BigDecimal maximum) {
        return (minimum == null || price.compareTo(minimum) >= 0)
                && (maximum == null || price.compareTo(maximum) <= 0);
    }

    private static Comparator<LocalProduct> comparator(ProductSort sort) {
        ProductSort safe = sort == null ? ProductSort.RELEVANCE : sort;
        return switch (safe) {
            case PRICE_ASC -> Comparator.comparing(LocalProduct::price)
                    .thenComparingLong(LocalProduct::productId);
            case PRICE_DESC -> Comparator.comparing(LocalProduct::price).reversed()
                    .thenComparingLong(LocalProduct::productId);
            case NEWEST -> Comparator.comparingLong(LocalProduct::productId).reversed();
            case SALES -> Comparator.comparingInt(LocalProduct::stock).reversed()
                    .thenComparingLong(LocalProduct::productId);
            case RELEVANCE -> Comparator.comparingLong(LocalProduct::productId);
        };
    }
}
