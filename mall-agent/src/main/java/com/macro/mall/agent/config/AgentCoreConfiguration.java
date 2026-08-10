package com.macro.mall.agent.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import com.macro.mall.agent.infrastructure.ratelimit.AgentRateLimiter;
import com.macro.mall.agent.infrastructure.ratelimit.InMemoryAgentRateLimiter;
import com.macro.mall.agent.infrastructure.ratelimit.RedisAgentRateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.port.CheckoutPort;
import com.macro.mall.agent.domain.port.HumanServicePort;
import com.macro.mall.agent.domain.port.OrderQueryPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AgentProperties.class, AgentRateLimitProperties.class})
public class AgentCoreConfiguration {

    @Bean
    AgentRateLimiter agentRateLimiter(AgentRateLimitProperties properties,
                                      ObjectProvider<StringRedisTemplate> redis,
                                      ObjectProvider<MeterRegistry> meterProvider) {
        InMemoryAgentRateLimiter local = new InMemoryAgentRateLimiter(
                properties.memberRequests(), properties.ipRequests(), properties.window(),
                java.time.Clock.systemUTC());
        StringRedisTemplate template = redis.getIfAvailable();
        if (properties.redisEnabled() && template != null) {
            return new RedisAgentRateLimiter(template, local, properties.memberRequests(),
                    properties.ipRequests(), properties.window(), meterProvider.getIfAvailable(
                    io.micrometer.core.instrument.simple.SimpleMeterRegistry::new));
        }
        return local;
    }

    @Bean
    @ConditionalOnMissingBean(CheckoutPort.class)
    CheckoutPort unavailableCheckoutPort() {
        return new CheckoutPort() {
            @Override
            public CartSnapshot queryCart(long memberId) {
                throw unavailable();
            }

            @Override
            public CheckoutPreview preview(long memberId, PreviewRequest request) {
                throw unavailable();
            }

            @Override
            public PendingWrite prepareOrder(long conversationId, long memberId,
                                             String previewToken, String idempotencyKey) {
                throw unavailable();
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(OrderQueryPort.class)
    OrderQueryPort unavailableOrderQueryPort() {
        return (memberId, status, limit) -> {
            throw unavailable();
        };
    }

    @Bean
    @ConditionalOnMissingBean(HumanServicePort.class)
    HumanServicePort unavailableHumanServicePort() {
        return (conversationId, memberId, request, idempotencyKey) -> {
            throw unavailable();
        };
    }

    private static AgentApplicationException unavailable() {
        return AgentApplicationException.serviceUnavailable("COMMERCE_TOOL_UNAVAILABLE");
    }
}
