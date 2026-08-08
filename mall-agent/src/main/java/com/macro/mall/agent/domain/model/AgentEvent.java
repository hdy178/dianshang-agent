package com.macro.mall.agent.domain.model;

import java.time.Instant;
import java.util.Map;

public record AgentEvent(long conversationId, long messageId, long sequence,
                         AgentEventType type, String traceId, Map<String, Object> data,
                         String errorCode, Instant occurredAt) {
}
