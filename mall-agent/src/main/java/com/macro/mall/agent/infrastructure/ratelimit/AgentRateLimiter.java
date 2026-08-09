package com.macro.mall.agent.infrastructure.ratelimit;

/** Admission control for Agent requests. Implementations must be thread-safe. */
public interface AgentRateLimiter {

    boolean acquire(long memberId, String clientAddress);
}
