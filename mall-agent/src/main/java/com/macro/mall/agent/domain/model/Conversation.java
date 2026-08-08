package com.macro.mall.agent.domain.model;

import java.time.Instant;

public record Conversation(Long id, long memberId, String title, ConversationStatus status,
                           String modelMode, Instant lastActiveAt, Instant createdAt,
                           Instant updatedAt, long version) {

    public static Conversation start(long memberId, String title, Instant now) {
        return new Conversation(null, memberId, title, ConversationStatus.ACTIVE,
                "SPRING_AI", now, now, now, 0L);
    }
}
