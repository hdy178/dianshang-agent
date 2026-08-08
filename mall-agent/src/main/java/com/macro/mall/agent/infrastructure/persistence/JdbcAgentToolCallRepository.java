package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAgentToolCallRepository implements AgentToolCallRepository {

    private final JdbcClient jdbc;
    private final JdbcJsonCodec json;

    JdbcAgentToolCallRepository(JdbcClient jdbc, JdbcJsonCodec json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public long start(long messageId, String toolName, String redactedArgumentsJson, Instant now) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                        INSERT INTO ai_tool_call
                            (message_id, tool_name, arguments_json, status, created_at)
                        VALUES (:messageId, :toolName, :arguments, 'STARTED', :createdAt)
                        """)
                .param("messageId", messageId)
                .param("toolName", toolName)
                .param("arguments", json.writeAudit(toolName, redactedArgumentsJson, false))
                .param("createdAt", Timestamp.from(now))
                .update(key, "id");
        Number value = key.getKey();
        if (value == null) {
            throw new IllegalStateException("Database did not return a generated id");
        }
        return value.longValue();
    }

    @Override
    public void succeed(long toolCallId, String redactedResultSummaryJson, long durationMs) {
        String toolName = toolName(toolCallId);
        int updated = jdbc.sql("""
                        UPDATE ai_tool_call
                        SET result_summary_json = :result, status = 'SUCCEEDED',
                            duration_ms = :durationMs, error_code = NULL
                        WHERE id = :id AND status = 'STARTED'
                        """)
                .param("result", json.writeAudit(toolName, redactedResultSummaryJson, true))
                .param("durationMs", durationMs)
                .param("id", toolCallId)
                .update();
        requireOneRow(updated);
    }

    @Override
    public void fail(long toolCallId, String errorCode, long durationMs) {
        int updated = jdbc.sql("""
                        UPDATE ai_tool_call
                        SET status = 'FAILED', duration_ms = :durationMs, error_code = :errorCode
                        WHERE id = :id AND status = 'STARTED'
                        """)
                .param("durationMs", durationMs)
                .param("errorCode", errorCode)
                .param("id", toolCallId)
                .update();
        requireOneRow(updated);
    }

    private String toolName(long toolCallId) {
        return jdbc.sql("SELECT tool_name FROM ai_tool_call WHERE id = :id")
                .param("id", toolCallId)
                .query(String.class)
                .optional()
                .orElseThrow(() -> new IllegalStateException("Tool call not found"));
    }

    private static void requireOneRow(int updated) {
        if (updated != 1) {
            throw new IllegalStateException("Tool call state changed");
        }
    }
}
