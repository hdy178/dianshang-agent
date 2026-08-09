package com.macro.mall.agent.infrastructure.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class InMemoryAgentRateLimiterTest {

    @Test
    void rejectsTwentyFirstMemberRequestWithinOneMinute() {
        MutableClock clock = new MutableClock(Instant.parse("2026-08-09T00:00:00Z"));
        AgentRateLimiter limiter = new InMemoryAgentRateLimiter(20, 60, clock);

        IntStream.range(0, 20).forEach(i ->
                assertThat(limiter.acquire(42L, "127.0.0.1")).isTrue());

        assertThat(limiter.acquire(42L, "127.0.0.1")).isFalse();

        clock.advance(Duration.ofMinutes(1));
        assertThat(limiter.acquire(42L, "127.0.0.1")).isTrue();
    }

    @Test
    void appliesIndependentIpLimitAndDoesNotRetainExpiredWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-08-09T00:00:00Z"));
        AgentRateLimiter limiter = new InMemoryAgentRateLimiter(100, 2, clock);

        assertThat(limiter.acquire(1L, "127.0.0.1")).isTrue();
        assertThat(limiter.acquire(2L, "127.0.0.1")).isTrue();
        assertThat(limiter.acquire(3L, "127.0.0.1")).isFalse();
        assertThat(limiter.acquire(3L, "127.0.0.2")).isTrue();

        clock.advance(Duration.ofMinutes(1));
        assertThat(limiter.acquire(3L, "127.0.0.1")).isTrue();
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant current) {
            this.current = current;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }

        private void advance(Duration duration) {
            current = current.plus(duration);
        }
    }
}
