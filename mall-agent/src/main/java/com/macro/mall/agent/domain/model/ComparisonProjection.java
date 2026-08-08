package com.macro.mall.agent.domain.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Versioned, allowlisted comparison shape shared by persistence and SSE. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ComparisonProjection(
        String schemaVersion,
        List<Product> products,
        List<String> dimensions,
        List<Row> rows,
        List<Long> missingProductIds,
        String observedAt,
        String summary) {

    public static final String SCHEMA_VERSION = "v1";
    private static final int MAX_PRODUCTS = 4;
    private static final int MAX_DIMENSIONS = 10;
    private static final int MAX_TEXT = 200;

    public ComparisonProjection {
        if (!SCHEMA_VERSION.equals(schemaVersion) || products == null || dimensions == null
                || rows == null || missingProductIds == null || products.size() > MAX_PRODUCTS
                || dimensions.size() > MAX_DIMENSIONS || rows.size() > MAX_DIMENSIONS
                || missingProductIds.size() > 8 || !safeInstant(observedAt)
                || !isSafeText(summary, 300)) {
            throw new IllegalArgumentException("Invalid comparison projection");
        }
        products = List.copyOf(products);
        dimensions = List.copyOf(dimensions);
        rows = List.copyOf(rows);
        missingProductIds = List.copyOf(missingProductIds);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("schemaVersion", schemaVersion);
        value.put("products", products.stream().map(Product::toMap).toList());
        value.put("dimensions", dimensions);
        value.put("rows", rows.stream().map(Row::toMap).toList());
        value.put("missingProductIds", missingProductIds);
        value.put("observedAt", observedAt);
        value.put("summary", summary);
        return Map.copyOf(value);
    }

    public static ComparisonProjection from(Object source) {
        if (!(source instanceof Map<?, ?> map)
                || !SCHEMA_VERSION.equals(string(map, "schemaVersion"))) {
            return null;
        }
        List<Product> products = products(map.get("products"));
        List<String> dimensions = strings(map.get("dimensions"), MAX_DIMENSIONS, 64);
        List<Row> rows = rows(map.get("rows"));
        List<Long> missing = positiveLongs(map.get("missingProductIds"), 8);
        String observedAt = string(map, "observedAt");
        String summary = string(map, "summary");
        if (products == null || dimensions == null || rows == null || missing == null) {
            return null;
        }
        try {
            return new ComparisonProjection(SCHEMA_VERSION, products, dimensions, rows,
                    missing, observedAt, summary);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public static boolean isSafeText(String value, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            return false;
        }
        String normalized = value.replaceAll("[^A-Za-z0-9]", "")
                .toLowerCase(Locale.ROOT);
        String lower = value.toLowerCase(Locale.ROOT);
        return !normalized.contains("memberid") && !normalized.contains("userid")
                && !normalized.contains("reasoning") && !normalized.contains("chainofthought")
                && !normalized.contains("prompt") && !normalized.contains("apikey")
                && !normalized.contains("authorization") && !normalized.contains("password")
                && !normalized.contains("secret") && !normalized.equals("token")
                && !lower.contains("bearer ")
                && !lower.matches(".*[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}.*");
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Product(long productId, String name, BigDecimal price, boolean inStock) {
        public Product {
            if (productId < 1 || !isSafeText(name, MAX_TEXT)
                    || price != null && price.signum() < 0) {
                throw new IllegalArgumentException("Invalid comparison product");
            }
            if (price != null) price = normalizedDecimal(price);
        }

        Map<String, Object> toMap() {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("productId", productId);
            value.put("name", name);
            if (price != null) value.put("price", price);
            value.put("inStock", inStock);
            return Map.copyOf(value);
        }
    }

    public record Row(String dimension, List<Value> values) {
        public Row {
            if (!isSafeText(dimension, 64) || values == null || values.size() > MAX_PRODUCTS) {
                throw new IllegalArgumentException("Invalid comparison row");
            }
            values = List.copyOf(values);
        }

        Map<String, Object> toMap() {
            return Map.of("dimension", dimension,
                    "values", values.stream().map(Value::toMap).toList());
        }
    }

    public record Value(long productId, Object value) {
        public Value {
            if (productId < 1 || !safeScalar(value)) {
                throw new IllegalArgumentException("Invalid comparison value");
            }
            if (value instanceof Number number) {
                value = normalizedDecimal(new BigDecimal(number.toString()));
            }
        }

        Map<String, Object> toMap() {
            return Map.of("productId", productId, "value", value);
        }
    }

    private static List<Product> products(Object source) {
        if (!(source instanceof Iterable<?> iterable)) return null;
        List<Product> result = new ArrayList<>();
        for (Object item : iterable) {
            if (!(item instanceof Map<?, ?> map) || result.size() >= MAX_PRODUCTS) return null;
            Long productId = positiveLong(map.get("productId"));
            String name = string(map, "name");
            BigDecimal price = decimal(map.get("price"));
            Object inStock = map.get("inStock");
            if (productId == null || name == null || !(inStock instanceof Boolean available)) {
                return null;
            }
            try {
                result.add(new Product(productId, name, price, available));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return List.copyOf(result);
    }

    private static List<Row> rows(Object source) {
        if (!(source instanceof Iterable<?> iterable)) return null;
        List<Row> result = new ArrayList<>();
        for (Object item : iterable) {
            if (!(item instanceof Map<?, ?> map) || result.size() >= MAX_DIMENSIONS) return null;
            String dimension = string(map, "dimension");
            List<Value> values = values(map.get("values"));
            if (dimension == null || values == null) return null;
            try {
                result.add(new Row(dimension, values));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return List.copyOf(result);
    }

    private static List<Value> values(Object source) {
        if (!(source instanceof Iterable<?> iterable)) return null;
        List<Value> result = new ArrayList<>();
        for (Object item : iterable) {
            if (!(item instanceof Map<?, ?> map) || result.size() >= MAX_PRODUCTS) return null;
            Long productId = positiveLong(map.get("productId"));
            if (productId == null) return null;
            try {
                result.add(new Value(productId, map.get("value")));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return List.copyOf(result);
    }

    private static List<String> strings(Object source, int maximum, int maxLength) {
        if (!(source instanceof Iterable<?> iterable)) return null;
        List<String> result = new ArrayList<>();
        for (Object item : iterable) {
            if (!(item instanceof String text) || result.size() >= maximum
                    || !isSafeText(text, maxLength)) return null;
            result.add(text);
        }
        return List.copyOf(result);
    }

    private static List<Long> positiveLongs(Object source, int maximum) {
        if (!(source instanceof Iterable<?> iterable)) return null;
        List<Long> result = new ArrayList<>();
        for (Object item : iterable) {
            Long value = positiveLong(item);
            if (value == null || result.size() >= maximum) return null;
            result.add(value);
        }
        return List.copyOf(result);
    }

    private static String string(Map<?, ?> map, String key) {
        return map.get(key) instanceof String value ? value : null;
    }

    private static Long positiveLong(Object value) {
        if (!(value instanceof Number number)) return null;
        BigDecimal decimal = decimal(number);
        if (decimal == null || decimal.signum() <= 0 || decimal.stripTrailingZeros().scale() > 0
                || decimal.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) return null;
        return decimal.longValue();
    }

    private static BigDecimal decimal(Object value) {
        if (!(value instanceof Number number)) return null;
        try {
            BigDecimal decimal = new BigDecimal(number.toString());
            return decimal.signum() >= 0 ? normalizedDecimal(decimal) : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static BigDecimal normalizedDecimal(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0 ? normalized.setScale(0) : normalized;
    }

    private static boolean safeScalar(Object value) {
        if (value instanceof String text) return isSafeText(text, MAX_TEXT);
        if (value instanceof Boolean) return true;
        return decimal(value) != null;
    }

    private static boolean safeInstant(String value) {
        if (!isSafeText(value, 80)) return false;
        try {
            Instant.parse(value);
            return true;
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }
}
