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
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalProductCatalogAdapter implements ProductCatalogPort {

    private static final int MAX_DETAIL_IDS = 8;
    private static final Pattern SEARCH_TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9]+|[\\p{IsHan}]+");
    private static final Set<String> SEARCH_NOISE_TOKENS = Set.of(
            "购买", "下单", "推荐", "想要", "需要", "帮我", "看看", "一下", "一个", "一款", "商品", "产品", "买");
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
        List<String> keywords = searchKeywords(criteria.keyword());
        if (keywords.isEmpty()) {
            keywords = Collections.singletonList(null);
        }
        for (String keyword : keywords) {
            List<PmsProduct> result = products.search(keyword, criteria.brandId(),
                    criteria.categoryId(), Math.addExact(criteria.page(), 1), criteria.size(),
                    mallSort);
            if (result == null || result.isEmpty()) {
                continue;
            }
            List<ProductSummary> mapped = result.stream()
                    .filter(Objects::nonNull)
                    .filter(product -> withinPrice(product.getPrice(), criteria.minPrice(),
                            criteria.maxPrice()))
                    .map(PortalProductMapper::summary)
                    .filter(Objects::nonNull)
                    .toList();
            if (!mapped.isEmpty()) {
                return mapped;
            }
        }
        return List.of();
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
            PmsPortalProductDetail detail = products.detail(productId);
            ProductDetails mapped = PortalProductMapper.details(detail, clock.now());
            if (mapped != null) {
                result.add(mapped);
            }
        }
        return List.copyOf(result);
    }

    private static boolean withinPrice(BigDecimal price, BigDecimal minimum, BigDecimal maximum) {
        if (price == null) {
            return minimum == null && maximum == null;
        }
        return (minimum == null || price.compareTo(minimum) >= 0)
                && (maximum == null || price.compareTo(maximum) <= 0);
    }

    private static List<String> searchKeywords(String keyword) {
        if (keyword == null) {
            return List.of();
        }
        String trimmed = keyword.strip();
        if (trimmed.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> variants = new LinkedHashSet<>();
        variants.add(trimmed);

        List<String> tokens = SEARCH_TOKEN_PATTERN.matcher(trimmed).results()
                .map(match -> match.group().strip())
                .filter(token -> !token.isBlank())
                .filter(token -> !SEARCH_NOISE_TOKENS.contains(token))
                .collect(Collectors.toList());
        String normalized = String.join(" ", tokens).strip();
        if (!normalized.isEmpty()) {
            variants.add(normalized);
        }
        tokens.stream()
                .sorted((left, right) -> {
                    int leftScore = tokenScore(left);
                    int rightScore = tokenScore(right);
                    if (leftScore != rightScore) {
                        return Integer.compare(rightScore, leftScore);
                    }
                    int lengthCompare = Integer.compare(right.length(), left.length());
                    return lengthCompare != 0 ? lengthCompare : left.compareTo(right);
                })
                .forEach(variants::add);
        return List.copyOf(variants);
    }

    private static int tokenScore(String token) {
        if (token == null) {
            return 0;
        }
        boolean hasLetter = token.chars().anyMatch(Character::isLetter);
        boolean hasDigit = token.chars().anyMatch(Character::isDigit);
        if (hasLetter && hasDigit) {
            return 3;
        }
        if (hasDigit) {
            return 2;
        }
        if (token.chars().allMatch(ch -> Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN)) {
            return 1;
        }
        return 0;
    }
}
