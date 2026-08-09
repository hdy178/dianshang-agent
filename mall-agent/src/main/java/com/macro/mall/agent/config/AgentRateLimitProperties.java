package com.macro.mall.agent.config;

import java.time.Duration;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mall.agent.rate-limit")
public record AgentRateLimitProperties(
        @DefaultValue("20") int memberRequests,
        @DefaultValue("60") int ipRequests,
        @DefaultValue("60s") Duration window,
        @DefaultValue("false") boolean redisEnabled) {

    public AgentRateLimitProperties {
        if (memberRequests < 1 || ipRequests < 1 || window == null
                || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("Invalid Agent rate-limit configuration");
        }
    }
}
