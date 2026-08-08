package com.macro.mall.portal.agent;

import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.portal.domain.PmsPortalProductDetail;
import com.macro.mall.portal.service.PmsPortalProductService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalProductCatalogAdapter implements ProductCatalogPort {

    private static final int MAX_DETAIL_IDS = 8;
    private static final Map<ProductSort, Integer> MALL_SORTS = Map.of(
            ProductSort.RELEVANCE, 0,
            ProductSort.NEWEST, 1,
            ProductSort.SALES, 2,
            ProductSort.PRICE_ASC, 3,
            ProductSort.PRICE_DESC, 4);

    private final PmsPortalProductService products;
    private final AgentClock clock;

    public PortalProductCatalogAdapter(PmsPortalProductService products, AgentClock clock) {
        this.products = Objects.requireNonNull(products, "products");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<ProductSummary> search(ProductSearchCriteria criteria) {
        Objects.requireNonNull(criteria, "criteria");
        Integer mallSort = MALL_SORTS.get(Objects.requireNonNull(criteria.sort(), "sort"));
        List<PmsProduct> result = products.search(criteria.keyword(), criteria.brandId(),
                criteria.categoryId(), criteria.page(), criteria.size(), mallSort);
        if (result == null || result.isEmpty()) {
            return List.of();
        }
        return result.stream()
                .filter(Objects::nonNull)
                .filter(product -> withinPrice(product.getPrice(), criteria.minPrice(),
                        criteria.maxPrice()))
                .map(PortalProductMapper::summary)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<ProductDetails> details(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long productId : productIds) {
            if (productId != null && productId > 0 && uniqueIds.size() < MAX_DETAIL_IDS) {
                uniqueIds.add(productId);
            }
        }
        List<ProductDetails> result = new ArrayList<>(uniqueIds.size());
        for (Long productId : uniqueIds) {
            PmsPortalProductDetail detail = loadDetail(productId);
            ProductDetails mapped = PortalProductMapper.details(detail, clock.now());
            if (mapped != null) {
                result.add(mapped);
            }
        }
        return List.copyOf(result);
    }

    private PmsPortalProductDetail loadDetail(Long productId) {
        try {
            return products.detail(productId);
        } catch (NullPointerException missingProduct) {
            // The legacy service dereferences the product before checking a missing primary key.
            // Treat that narrow legacy absence signal like its equivalent null result; other
            // persistence and connectivity exceptions still propagate to the Agent boundary.
            return null;
        }
    }

    private static boolean withinPrice(BigDecimal price, BigDecimal minimum, BigDecimal maximum) {
        if (price == null) {
            return minimum == null && maximum == null;
        }
        return (minimum == null || price.compareTo(minimum) >= 0)
                && (maximum == null || price.compareTo(maximum) <= 0);
    }
}
