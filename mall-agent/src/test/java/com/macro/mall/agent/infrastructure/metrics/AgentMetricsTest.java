package com.macro.mall.agent.infrastructure.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class AgentMetricsTest {

    @Test
    void recordsStableBoundedMetersWithoutUserIdentifiers() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AgentMetrics metrics = new AgentMetrics(registry);

        metrics.toolFinished("searchProducts", "success", Duration.ofMillis(12));
        metrics.modelFinished("qwen-plus", "success", Duration.ofMillis(30), 10, 20);
        metrics.confirmation("confirmed");

        assertThat(registry.get("agent.tool.calls").tag("tool", "searchProducts")
                .tag("status", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("agent.model.tokens").tag("direction", "output")
                .tag("model", "qwen-plus").counter().count()).isEqualTo(20);
        assertThat(registry.get("agent.confirmation.result").tag("result", "confirmed")
                .counter().count()).isEqualTo(1);
        assertThat(registry.getMeters().stream().flatMap(m -> m.getId().getTags().stream())
                .noneMatch(tag -> tag.getValue().contains("42") || tag.getValue().contains("address")))
                .isTrue();
    }
}
