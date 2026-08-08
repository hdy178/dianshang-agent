package com.macro.mall.portal.agent;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackages = AgentPortalConfiguration.AGENT_BASE_PACKAGE)
public class AgentPortalConfiguration {

    static final String AGENT_BASE_PACKAGE = "com.macro.mall.agent";

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock agentPreferenceClock() {
        return Clock.systemUTC();
    }
}
