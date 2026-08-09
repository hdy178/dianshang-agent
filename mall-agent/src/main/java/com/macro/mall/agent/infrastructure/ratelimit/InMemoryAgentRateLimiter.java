package com.macro.mall.agent.infrastructure.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Fixed-window limiter used locally and as the Redis failure fallback. */
public final class InMemoryAgentRateLimiter implements AgentRateLimiter {

    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(1);

    private final int memberLimit;
    private final int ipLimit;
    private final long windowMillis;
    private final Clock clock;
    private final ConcurrentMap<Long, Window> members = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Window> addresses = new ConcurrentHashMap<>();

    public InMemoryAgentRateLimiter(int memberLimit, int ipLimit, Clock clock) {
        this(memberLimit, ipLimit, DEFAULT_WINDOW, clock);
    }

    public InMemoryAgentRateLimiter(int memberLimit, int ipLimit, Duration window, Clock clock) {
        if (memberLimit < 1 || ipLimit < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("Rate-limit bounds must be positive");
        }
        this.memberLimit = memberLimit;
        this.ipLimit = ipLimit;
        this.windowMillis = window.toMillis();
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public boolean acquire(long memberId, String clientAddress) {
        long now = clock.millis();
        boolean memberAllowed = increment(members, memberId, memberLimit, now);
        boolean addressAllowed = increment(addresses, normalizeAddress(clientAddress), ipLimit, now);
        if (memberAllowed && addressAllowed) {
            return true;
        }
        if (memberAllowed) {
            decrement(members, memberId, now);
        }
        if (addressAllowed) {
            decrement(addresses, normalizeAddress(clientAddress), now);
        }
        return false;
    }

    private boolean increment(ConcurrentMap<?, Window> counters, Object key, int limit, long now) {
        @SuppressWarnings("unchecked")
        ConcurrentMap<Object, Window> typed = (ConcurrentMap<Object, Window>) counters;
        Window window = typed.compute(key, (ignored, current) -> {
            if (current == null || now - current.startedAt >= windowMillis) {
                return new Window(now, new AtomicInteger(1));
            }
            current.count.incrementAndGet();
            return current;
        });
        return window.count.get() <= limit;
    }

    private void decrement(ConcurrentMap<?, Window> counters, Object key, long now) {
        @SuppressWarnings("unchecked")
        ConcurrentMap<Object, Window> typed = (ConcurrentMap<Object, Window>) counters;
        typed.computeIfPresent(key, (ignored, current) -> {
            if (now - current.startedAt >= windowMillis) {
                return null;
            }
            return current.count.decrementAndGet() <= 0 ? null : current;
        });
    }

    private static String normalizeAddress(String address) {
        return address == null || address.isBlank() ? "unknown" : address.trim();
    }

    private record Window(long startedAt, AtomicInteger count) {
    }
}
