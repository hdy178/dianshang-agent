package com.macro.mall.agent.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ProductModels {

    public enum ProductSort {
        RELEVANCE,
        NEWEST,
        SALES,
        PRICE_ASC,
        PRICE_DESC
    }

    public record ProductSearchCriteria(
            String keyword, Long brandId, Long categoryId,
            BigDecimal minPrice, BigDecimal maxPrice,
            ProductSort sort, int page, int size) {

        public ProductSearchCriteria {
            if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
                throw new IllegalArgumentException("minPrice must not exceed maxPrice");
            }
            if (page < 0 || size < 1 || size > 20) {
                throw new IllegalArgumentException("page/size outside allowed range");
            }
        }
    }

    public record ProductSummary(Long productId, String name, String subtitle,
                                 BigDecimal price, String imageUrl, boolean inStock) {
    }

    public record ProductDetails(Long productId, String name, String description,
                                 List<SkuDetails> skus, Map<String, String> attributes,
                                 Instant observedAt) {
    }

    public record SkuDetails(Long skuId, String skuCode, String specification,
                             BigDecimal price, int stock) {
    }

    private ProductModels() {
    }
}
