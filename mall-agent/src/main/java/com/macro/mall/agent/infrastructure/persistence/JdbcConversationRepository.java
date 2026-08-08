package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.ConversationStatus;
import com.macro.mall.agent.domain.port.ConversationRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class JdbcConversationRepository implements ConversationRepository {

    private static final RowMapper<Conversation> ROW_MAPPER = JdbcConversationRepository::map;

    private final JdbcClient jdbc;

    JdbcConversationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Conversation save(Conversation conversation) {
        if (conversation.id() != null) {
            throw new IllegalArgumentException("New conversation must not already have an id");
        }
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                        INSERT INTO ai_conversation
                            (member_id, title, status, model_mode, last_active_at,
                             created_at, updated_at, version)
                        VALUES
                            (:memberId, :title, :status, :modelMode, :lastActiveAt,
                             :createdAt, :updatedAt, :version)
                        """)
                .param("memberId", conversation.memberId())
                .param("title", conversation.title())
                .param("status", conversation.status().name())
                .param("modelMode", conversation.modelMode())
                .param("lastActiveAt", timestamp(conversation.lastActiveAt()))
                .param("createdAt", timestamp(conversation.createdAt()))
                .param("updatedAt", timestamp(conversation.updatedAt()))
                .param("version", conversation.version())
                .update(key, "id");
        return new Conversation(requiredId(key), conversation.memberId(), conversation.title(),
                conversation.status(), conversation.modelMode(), conversation.lastActiveAt(),
                conversation.createdAt(), conversation.updatedAt(), conversation.version());
    }

    @Override
    public Optional<Conversation> findOwned(long id, long memberId) {
        return jdbc.sql("""
                        SELECT id, member_id, title, status, model_mode, last_active_at,
                               created_at, updated_at, version
                        FROM ai_conversation
                        WHERE id = :id AND member_id = :memberId
                        """)
                .param("id", id)
                .param("memberId", memberId)
                .query(ROW_MAPPER)
                .optional();
    }

    @Override
    public List<Conversation> findOwnedPage(long memberId, int limit, long offset) {
        if (limit < 1 || limit > 51 || offset < 0) {
            throw new IllegalArgumentException("Invalid conversation page");
        }
        return jdbc.sql("""
                        SELECT id, member_id, title, status, model_mode, last_active_at,
                               created_at, updated_at, version
                        FROM ai_conversation
                        WHERE member_id = :memberId
                        ORDER BY last_active_at DESC, id DESC
                        LIMIT :limit OFFSET :offset
                        """)
                .param("memberId", memberId)
                .param("limit", limit)
                .param("offset", offset)
                .query(ROW_MAPPER)
                .list();
    }

    @Override
    public boolean deleteOwnedCascade(long id, long memberId) {
        String ownedMessageIds = """
                SELECT m.id FROM ai_message m
                JOIN ai_conversation c ON c.id = m.conversation_id
                WHERE m.conversation_id = :conversationId AND c.member_id = :memberId
                """;
        jdbc.sql("DELETE FROM ai_feedback WHERE message_id IN (" + ownedMessageIds + ")")
                .param("conversationId", id).param("memberId", memberId).update();
        jdbc.sql("""
                        DELETE FROM ai_agent_event
                        WHERE conversation_id = :conversationId
                          AND EXISTS (SELECT 1 FROM ai_conversation c
                                      WHERE c.id = :conversationId
                                        AND c.member_id = :memberId)
                        """)
                .param("conversationId", id).param("memberId", memberId).update();
        jdbc.sql("DELETE FROM ai_tool_call WHERE message_id IN (" + ownedMessageIds + ")")
                .param("conversationId", id).param("memberId", memberId).update();
        jdbc.sql("""
                        DELETE FROM ai_pending_action
                        WHERE conversation_id = :conversationId AND member_id = :memberId
                        """)
                .param("conversationId", id).param("memberId", memberId).update();
        jdbc.sql("""
                        DELETE FROM ai_message
                        WHERE conversation_id = :conversationId
                          AND EXISTS (SELECT 1 FROM ai_conversation c
                                      WHERE c.id = :conversationId
                                        AND c.member_id = :memberId)
                        """)
                .param("conversationId", id).param("memberId", memberId).update();
        return jdbc.sql("""
                        DELETE FROM ai_conversation
                        WHERE id = :conversationId AND member_id = :memberId
                        """)
                .param("conversationId", id).param("memberId", memberId).update() == 1;
    }

    private static Conversation map(ResultSet result, int rowNumber) throws SQLException {
        return new Conversation(result.getLong("id"), result.getLong("member_id"),
                result.getString("title"), ConversationStatus.valueOf(result.getString("status")),
                result.getString("model_mode"), instant(result, "last_active_at"),
                instant(result, "created_at"), instant(result, "updated_at"),
                result.getLong("version"));
    }

    private static long requiredId(KeyHolder key) {
        Number value = key.getKey();
        if (value == null) {
            throw new IllegalStateException("Database did not return a generated id");
        }
        return value.longValue();
    }

    private static Timestamp timestamp(java.time.Instant value) {
        return Timestamp.from(value);
    }

    private static java.time.Instant instant(ResultSet result, String column) throws SQLException {
        return result.getTimestamp(column).toInstant();
    }
}
