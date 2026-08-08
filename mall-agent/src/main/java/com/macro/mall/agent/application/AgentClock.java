package com.macro.mall.agent.application;

import java.time.Instant;
import org.springframework.stereotype.Component;

@FunctionalInterface
public interface AgentClock {

    Instant now();
}

@Component
class SystemAgentClock implements AgentClock {

    @Override
    public Instant now() {
        return Instant.now();
    }
}
