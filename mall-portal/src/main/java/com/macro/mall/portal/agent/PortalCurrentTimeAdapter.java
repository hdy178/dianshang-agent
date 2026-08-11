package com.macro.mall.portal.agent;

import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.port.CurrentTimePort;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

@Component
@ConditionalOnMissingBean(CurrentTimePort.class)
public class PortalCurrentTimeAdapter implements CurrentTimePort {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private final AgentClock clock;

    public PortalCurrentTimeAdapter(AgentClock clock) {
        this.clock = clock;
    }

    @Override
    public CurrentTime now(String zoneId) {
        ZoneId zone;
        try {
            zone = ZoneId.of(zoneId == null || zoneId.isBlank() ? "Asia/Shanghai" : zoneId);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("timezone validation failed");
        }
        var instant = clock.now();
        return new CurrentTime(instant, zone.getId(), FORMATTER.format(instant.atZone(zone)));
    }
}
