package com.macro.mall.agent.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.application.AgentEvents;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentEventTest {

    @Test
    void eventTimeMatchesTimestampSixPersistencePrecisionForExactReplay() {
        Instant nanos = Instant.parse("2026-08-09T00:00:00.123456789Z");

        AgentEvent event = AgentEvents.started(7L, 9L, 1L, "trace-1", nanos);

        assertThat(event.occurredAt())
                .isEqualTo(Instant.parse("2026-08-09T00:00:00.123456Z"));
    }

    @Test
    void preservesACompleteWellTypedSsePayload() {
        Map<String, Object> data = Map.ofEntries(
                Map.entry("text", "delta text"),
                Map.entry("delta", "delta"),
                Map.entry("artifactType", "PRODUCT_CARD"),
                Map.entry("artifactId", "artifact-1"),
                Map.entry("toolName", "searchProducts"),
                Map.entry("toolStatus", "COMPLETED"),
                Map.entry("status", "COMPLETED"),
                Map.entry("errorCode", "UPSTREAM_TIMEOUT"),
                Map.entry("message", "completed"),
                Map.entry("toolCallId", 9L),
                Map.entry("durationMs", 42L),
                Map.entry("latencyMs", 8L),
                Map.entry("count", 3),
                Map.entry("resultCount", 3),
                Map.entry("inputCount", 12),
                Map.entry("outputCount", 8),
                Map.entry("cacheHit", true));

        assertThat(eventWith(data).data()).containsExactlyInAnyOrderEntriesOf(data);
    }

    @Test
    void dropsRootFieldsWithWrongSchemaTypesOrNegativeCounts() {
        Map<String, Object> data = Map.ofEntries(
                Map.entry("text", 7),
                Map.entry("errorCode", 3),
                Map.entry("toolCallId", "call-9"),
                Map.entry("durationMs", "42"),
                Map.entry("count", true),
                Map.entry("resultCount", -1),
                Map.entry("inputCount", -1),
                Map.entry("outputCount", 2.5d),
                Map.entry("cacheHit", "true"));

        assertThat(eventWith(data).data()).isEmpty();
    }

    @Test
    void preservesTypedNestedSseStructuresAndMakesAllOutputsImmutable() {
        Map<String, Object> comparison = Map.of(
                "schemaVersion", "v1",
                "products", List.of(Map.of("productId", 100L, "name", "laptop",
                        "price", 5999.00d, "inStock", true)),
                "dimensions", List.of("price", "battery"),
                "rows", List.of(Map.of("dimension", "battery", "values", List.of(
                        Map.of("productId", 100L, "value", "18 hours")))),
                "missingProductIds", List.of(200L),
                "observedAt", "2026-08-09T00:00:00Z",
                "summary", "Compared 1 product across 2 dimensions");
        AgentEvent event = eventWith(Map.of(
                "products", List.of(Map.of(
                        "productId", 100L, "skuId", 101L, "name", "laptop", "subtitle", "thin",
                        "imageUrl", "https://example.test/laptop.png", "price", 5999.00d, "score", 0.98d,
                        "inStock", true, "stock", 8)),
                "comparison", comparison,
                "action", Map.of(
                        "pendingActionId", 7L, "productId", 100L, "skuId", 101L, "quantity", 1,
                        "actionType", "ADD_TO_CART", "status", "PENDING", "expiresAt", "2026-08-09T00:10:00Z",
                        "displayName", "Add laptop"),
                "usage", Map.of(
                        "inputCount", 12, "outputCount", 8, "totalCount", 20, "cachedCount", 2,
                        "inputTokens", 12, "outputTokens", 8, "totalTokens", 20, "durationMs", 42,
                        "cacheHit", false)));

        assertThat(event.data()).containsEntry("products", List.of(Map.of(
                "productId", 100L, "skuId", 101L, "name", "laptop", "subtitle", "thin",
                "imageUrl", "https://example.test/laptop.png", "price", 5999.00d, "score", 0.98d,
                "inStock", true, "stock", 8)));
        @SuppressWarnings("unchecked")
        Map<String, Object> sanitizedComparison =
                (Map<String, Object>) event.data().get("comparison");
        assertThat(sanitizedComparison).containsKeys("schemaVersion", "products", "dimensions",
                "rows", "missingProductIds", "observedAt", "summary");
        assertThat(sanitizedComparison.toString()).contains("laptop", "battery", "18 hours");
        assertThat(event.data()).containsEntry("action", Map.of(
                "pendingActionId", 7L, "productId", 100L, "skuId", 101L, "quantity", 1,
                "actionType", "ADD_TO_CART", "status", "PENDING", "expiresAt", "2026-08-09T00:10:00Z",
                "displayName", "Add laptop"));
        assertThat(event.data()).containsEntry("usage", Map.of(
                "inputCount", 12, "outputCount", 8, "totalCount", 20, "cachedCount", 2,
                "inputTokens", 12, "outputTokens", 8, "totalTokens", 20, "durationMs", 42,
                "cacheHit", false));

        assertThatThrownBy(() -> event.data().put("message", "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
        @SuppressWarnings("unchecked")
        List<Object> products = (List<Object>) event.data().get("products");
        @SuppressWarnings("unchecked")
        Map<String, Object> product = (Map<String, Object>) products.get(0);
        assertThatThrownBy(() -> products.add(Map.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> product.put("name", "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void dropsMalformedNestedContainersWithoutRetainingEmptyMapsOrProducts() {
        Map<String, Object> malformedProduct = new LinkedHashMap<>();
        malformedProduct.put("productId", "100");
        malformedProduct.put("apiKey", "api-key");
        malformedProduct.put("unknown", "unknown");
        Map<String, Object> malformedComparison = new LinkedHashMap<>();
        malformedComparison.put("summary", 7);
        malformedComparison.put("prompt", "raw prompt");
        Map<String, Object> malformedAction = new LinkedHashMap<>();
        malformedAction.put("quantity", "1");
        malformedAction.put("authorization", "Bearer secret");
        Map<String, Object> malformedUsage = new LinkedHashMap<>();
        malformedUsage.put("inputTokens", "12");
        malformedUsage.put("chainOfThought", "private chain");

        AgentEvent event = eventWith(Map.of(
                "delta", "safe",
                "products", List.of(malformedProduct, Map.of()),
                "comparison", malformedComparison,
                "action", malformedAction,
                "usage", malformedUsage));

        assertThat(event.data()).containsOnly(Map.entry("delta", "safe"));
        assertThat(event.data().toString()).doesNotContain("{}", "api-key", "raw prompt", "secret");
    }

    @Test
    void preservesAnExplicitlyEmptyProductSourceAsAnImmutableEmptyList() {
        AgentEvent event = eventWith(Map.of("products", List.of()));

        assertThat(event.data()).containsExactly(Map.entry("products", List.of()));
        @SuppressWarnings("unchecked")
        List<Object> products = (List<Object>) event.data().get("products");
        assertThatThrownBy(() -> products.add(Map.of()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void comparisonSanitizerPreservesOnlyTheCompleteVersionedProjection() {
        Map<String, Object> comparison = new LinkedHashMap<>();
        comparison.put("schemaVersion", "v1");
        comparison.put("products", List.of(
                Map.of("productId", 10L, "name", "Alpha", "price", 999.50d,
                        "inStock", true, "memberId", 42L),
                Map.of("productId", 11L, "name", "Beta", "price", 1099.00d,
                        "inStock", false)));
        comparison.put("dimensions", List.of("price", "stock", "battery"));
        comparison.put("rows", List.of(
                Map.of("dimension", "price", "values", List.of(
                        Map.of("productId", 10L, "value", 999.50d),
                        Map.of("productId", 11L, "value", 1099.00d))),
                Map.of("dimension", "battery", "values", List.of(
                        Map.of("productId", 10L, "value", "18 hours")))));
        comparison.put("missingProductIds", List.of(12L));
        comparison.put("observedAt", "2026-08-08T10:00:00Z");
        comparison.put("summary", "Compared 2 products across 3 dimensions");
        comparison.put("prompt", "private prompt");

        AgentEvent event = eventWith(Map.of("comparison", comparison));

        @SuppressWarnings("unchecked")
        Map<String, Object> sanitized = (Map<String, Object>) event.data().get("comparison");
        assertThat(sanitized).containsKeys("schemaVersion", "products", "dimensions", "rows",
                "missingProductIds", "observedAt", "summary");
        assertThat(sanitized.toString()).contains("Alpha", "999.5", "battery", "18 hours")
                .doesNotContain("memberId", "prompt", "private");
    }

    private AgentEvent eventWith(Map<String, Object> data) {
        return new AgentEvent(7L, 9L, 1L, AgentEventType.TEXT_DELTA, "trace-1", data,
                null, Instant.parse("2026-08-09T00:00:00Z"));
    }
}
