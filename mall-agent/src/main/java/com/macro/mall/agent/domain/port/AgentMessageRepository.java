package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.AgentMessage;
import java.util.List;

public interface AgentMessageRepository {

    AgentMessage append(AgentMessage message);

    void completeAssistant(long messageId, String content, String structuredContent,
                           int inputTokens, int outputTokens, long firstTokenMs,
                           long totalLatencyMs);

    void failAssistant(long messageId, String content, String errorCode, long totalLatencyMs);

    List<AgentMessage> findConversationHistory(long conversationId, int limit);

    List<AgentMessage> findOwnedConversation(long conversationId, long memberId);

    boolean existsOwned(long messageId, long memberId);

    boolean existsOwned(long conversationId, long messageId, long memberId);
}
