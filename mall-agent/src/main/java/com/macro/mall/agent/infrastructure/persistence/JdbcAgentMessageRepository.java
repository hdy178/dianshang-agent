package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.MessageRole;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAgentMessageRepository implements AgentMessageRepository {

    private static final RowMapper<AgentMessage> ROW_MAPPER = JdbcAgentMessageRepository::map;

    private final JdbcClient jdbc;

    JdbcAgentMessageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AgentMessage append(AgentMessage message) {
        if (message.id() != null) {
            throw new IllegalArgumentException("New message must not already have an id");
        }
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                        INSERT INTO ai_message
                            (conversation_id, role, content_text, structured_content,
                             prompt_version, model, input_tokens, output_tokens, first_token_ms,
                             total_latency_ms, error_code, created_at)
                        VALUES
                            (:conversationId, :role, :content, :structuredContent,
                             :promptVersion, :model, :inputTokens, :outputTokens, :firstTokenMs,
                             :totalLatencyMs, :errorCode, :createdAt)
                        """)
                .param("conversationId", message.conversationId())
                .param("role", message.role().name())
                .param("content", message.content())
                .param("structuredContent", message.structuredContent(), Types.LONGVARCHAR)
                .param("promptVersion", message.promptVersion(), Types.VARCHAR)
                .param("model", message.modelName(), Types.VARCHAR)
                .param("inputTokens", message.inputTokens(), Types.INTEGER)
                .param("outputTokens", message.outputTokens(), Types.INTEGER)
                .param("firstTokenMs", message.firstTokenMs(), Types.BIGINT)
                .param("totalLatencyMs", message.totalLatencyMs(), Types.BIGINT)
                .param("errorCode", message.errorCode(), Types.VARCHAR)
                .param("createdAt", Timestamp.from(message.createdAt()))
                .update(key, "id");
        return withId(message, requiredId(key));
    }

    @Override
    public void completeAssistant(long messageId, String content, String structuredContent,
                                  int inputTokens, int outputTokens, long firstTokenMs,
                                  long totalLatencyMs) {
        int updated = jdbc.sql("""
                        UPDATE ai_message
                        SET content_text = :content,
                            structured_content = :structuredContent,
                            input_tokens = :inputTokens,
                            output_tokens = :outputTokens,
                            first_token_ms = :firstTokenMs,
                            total_latency_ms = :totalLatencyMs,
                            error_code = NULL
                        WHERE id = :id AND role = 'ASSISTANT'
                        """)
                .param("content", content)
                .param("structuredContent", structuredContent, Types.LONGVARCHAR)
                .param("inputTokens", inputTokens)
                .param("outputTokens", outputTokens)
                .param("firstTokenMs", firstTokenMs)
                .param("totalLatencyMs", totalLatencyMs)
                .param("id", messageId)
                .update();
        requireOneRow(updated, "Assistant message was not completed");
    }

    @Override
    public void failAssistant(long messageId, String content, String errorCode,
                              long totalLatencyMs) {
        int updated = jdbc.sql("""
                        UPDATE ai_message
                        SET content_text = :content,
                            error_code = :errorCode,
                            total_latency_ms = :totalLatencyMs
                        WHERE id = :id AND role = 'ASSISTANT'
                        """)
                .param("content", content)
                .param("errorCode", errorCode)
                .param("totalLatencyMs", totalLatencyMs)
                .param("id", messageId)
                .update();
        requireOneRow(updated, "Assistant message was not failed");
    }

    @Override
    public List<AgentMessage> findConversationHistory(long conversationId, int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("History limit must be between 1 and 100");
        }
        return jdbc.sql("""
                        SELECT recent.id, recent.conversation_id, recent.role,
                               recent.content_text, recent.structured_content,
                               recent.prompt_version, recent.model, recent.input_tokens,
                               recent.output_tokens, recent.first_token_ms,
                               recent.total_latency_ms, recent.error_code, recent.created_at
                        FROM (
                            SELECT id, conversation_id, role, content_text, structured_content,
                                   prompt_version, model, input_tokens, output_tokens,
                                   first_token_ms, total_latency_ms, error_code, created_at
                            FROM ai_message
                            WHERE conversation_id = :conversationId
                            ORDER BY created_at DESC, id DESC
                            LIMIT :limit
                        ) recent
                        ORDER BY recent.created_at, recent.id
                        """)
                .param("conversationId", conversationId)
                .param("limit", limit)
                .query(ROW_MAPPER)
                .list();
    }

    @Override
    public List<AgentMessage> findOwnedConversation(long conversationId, long memberId) {
        return jdbc.sql("""
                        SELECT m.id, m.conversation_id, m.role, m.content_text,
                               m.structured_content, m.prompt_version, m.model,
                               m.input_tokens, m.output_tokens, m.first_token_ms,
                               m.total_latency_ms, m.error_code, m.created_at
                        FROM ai_message m
                        JOIN ai_conversation c ON c.id = m.conversation_id
                        WHERE m.conversation_id = :conversationId AND c.member_id = :memberId
                        ORDER BY m.created_at, m.id
                        """)
                .param("conversationId", conversationId)
                .param("memberId", memberId)
                .query(ROW_MAPPER)
                .list();
    }

    @Override
    public boolean existsOwned(long messageId, long memberId) {
        return jdbc.sql("""
                        SELECT COUNT(*)
                        FROM ai_message m
                        JOIN ai_conversation c ON c.id = m.conversation_id
                        WHERE m.id = :messageId AND c.member_id = :memberId
                        """)
                .param("messageId", messageId)
                .param("memberId", memberId)
                .query(Long.class)
                .single() == 1L;
    }

    @Override
    public boolean existsOwned(long conversationId, long messageId, long memberId) {
        return jdbc.sql("""
                        SELECT COUNT(*)
                        FROM ai_message m
                        JOIN ai_conversation c ON c.id = m.conversation_id
                        WHERE m.id = :messageId AND m.conversation_id = :conversationId
                          AND c.member_id = :memberId
                        """)
                .param("conversationId", conversationId)
                .param("messageId", messageId)
                .param("memberId", memberId)
                .query(Long.class)
                .single() == 1L;
    }

    private static AgentMessage map(ResultSet result, int rowNumber) throws SQLException {
        return new AgentMessage(result.getLong("id"), result.getLong("conversation_id"),
                MessageRole.valueOf(result.getString("role")), result.getString("content_text"),
                result.getString("structured_content"), result.getString("prompt_version"),
                result.getString("model"), nullableInteger(result, "input_tokens"),
                nullableInteger(result, "output_tokens"), nullableLong(result, "first_token_ms"),
                nullableLong(result, "total_latency_ms"), result.getString("error_code"),
                result.getTimestamp("created_at").toInstant());
    }

    private static AgentMessage withId(AgentMessage message, long id) {
        return new AgentMessage(id, message.conversationId(), message.role(), message.content(),
                message.structuredContent(), message.promptVersion(), message.modelName(),
                message.inputTokens(), message.outputTokens(), message.firstTokenMs(),
                message.totalLatencyMs(), message.errorCode(), message.createdAt());
    }

    private static Integer nullableInteger(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }

    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private static long requiredId(KeyHolder key) {
        Number value = key.getKey();
        if (value == null) {
            throw new IllegalStateException("Database did not return a generated id");
        }
        return value.longValue();
    }

    private static void requireOneRow(int updated, String message) {
        if (updated != 1) {
            throw new IllegalStateException(message);
        }
    }
}
