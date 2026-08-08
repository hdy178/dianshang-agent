package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.domain.model.AgentFeedback;
import com.macro.mall.agent.domain.port.AgentFeedbackRepository;
import java.sql.Timestamp;
import java.sql.Types;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAgentFeedbackRepository implements AgentFeedbackRepository {

    private final JdbcClient jdbc;

    JdbcAgentFeedbackRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AgentFeedback save(AgentFeedback feedback) {
        if (feedback.id() != null) {
            throw new IllegalArgumentException("New feedback must not have an id");
        }
        KeyHolder key = new GeneratedKeyHolder();
        int inserted = jdbc.sql("""
                        INSERT INTO ai_feedback
                            (message_id, member_id, rating, issue_tag, comment_text,
                             evaluation_id, created_at)
                        SELECT :messageId, :memberId, :rating, :issueTag, :comment,
                               :evaluationId, :createdAt
                        WHERE EXISTS (
                            SELECT 1 FROM ai_message m
                            JOIN ai_conversation c ON c.id = m.conversation_id
                            WHERE m.id = :messageId AND c.member_id = :memberId)
                        """)
                .param("messageId", feedback.messageId())
                .param("memberId", feedback.memberId())
                .param("rating", feedback.rating())
                .param("issueTag", feedback.issueTag(), Types.VARCHAR)
                .param("comment", feedback.comment(), Types.VARCHAR)
                .param("evaluationId", feedback.evaluationId(), Types.VARCHAR)
                .param("createdAt", Timestamp.from(feedback.createdAt()))
                .update(key, "id");
        if (inserted != 1 || key.getKey() == null) {
            throw new DataIntegrityViolationException("Feedback message ownership rejected");
        }
        return new AgentFeedback(key.getKey().longValue(), feedback.messageId(),
                feedback.memberId(), feedback.rating(), feedback.issueTag(), feedback.comment(),
                feedback.evaluationId(), feedback.createdAt());
    }

    @Override
    public boolean messageIsOwned(long messageId, long memberId) {
        return jdbc.sql("""
                        SELECT COUNT(*) FROM ai_message m
                        JOIN ai_conversation c ON c.id = m.conversation_id
                        WHERE m.id = :messageId AND c.member_id = :memberId
                        """)
                .param("messageId", messageId)
                .param("memberId", memberId)
                .query(Long.class)
                .single() == 1L;
    }
}
