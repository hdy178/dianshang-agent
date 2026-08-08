package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAgentEventRepository implements AgentEventRepository {

    private final JdbcClient jdbc;
    private final JdbcJsonCodec json;

    JdbcAgentEventRepository(JdbcClient jdbc, JdbcJsonCodec json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void append(AgentEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("traceId", event.traceId());
        payload.put("data", event.data());
        if (event.errorCode() != null) {
            payload.put("errorCode", event.errorCode());
        }
        int inserted = jdbc.sql("""
                        INSERT INTO ai_agent_event
                            (conversation_id, message_id, sequence_no, event_type,
                             payload_json, created_at)
                        SELECT :conversationId, :messageId, :sequence, :eventType,
                               :payload, :createdAt
                        WHERE EXISTS (
                            SELECT 1 FROM ai_message
                            WHERE id = :messageId AND conversation_id = :conversationId
                        )
                        """)
                .param("conversationId", event.conversationId())
                .param("messageId", event.messageId())
                .param("sequence", event.sequence())
                .param("eventType", event.type().name())
                .param("payload", json.writeMap(payload))
                .param("createdAt", Timestamp.from(event.occurredAt()))
                .update();
        if (inserted != 1) {
            throw new IllegalStateException("Event message does not belong to conversation");
        }
    }

    @Override
    public List<AgentEvent> replayOwned(long conversationId, long messageId, long memberId,
                                        long afterSequence) {
        return jdbc.sql("""
                        SELECT e.conversation_id, e.message_id, e.sequence_no, e.event_type,
                               e.payload_json, e.created_at
                        FROM ai_agent_event e
                        JOIN ai_conversation c ON c.id = e.conversation_id
                        JOIN ai_message m ON m.id = e.message_id
                                             AND m.conversation_id = e.conversation_id
                        WHERE e.conversation_id = :conversationId
                          AND e.message_id = :messageId
                          AND c.member_id = :memberId
                          AND e.sequence_no > :afterSequence
                        ORDER BY e.sequence_no
                        """)
                .param("conversationId", conversationId)
                .param("messageId", messageId)
                .param("memberId", memberId)
                .param("afterSequence", afterSequence)
                .query((result, rowNumber) -> map(result, rowNumber, json))
                .list();
    }

    private static AgentEvent map(ResultSet result, int rowNumber, JdbcJsonCodec json)
            throws SQLException {
        Map<String, Object> payload = json.readMap(result.getString("payload_json"));
        Object dataValue = payload.get("data");
        Map<String, Object> data = dataValue instanceof Map<?, ?> map ? stringMap(map) : Map.of();
        return new AgentEvent(result.getLong("conversation_id"), result.getLong("message_id"),
                result.getLong("sequence_no"),
                AgentEventType.valueOf(result.getString("event_type")),
                String.valueOf(payload.get("traceId")), data,
                payload.get("errorCode") instanceof String code ? code : null,
                result.getTimestamp("created_at").toInstant());
    }

    private static Map<String, Object> stringMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            if (key instanceof String stringKey) {
                result.put(stringKey, value);
            }
        });
        return Map.copyOf(result);
    }
}
