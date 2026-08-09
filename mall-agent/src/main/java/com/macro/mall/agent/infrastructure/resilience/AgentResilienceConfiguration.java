package com.macro.mall.agent.infrastructure.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.concurrent.Callable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AgentResilienceConfiguration {

    @Bean
    CircuitBreakerRegistry agentCircuitBreakerRegistry() {
        CircuitBreakerConfig defaults = CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build();
        return CircuitBreakerRegistry.of(defaults);
    }

    @Bean
    AgentResiliencePolicies agentResiliencePolicies(CircuitBreakerRegistry registry) {
        return new AgentResiliencePolicies(registry.circuitBreaker("qwen"),
                registry.circuitBreaker("commerceTool"));
    }

    public record AgentResiliencePolicies(CircuitBreaker model, CircuitBreaker tool) {
        public static AgentResiliencePolicies noop() {
            CircuitBreaker breaker = CircuitBreaker.ofDefaults("agent-test-noop");
            return new AgentResiliencePolicies(breaker, breaker);
        }

        public <T> T model(Callable<T> operation) throws Exception {
            return model.executeCallable(operation);
        }

        public <T> T tool(Callable<T> operation) throws Exception {
            return tool.executeCallable(operation);
        }
    }
}
