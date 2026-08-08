package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.application.AgentClock;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
class AgentPersistenceTestClockConfiguration {

    @Bean
    AgentClock agentClock() {
        return () -> Instant.parse("2026-08-08T10:00:00Z");
    }
}
