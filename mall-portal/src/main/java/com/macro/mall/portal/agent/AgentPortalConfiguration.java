package com.macro.mall.portal.agent;

import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.port.CurrentTimePort;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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

    @Bean
    @ConditionalOnMissingBean(CurrentTimePort.class)
    CurrentTimePort currentTimePort(AgentClock clock) {
        return zoneId -> {
            ZoneId zone;
            try {
                zone = ZoneId.of(zoneId == null || zoneId.isBlank() ? "Asia/Shanghai" : zoneId);
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("timezone validation failed");
            }
            var instant = clock.now();
            return new CurrentTimePort.CurrentTime(instant, zone.getId(),
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(zone)));
        };
    }
}
