package com.macro.mall.agent.infrastructure.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;

@Component
@ConditionalOnBean(MeterRegistry.class)
public class AgentMetrics {

    private static final Set<String> STATUSES = Set.of("success", "failed", "timeout", "degraded", "rejected");
    private static final Set<String> DIRECTIONS = Set.of("input", "output");
    private final MeterRegistry registry;

    public AgentMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public static AgentMetrics noop() {
        return new AgentMetrics(new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    }

    public void requestStarted(String endpoint) {
        Counter.builder("agent.requests").tag("endpoint", bounded(endpoint, "unknown"))
                .tag("status", "started").register(registry).increment();
    }

    public void requestFinished(String endpoint, String status, Duration duration) {
        String safeStatus = boundedEnum(status, STATUSES, "failed");
        Counter.builder("agent.requests").tag("endpoint", bounded(endpoint, "unknown"))
                .tag("status", safeStatus).register(registry).increment();
        Timer.builder("agent.total.latency").tag("endpoint", bounded(endpoint, "unknown"))
                .tag("status", safeStatus).register(registry).record(duration);
    }

    public void firstToken(Duration duration, String status) {
        Timer.builder("agent.first_token.latency")
                .tag("status", boundedEnum(status, STATUSES, "failed"))
                .register(registry).record(duration);
    }

    public void modelFinished(String model, String status, Duration duration,
                              int inputTokens, int outputTokens) {
        String safeModel = bounded(model, "unknown");
        String safeStatus = boundedEnum(status, STATUSES, "failed");
        Timer.builder("agent.model.latency").tag("model", safeModel).tag("status", safeStatus)
                .register(registry).record(duration);
        Counter.builder("agent.model.calls").tag("model", safeModel).tag("status", safeStatus)
                .register(registry).increment();
        token("input", safeModel, inputTokens);
        token("output", safeModel, outputTokens);
    }

    public void modelTokens(String model, int inputTokens, int outputTokens) {
        String safeModel = bounded(model, "unknown");
        token("input", safeModel, inputTokens);
        token("output", safeModel, outputTokens);
    }

    public void toolFinished(String tool, String status, Duration duration) {
        String safeTool = bounded(tool, "unknown");
        String safeStatus = boundedEnum(status, STATUSES, "failed");
        Timer.builder("agent.tool.latency").tag("tool", safeTool).tag("status", safeStatus)
                .register(registry).record(duration);
        Counter.builder("agent.tool.calls").tag("tool", safeTool).tag("status", safeStatus)
                .register(registry).increment();
    }

    public void degraded(String reason) {
        Counter.builder("agent.degraded").tag("reason", bounded(reason, "unknown"))
                .register(registry).increment();
    }

    public void circuitOpened(String dependency) {
        Counter.builder("agent.circuit.open").tag("dependency", bounded(dependency, "unknown"))
                .register(registry).increment();
    }

    public void confirmation(String result) {
        Counter.builder("agent.confirmation.result").tag("result", bounded(result, "unknown"))
                .register(registry).increment();
    }

    private void token(String direction, String model, int count) {
        Counter.builder("agent.model.tokens")
                .tag("direction", boundedEnum(direction, DIRECTIONS, "input"))
                .tag("model", model).register(registry).increment(Math.max(0, count));
    }

    private static String boundedEnum(String value, Set<String> allowed, String fallback) {
        return value != null && allowed.contains(value) ? value : fallback;
    }

    private static String bounded(String value, String fallback) {
        if (value == null || value.isBlank()) return fallback;
        return value.length() > 64 ? value.substring(0, 64) : value;
    }
}
