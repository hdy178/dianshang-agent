package com.macro.mall.agent.domain.model;

import java.time.Instant;

public record AgentMessage(Long id, long conversationId, MessageRole role, String content,
                           String structuredContent, String promptVersion, String modelName,
                           Integer inputTokens, Integer outputTokens, Long firstTokenMs,
                           Long totalLatencyMs, String errorCode, Instant createdAt) {

    public static AgentMessage user(long conversationId, String content, Instant now) {
        return new AgentMessage(null, conversationId, MessageRole.USER, content, null,
                null, null, null, null, null, null, null, now);
    }

    public static AgentMessage assistantPending(long conversationId, String promptVersion,
                                                String modelName, Instant now) {
        return new AgentMessage(null, conversationId, MessageRole.ASSISTANT, "", null,
                promptVersion, modelName, null, null, null, null, null, now);
    }
}
