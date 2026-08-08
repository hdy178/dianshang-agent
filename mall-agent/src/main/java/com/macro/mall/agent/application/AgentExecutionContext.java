package com.macro.mall.agent.application;

/** Server-authenticated identifiers captured by callbacks created for one turn only. */
public record AgentExecutionContext(long memberId, long conversationId, long messageId,
                                    String traceId) {

    public AgentExecutionContext {
        if (memberId < 1 || conversationId < 1 || messageId < 1) {
            throw new IllegalArgumentException("Invalid agent execution context");
        }
        if (traceId == null || traceId.isBlank() || traceId.length() > 80) {
            throw new IllegalArgumentException("Invalid trace id");
        }
    }
}
