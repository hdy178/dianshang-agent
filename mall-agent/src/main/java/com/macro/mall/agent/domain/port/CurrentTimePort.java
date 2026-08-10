package com.macro.mall.agent.domain.port;

import java.time.Instant;

public interface CurrentTimePort {
    CurrentTime now(String zoneId);

    record CurrentTime(Instant instant, String zoneId, String localTime) {
    }
}
