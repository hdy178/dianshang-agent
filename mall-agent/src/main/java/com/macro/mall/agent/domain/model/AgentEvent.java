package com.macro.mall.agent.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record AgentEvent(long conversationId, long messageId, long sequence,
                         AgentEventType type, String traceId, Map<String, Object> data,
                         String errorCode, Instant occurredAt) {

    private static final Set<String> SAFE_SCALAR_DATA_KEYS = Set.of(
            "text", "delta", "artifactType", "artifactId", "toolName", "toolStatus", "status",
            "toolCallId", "durationMs", "latencyMs", "cacheHit", "errorCode", "count",
            "resultCount", "message", "inputCount", "outputCount");
    private static final Set<String> PRODUCT_KEYS = Set.of(
            "productId", "skuId", "name", "subtitle", "price", "imageUrl", "inStock", "stock", "score");
    private static final Set<String> COMPARISON_KEYS = Set.of(
            "leftProductId", "rightProductId", "winnerProductId", "summary", "dimensionCount");
    private static final Set<String> ACTION_KEYS = Set.of(
            "actionType", "pendingActionId", "status", "expiresAt");
    private static final Set<String> USAGE_KEYS = Set.of(
            "inputCount", "outputCount", "totalCount", "cachedCount", "cacheHit", "durationMs");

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
        if (SAFE_SCALAR_DATA_KEYS.contains(key)) {
            return isSafeScalar(value) ? value : null;
        }
        if ("products".equals(key)) {
            return sanitizeProducts(value);
        }
        if ("comparison".equals(key)) {
            return sanitizeObject(value, COMPARISON_KEYS);
        }
        if ("action".equals(key)) {
            return sanitizeObject(value, ACTION_KEYS);
        }
        if ("usage".equals(key)) {
            return sanitizeObject(value, USAGE_KEYS);
        }
        return null;
    }

    private static List<Map<String, Object>> sanitizeProducts(Object value) {
        if (!(value instanceof Iterable<?> products)) {
            return null;
        }
        List<Map<String, Object>> sanitized = new ArrayList<>();
        for (Object product : products) {
            Map<String, Object> safeProduct = sanitizeObject(product, PRODUCT_KEYS);
            if (safeProduct != null) {
                sanitized.add(safeProduct);
            }
        }
        return List.copyOf(sanitized);
    }

    private static Map<String, Object> sanitizeObject(Object value, Set<String> allowedKeys) {
        if (!(value instanceof Map<?, ?> source)) {
            return null;
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String key)
                    || !allowedKeys.contains(key)
                    || isSensitiveKey(key)
                    || !isSafeScalar(entry.getValue())) {
                continue;
            }
            sanitized.put(key, entry.getValue());
        }
        return Map.copyOf(sanitized);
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

    private static boolean isSafeScalar(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean;
    }
}
