package com.macro.mall.agent.domain.port;

import java.time.Instant;

public interface AgentToolCallRepository {

    long start(long messageId, String toolName, String redactedArgumentsJson, Instant now);

    void succeed(long toolCallId, String redactedResultSummaryJson, long durationMs);

    void fail(long toolCallId, String errorCode, long durationMs);
}
