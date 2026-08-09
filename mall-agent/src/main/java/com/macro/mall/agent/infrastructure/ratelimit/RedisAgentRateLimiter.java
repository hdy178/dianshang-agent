package com.macro.mall.agent.infrastructure.ratelimit;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Distributed fixed-window limiter. Redis connectivity failures degrade to local admission control. */
public final class RedisAgentRateLimiter implements AgentRateLimiter {

    private static final String SCRIPT = "local member = redis.call('INCR', KEYS[1]) "
            + "local address = redis.call('INCR', KEYS[2]) "
            + "if member == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end "
            + "if address == 1 then redis.call('EXPIRE', KEYS[2], ARGV[1]) end "
            + "return member .. ':' .. address";

    private final RedisTemplate<String, String> redis;
    private final AgentRateLimiter fallback;
    private final int memberLimit;
    private final int ipLimit;
    private final Duration window;
    private final Counter fallbackCounter;
    private final DefaultRedisScript<String> script = new DefaultRedisScript<>(SCRIPT, String.class);

    public RedisAgentRateLimiter(RedisTemplate<String, String> redis,
                                 AgentRateLimiter fallback, int memberLimit, int ipLimit,
                                 Duration window, MeterRegistry meters) {
        this.redis = Objects.requireNonNull(redis, "redis");
        this.fallback = Objects.requireNonNull(fallback, "fallback");
        this.memberLimit = memberLimit;
        this.ipLimit = ipLimit;
        this.window = window;
        this.fallbackCounter = Counter.builder("agent.rate.limit.fallback")
                .description("Requests admitted by local fallback after Redis failure")
                .register(meters);
    }

    @Override
    public boolean acquire(long memberId, String clientAddress) {
        try {
            String result = redis.execute(script,
                    List.of(memberKey(memberId), addressKey(clientAddress)),
                    String.valueOf(window.toSeconds()));
            if (result == null) {
                return fallback.acquire(memberId, clientAddress);
            }
            String[] counts = result.split(":", -1);
            return counts.length == 2
                    && Long.parseLong(counts[0]) <= memberLimit
                    && Long.parseLong(counts[1]) <= ipLimit;
        } catch (RedisConnectionFailureException failure) {
            fallbackCounter.increment();
            return fallback.acquire(memberId, clientAddress);
        } catch (DataAccessException redisFailure) {
            if (!hasConnectionCause(redisFailure)) {
                throw redisFailure;
            }
            fallbackCounter.increment();
            return fallback.acquire(memberId, clientAddress);
        }
    }

    private static String memberKey(long memberId) {
        return "agent:rate-limit:member:" + memberId;
    }

    private static String addressKey(String address) {
        return "agent:rate-limit:ip:" + (address == null || address.isBlank() ? "unknown" : address.trim());
    }

    private static boolean hasConnectionCause(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof RedisConnectionFailureException
                    || current instanceof java.net.ConnectException
                    || current instanceof java.net.SocketTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
