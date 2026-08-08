package com.macro.mall.agent.domain.model;

import java.time.Instant;

public record AgentFeedback(Long id, long messageId, long memberId, int rating, String issueTag,
                            String comment, String evaluationId, Instant createdAt) {

    public static AgentFeedback create(long messageId, long memberId, int rating, String issueTag,
                                       String comment, String evaluationId, Instant now) {
        return new AgentFeedback(null, messageId, memberId, rating, issueTag, comment,
                evaluationId, now);
    }
}
