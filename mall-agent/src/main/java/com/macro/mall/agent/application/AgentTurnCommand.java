package com.macro.mall.agent.application;

/** An authenticated user turn. Identity is supplied by the server, never by the model. */
public record AgentTurnCommand(long conversationId, long memberId, String content) {

    public AgentTurnCommand {
        if (conversationId < 1 || memberId < 1) {
            throw new IllegalArgumentException("Invalid turn owner");
        }
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException("Message content must contain 1..2000 characters");
        }
    }
}
