package com.macro.mall.agent.domain.model;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record AgentEvent(long conversationId, long messageId, long sequence,
                         AgentEventType type, String traceId, Map<String, Object> data,
                         String errorCode, Instant occurredAt) {

    private static final Set<String> SAFE_DATA_KEYS = Set.of(
            "text", "delta", "artifactType", "artifactId", "toolName", "toolStatus",
            "durationMs", "latencyMs", "count", "inputCount", "outputCount", "errorCode");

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
            Object value = entry.getValue();
            if (key == null || !SAFE_DATA_KEYS.contains(key) || isSensitiveKey(key) || !isSafeValue(value)) {
                continue;
            }
            sanitized.put(key, value);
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
                || normalized.equals("secret");
    }

    private static boolean isSafeValue(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean;
    }
}
