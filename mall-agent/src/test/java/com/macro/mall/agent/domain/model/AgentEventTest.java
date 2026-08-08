package com.macro.mall.agent.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentEventTest {

    @Test
    void preservesOnlySupportedSafeEventData() {
        AgentEvent event = eventWith(Map.of(
                "text", "已找到匹配商品",
                "artifactType", "PRODUCT_CARD",
                "status", "COMPLETED",
                "toolCallId", "call-1",
                "durationMs", 42L,
                "resultCount", 3,
                "count", 3,
                "cacheHit", true,
                "message", "已完成",
                "errorCode", "UPSTREAM_TIMEOUT"));

        assertThat(event.data()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "text", "已找到匹配商品",
                "artifactType", "PRODUCT_CARD",
                "status", "COMPLETED",
                "toolCallId", "call-1",
                "durationMs", 42L,
                "resultCount", 3,
                "count", 3,
                "cacheHit", true,
                "message", "已完成",
                "errorCode", "UPSTREAM_TIMEOUT"));
    }

    @Test
    void stripsSensitiveFieldsRegardlessOfCaseOrNesting() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("delta", "安全文本增量");
        data.put("reasoning", "internal reasoning");
        data.put("chainOfThought", "private chain");
        data.put("API_KEY", "key");
        data.put("Token", "token");
        data.put("authorization", "Bearer secret");
        data.put("password", "password");
        data.put("secret", "secret");
        data.put("toolStatus", Map.of("nestedToken", "token"));

        AgentEvent event = eventWith(data);

        assertThat(event.data()).containsOnly(Map.entry("delta", "安全文本增量"));
        assertThat(event.data().toString()).doesNotContainIgnoringCase(
                "reasoning", "chainofthought", "api_key", "token", "authorization", "password", "secret");
    }

    private AgentEvent eventWith(Map<String, Object> data) {
        return new AgentEvent(7L, 9L, 1L, AgentEventType.TEXT_DELTA, "trace-1", data,
                null, Instant.parse("2026-08-08T10:00:00Z"));
    }

    @Test
    void preservesSafeNestedSseStructuresAndMakesThemImmutable() {
        AgentEvent event = eventWith(Map.of(
                "products", java.util.List.of(Map.of(
                        "productId", 100L, "skuId", 101L, "name", "轻薄本", "price", "5999")),
                "comparison", Map.of(
                        "leftProductId", 100L, "rightProductId", 200L, "summary", "续航更长"),
                "action", Map.of(
                        "actionType", "ADD_TO_CART", "pendingActionId", 7L, "status", "PENDING"),
                "usage", Map.of(
                        "inputCount", 12, "outputCount", 8, "totalCount", 20)));

        assertThat(event.data()).containsEntry("products", java.util.List.of(Map.of(
                "productId", 100L, "skuId", 101L, "name", "轻薄本", "price", "5999")));
        assertThat(event.data()).containsEntry("comparison", Map.of(
                "leftProductId", 100L, "rightProductId", 200L, "summary", "续航更长"));
        assertThat(event.data()).containsEntry("action", Map.of(
                "actionType", "ADD_TO_CART", "pendingActionId", 7L, "status", "PENDING"));
        assertThat(event.data()).containsEntry("usage", Map.of(
                "inputCount", 12, "outputCount", 8, "totalCount", 20));

        assertThatThrownBy(() -> event.data().put("message", "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> product = (Map<String, Object>) ((java.util.List<?>) event.data().get("products")).get(0);
        assertThatThrownBy(() -> product.put("name", "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void stripsSensitiveAndUnknownNestedEventFields() {
        Map<String, Object> product = new LinkedHashMap<>();
        product.put("productId", 100L);
        product.put("name", "轻薄本");
        product.put("apiKey", "api-key");
        product.put("prompt", "raw prompt");
        product.put("unknown", "unknown");
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("inputCount", 12);
        usage.put("token", "token");
        usage.put("chainOfThought", "private chain");
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("actionType", "ADD_TO_CART");
        action.put("authorization", "Bearer secret");
        action.put("nested", Map.of("password", "password"));

        AgentEvent event = eventWith(Map.of(
                "products", java.util.List.of(product),
                "usage", usage,
                "action", action));

        assertThat(event.data()).containsEntry("products", java.util.List.of(Map.of(
                "productId", 100L, "name", "轻薄本")));
        assertThat(event.data()).containsEntry("usage", Map.of("inputCount", 12));
        assertThat(event.data()).containsEntry("action", Map.of("actionType", "ADD_TO_CART"));
        assertThat(event.data().toString()).doesNotContainIgnoringCase(
                "apikey", "prompt", "unknown", "token", "chainofthought", "authorization", "password", "secret");
    }
}
