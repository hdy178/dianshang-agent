package com.macro.mall.agent.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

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
                "toolStatus", "COMPLETED",
                "durationMs", 42L,
                "count", 3,
                "errorCode", "UPSTREAM_TIMEOUT"));

        assertThat(event.data()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "text", "已找到匹配商品",
                "artifactType", "PRODUCT_CARD",
                "toolStatus", "COMPLETED",
                "durationMs", 42L,
                "count", 3,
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
}
