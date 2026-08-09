package com.macro.mall.agent.infrastructure.resilience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AgentResilienceConfigurationTest {

    @Test
    void opensModelCircuitAfterConfiguredFailureThreshold() throws Exception {
        CircuitBreakerRegistry registry = new AgentResilienceConfiguration()
                .agentCircuitBreakerRegistry();
        AgentResilienceConfiguration.AgentResiliencePolicies policies =
                new AgentResilienceConfiguration().agentResiliencePolicies(registry);

        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> policies.model(() -> {
                throw new IOException("model unavailable");
            })).isInstanceOf(IOException.class);
        }

        assertThat(policies.model().getState()).isEqualTo(CircuitBreaker.State.OPEN);
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> policies.model(() -> {
            calls.incrementAndGet();
            return "unreachable";
        })).isInstanceOf(CallNotPermittedException.class);
        assertThat(calls).hasValue(0);
    }
}
