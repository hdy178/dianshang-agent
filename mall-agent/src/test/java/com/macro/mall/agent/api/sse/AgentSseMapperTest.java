package com.macro.mall.agent.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentEvents;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentSseMapperTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");
    private final AgentSseMapper mapper = new AgentSseMapper();

    @Test
    void freezesEveryWireNameAndDecimalSequenceId() {
        List<AgentEvent> events = List.of(
                AgentEvents.started(7, 8, 0, "trace", NOW),
                AgentEvents.delta(7, 8, 1, "trace", "d", NOW),
                AgentEvents.toolStarted(7, 8, 2, "trace", "searchProducts", 9, NOW),
                AgentEvents.toolCompleted(7, 8, 3, "trace", "searchProducts", 9, 1, 2, NOW),
                AgentEvents.toolFailed(7, 8, 4, "trace", "searchProducts", 9, 1, "FAIL", NOW),
                AgentEvents.artifact(7, 8, 5, "trace", Map.of("artifactType", "product-cards",
                        "products", List.of(Map.of("productId", 1L, "name", "A"))), NOW),
                AgentEvents.artifact(7, 8, 6, "trace", Map.of("artifactType", "comparison",
                        "comparison", Map.of("leftProductId", 1L, "rightProductId", 2L,
                                "summary", "A")), NOW),
                AgentEvents.actionRequired(7, 8, 7, "trace", Map.of("action",
                        Map.of("pendingActionId", 3L, "actionType", "ADD_TO_CART")), NOW),
                AgentEvents.completed(7, 8, 8, "trace", 1, 2, 3, NOW),
                AgentEvents.failed(7, 8, 9, "trace", "FAILED", NOW));

        assertThat(events.stream().map(mapper::toServerSentEvent).map(event -> event.event())
                .toList()).containsExactly("message.started", "message.delta", "tool.started",
                "tool.completed", "tool.failed", "artifact.product-cards",
                "artifact.comparison", "action.required", "message.completed", "message.failed");
        assertThat(events.stream().map(mapper::toServerSentEvent).map(event -> event.id()).toList())
                .containsExactly("0", "1", "2", "3", "4", "5", "6", "7", "8", "9");
    }

    @Test
    void rejectsArtifactTypesOutsideFrozenAllowlist() {
        AgentEvent event = new AgentEvent(7, 8, 1, AgentEventType.ARTIFACT_UPDATED, "trace",
                Map.of("artifactType", "raw-html", "text", "unsafe"), null, NOW);
        AgentEvent misplaced = new AgentEvent(7, 8, 2, AgentEventType.MESSAGE_STARTED, "trace",
                Map.of("status", "STARTED", "artifactType", "raw-html"), null, NOW);

        assertThatThrownBy(() -> mapper.toServerSentEvent(event))
                .isInstanceOf(AgentApplicationException.class)
                .extracting(error -> ((AgentApplicationException) error).code())
                .isEqualTo("INVALID_ARTIFACT_TYPE");
        assertThatThrownBy(() -> mapper.toServerSentEvent(misplaced))
                .isInstanceOf(AgentApplicationException.class)
                .extracting(error -> ((AgentApplicationException) error).code())
                .isEqualTo("INVALID_ARTIFACT_TYPE");
    }

    @Test
    void neverCopiesUnknownOrSensitivePayloadKeysIntoTypedData() {
        AgentEvent event = new AgentEvent(7, 8, 1, AgentEventType.TEXT_DELTA, "trace",
                Map.of("delta", "safe", "unknown", "secret", "authorization", "Bearer x"),
                null, NOW);

        Object data = mapper.toServerSentEvent(event).data();

        assertThat(data.toString()).contains("safe").doesNotContain("unknown", "secret",
                "authorization", "Bearer");
    }

    @Test
    void mapsTheCompleteVersionedComparisonWithoutDroppingRowsOrValues() {
        Map<String, Object> comparison = Map.of(
                "schemaVersion", "v1",
                "products", List.of(Map.of("productId", 10L, "name", "Alpha",
                        "price", 999.50d, "inStock", true)),
                "dimensions", List.of("price", "battery"),
                "rows", List.of(Map.of("dimension", "battery", "values",
                        List.of(Map.of("productId", 10L, "value", "18 hours")))),
                "missingProductIds", List.of(12L),
                "observedAt", "2026-08-08T10:00:00Z",
                "summary", "Compared 1 product across 2 dimensions");
        AgentEvent event = AgentEvents.artifact(7, 8, 1, "trace",
                Map.of("artifactType", "comparison", "comparison", comparison), NOW);

        JsonNode mapped = new ObjectMapper().findAndRegisterModules().valueToTree(
                mapper.toServerSentEvent(event).data().comparison());

        assertThat(mapped.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(mapped.at("/products/0/name").asText()).isEqualTo("Alpha");
        assertThat(mapped.at("/rows/0/values/0/value").asText()).isEqualTo("18 hours");
        assertThat(mapped.path("missingProductIds").toString()).isEqualTo("[12]");
    }
}
