package com.macro.mall.agent.domain.model;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public record AgentEvent(long conversationId, long messageId, long sequence,
                         AgentEventType type, String traceId, Map<String, Object> data,
                         String errorCode, Instant occurredAt) {

    private static final Map<String, FieldType> ROOT_SCHEMA = Map.ofEntries(
            Map.entry("text", FieldType.STRING),
            Map.entry("delta", FieldType.STRING),
            Map.entry("artifactType", FieldType.STRING),
            Map.entry("artifactId", FieldType.STRING),
            Map.entry("toolName", FieldType.STRING),
            Map.entry("toolStatus", FieldType.STRING),
            Map.entry("status", FieldType.STRING),
            Map.entry("errorCode", FieldType.STRING),
            Map.entry("message", FieldType.STRING),
            Map.entry("toolCallId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("durationMs", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("latencyMs", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("count", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("resultCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("inputCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("outputCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("cacheHit", FieldType.BOOLEAN));
    private static final Map<String, FieldType> PRODUCT_SCHEMA = Map.ofEntries(
            Map.entry("productId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("skuId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("stock", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("name", FieldType.STRING),
            Map.entry("subtitle", FieldType.STRING),
            Map.entry("imageUrl", FieldType.STRING),
            Map.entry("price", FieldType.NUMBER),
            Map.entry("score", FieldType.NUMBER),
            Map.entry("inStock", FieldType.BOOLEAN));
    private static final Map<String, FieldType> COMPARISON_SCHEMA = Map.ofEntries(
            Map.entry("leftProductId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("rightProductId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("winnerProductId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("dimensionCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("summary", FieldType.STRING));
    private static final Map<String, FieldType> ACTION_SCHEMA = Map.ofEntries(
            Map.entry("pendingActionId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("productId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("skuId", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("quantity", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("actionType", FieldType.STRING),
            Map.entry("status", FieldType.STRING),
            Map.entry("expiresAt", FieldType.STRING),
            Map.entry("displayName", FieldType.STRING));
    private static final Map<String, FieldType> USAGE_SCHEMA = Map.ofEntries(
            Map.entry("inputCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("outputCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("totalCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("cachedCount", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("inputTokens", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("outputTokens", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("totalTokens", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("durationMs", FieldType.NON_NEGATIVE_INTEGER),
            Map.entry("cacheHit", FieldType.BOOLEAN));

    public AgentEvent {
        data = sanitizeData(data);
    }

    private static Map<String, Object> sanitizeData(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String key = entry.getKey();
            if (key == null || isSensitiveKey(key)) {
                continue;
            }
            Object value = sanitizeValue(key, entry.getValue());
            if (value != null) {
                sanitized.put(key, value);
            }
        }
        return Map.copyOf(sanitized);
    }

    private static Object sanitizeValue(String key, Object value) {
        FieldType rootFieldType = ROOT_SCHEMA.get(key);
        if (rootFieldType != null) {
            return rootFieldType.accepts(value) ? value : null;
        }
        if ("products".equals(key)) {
            return sanitizeProducts(value);
        }
        if ("comparison".equals(key)) {
            return sanitizeObject(value, COMPARISON_SCHEMA);
        }
        if ("action".equals(key)) {
            return sanitizeObject(value, ACTION_SCHEMA);
        }
        if ("usage".equals(key)) {
            return sanitizeObject(value, USAGE_SCHEMA);
        }
        return null;
    }

    private static List<Map<String, Object>> sanitizeProducts(Object value) {
        if (!(value instanceof Iterable<?> products)) {
            return null;
        }
        List<Map<String, Object>> sanitized = new ArrayList<>();
        boolean sourceHadItem = false;
        for (Object product : products) {
            sourceHadItem = true;
            Map<String, Object> safeProduct = sanitizeObject(product, PRODUCT_SCHEMA);
            if (safeProduct != null) {
                sanitized.add(safeProduct);
            }
        }
        if (sanitized.isEmpty()) {
            return sourceHadItem ? null : List.of();
        }
        return List.copyOf(sanitized);
    }

    private static Map<String, Object> sanitizeObject(Object value, Map<String, FieldType> schema) {
        if (!(value instanceof Map<?, ?> source)) {
            return null;
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String key) || isSensitiveKey(key)) {
                continue;
            }
            FieldType fieldType = schema.get(key);
            if (fieldType != null && fieldType.accepts(entry.getValue())) {
                sanitized.put(key, entry.getValue());
            }
        }
        return sanitized.isEmpty() ? null : Map.copyOf(sanitized);
    }

    private static boolean isSensitiveKey(String key) {
        String normalized = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return normalized.equals("reasoning")
                || normalized.equals("chainofthought")
                || normalized.equals("apikey")
                || normalized.equals("token")
                || normalized.equals("authorization")
                || normalized.equals("password")
                || normalized.equals("secret")
                || normalized.equals("prompt");
    }

    private enum FieldType {
        STRING {
            @Override
            boolean accepts(Object value) {
                return value instanceof String;
            }
        },
        NON_NEGATIVE_INTEGER {
            @Override
            boolean accepts(Object value) {
                return isNonNegativeInteger(value);
            }
        },
        BOOLEAN {
            @Override
            boolean accepts(Object value) {
                return value instanceof Boolean;
            }
        },
        NUMBER {
            @Override
            boolean accepts(Object value) {
                return isFiniteNumber(value);
            }
        };

        abstract boolean accepts(Object value);
    }

    private static boolean isNonNegativeInteger(Object value) {
        if (value instanceof Byte number) {
            return number >= 0;
        }
        if (value instanceof Short number) {
            return number >= 0;
        }
        if (value instanceof Integer number) {
            return number >= 0;
        }
        if (value instanceof Long number) {
            return number >= 0;
        }
        if (value instanceof BigInteger number) {
            return number.signum() >= 0;
        }
        if (value instanceof BigDecimal number) {
            return number.signum() >= 0 && number.stripTrailingZeros().scale() <= 0;
        }
        if (value instanceof Float number) {
            return Float.isFinite(number) && number >= 0 && number == Math.rint(number);
        }
        if (value instanceof Double number) {
            return Double.isFinite(number) && number >= 0 && number == Math.rint(number);
        }
        return false;
    }

    private static boolean isFiniteNumber(Object value) {
        if (!(value instanceof Number)) {
            return false;
        }
        if (value instanceof Float number) {
            return Float.isFinite(number);
        }
        if (value instanceof Double number) {
            return Double.isFinite(number);
        }
        return true;
    }
}
