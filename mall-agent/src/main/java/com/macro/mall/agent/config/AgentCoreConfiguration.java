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
}
