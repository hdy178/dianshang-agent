package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.model.ProductModels.SkuDetails;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductAttributeValue;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.portal.domain.PmsPortalProductDetail;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class PortalProductMapper {

    private static final int MAX_ATTRIBUTES = 16;
    private static final int MAX_NAME_LENGTH = 160;
    private static final int MAX_DESCRIPTION_LENGTH = 1_000;
    private static final int MAX_ATTRIBUTE_NAME_LENGTH = 64;
    private static final int MAX_ATTRIBUTE_VALUE_LENGTH = 256;
    private static final int MAX_SPECIFICATION_LENGTH = 512;
    private static final Pattern LOCAL_PRODUCT_IMAGE = Pattern.compile(
            "^/local/(?:products|catalog/amazon-2023)/[A-Za-z0-9][A-Za-z0-9_-]{0,100}\\.(?:jpe?g|png|webp)$",
            Pattern.CASE_INSENSITIVE);

    private PortalProductMapper() {
    }

    static ProductSummary summary(PmsProduct product) {
        if (!validId(product.getId())) {
            return null;
        }
        return new ProductSummary(product.getId(), safeText(product.getName(), MAX_NAME_LENGTH),
                safeText(product.getSubTitle(), MAX_DESCRIPTION_LENGTH), nonNegative(product.getPrice()),
                safeHttpUrl(product.getPic()), positive(product.getStock()));
    }

    static ProductDetails details(PmsPortalProductDetail source, Instant observedAt) {
        if (source == null || source.getProduct() == null
                || !validId(source.getProduct().getId())) {
            return null;
        }
        PmsProduct product = source.getProduct();
        return new ProductDetails(product.getId(), safeText(product.getName(), MAX_NAME_LENGTH),
                safeText(product.getDescription(), MAX_DESCRIPTION_LENGTH),
                mapSkus(source.getSkuStockList()), mapAttributes(source), observedAt);
    }

    private static List<SkuDetails> mapSkus(List<PmsSkuStock> stocks) {
        if (stocks == null || stocks.isEmpty()) {
            return List.of();
        }
        List<SkuDetails> result = new ArrayList<>(stocks.size());
        for (PmsSkuStock stock : stocks) {
            if (stock == null || !validId(stock.getId())) {
                continue;
            }
            result.add(new SkuDetails(stock.getId(), safeText(stock.getSkuCode(), 128),
                    safeText(stock.getSpData(), MAX_SPECIFICATION_LENGTH), nonNegative(stock.getPrice()),
                    availableStock(stock.getStock(), stock.getLockStock())));
        }
        return List.copyOf(result);
    }

    private static Map<String, String> mapAttributes(PmsPortalProductDetail source) {
        List<PmsProductAttribute> definitions = source.getProductAttributeList();
        List<PmsProductAttributeValue> values = source.getProductAttributeValueList();
        if (definitions == null || definitions.isEmpty() || values == null || values.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> valuesByAttribute = new LinkedHashMap<>();
        for (PmsProductAttributeValue value : values) {
            if (value == null || !validId(value.getProductAttributeId())) {
                continue;
            }
            String safeValue = safeText(value.getValue(), MAX_ATTRIBUTE_VALUE_LENGTH);
            if (safeValue != null) {
                valuesByAttribute.merge(value.getProductAttributeId(), safeValue,
                        (left, right) -> left.compareTo(right) <= 0 ? left : right);
            }
        }

        List<PmsProductAttribute> sorted = definitions.stream()
                .filter(attribute -> attribute != null && validId(attribute.getId()))
                .sorted(Comparator
                        .comparing(PmsProductAttribute::getSort,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PmsProductAttribute::getId))
                .toList();
        Map<String, String> result = new LinkedHashMap<>();
        for (PmsProductAttribute attribute : sorted) {
            if (result.size() >= MAX_ATTRIBUTES) {
                break;
            }
            String name = safeText(attribute.getName(), MAX_ATTRIBUTE_NAME_LENGTH);
            String value = valuesByAttribute.get(attribute.getId());
            if (name != null && value != null) {
                result.putIfAbsent(name, value);
            }
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(result));
    }

    private static int availableStock(Integer stock, Integer lockedStock) {
        if (stock == null || stock <= 0) {
            return 0;
        }
        long locked = lockedStock == null ? 0L : Math.max(0L, lockedStock.longValue());
        return (int) Math.max(0L, stock.longValue() - locked);
    }

    private static boolean positive(Integer value) {
        return value != null && value > 0;
    }

    private static boolean validId(Long value) {
        return value != null && value > 0;
    }

    private static BigDecimal nonNegative(BigDecimal value) {
        return value != null && value.signum() >= 0 ? value : null;
    }

    private static String safeText(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String normalized = value.strip();
        if (normalized.isEmpty() || normalized.length() > maxLength
                || normalized.indexOf('<') >= 0 || normalized.indexOf('>') >= 0
                || normalized.codePoints().anyMatch(Character::isISOControl)) {
            return null;
        }
        return normalized;
    }

    private static String safeHttpUrl(String value) {
        String normalized = safeText(value, 2_048);
        if (normalized == null) {
            return null;
        }
        if (LOCAL_PRODUCT_IMAGE.matcher(normalized).matches()) {
            return normalized;
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            return uri.getHost() != null
                    && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    ? uri.toASCIIString() : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
