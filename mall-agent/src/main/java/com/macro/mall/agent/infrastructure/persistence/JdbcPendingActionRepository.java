package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.application.AgentClock;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPendingActionRepository implements PendingActionRepository {

    private final JdbcClient jdbc;
    private final JdbcJsonCodec json;
    private final AgentClock clock;

    JdbcPendingActionRepository(JdbcClient jdbc, JdbcJsonCodec json, AgentClock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public PendingAction save(PendingAction action) {
        if (action.id() != null) {
            throw new IllegalArgumentException("New pending action must not already have an id");
        }
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                        INSERT INTO ai_pending_action
                            (conversation_id, member_id, action_type, payload_json, payload_hash,
                             idempotency_key, status, expires_at, executed_at, version, created_at)
                        VALUES
                            (:conversationId, :memberId, 'ADD_TO_CART', :payload, :payloadHash,
                             :idempotencyKey, :status, :expiresAt, NULL, :version, :createdAt)
                        """)
                .param("conversationId", action.conversationId())
                .param("memberId", action.memberId())
                .param("payload", json.writeMap(Map.of(
                        "productId", action.payload().productId(),
                        "skuId", action.payload().skuId(),
                        "quantity", action.payload().quantity())))
                .param("payloadHash", action.payloadHash())
                .param("idempotencyKey", action.idempotencyKey())
                .param("status", action.status().name())
                .param("expiresAt", Timestamp.from(action.expiresAt()))
                .param("version", action.version())
                .param("createdAt", Timestamp.from(clock.now()))
                .update(key, "id");
        Number value = key.getKey();
        if (value == null) {
            throw new IllegalStateException("Database did not return a generated id");
        }
        return PendingAction.rehydrate(value.longValue(), action.conversationId(),
                action.memberId(), action.payload(), action.payloadHash(), action.idempotencyKey(),
                action.status(), action.expiresAt(), action.executedAt(), action.version());
    }

    @Override
    public Optional<PendingAction> findOwned(long id, long memberId) {
        return jdbc.sql("""
                        SELECT id, conversation_id, member_id, payload_json, payload_hash,
                               idempotency_key, status, expires_at, executed_at, version
                        FROM ai_pending_action
                        WHERE id = :id AND member_id = :memberId
                        """)
                .param("id", id)
                .param("memberId", memberId)
                .query((result, rowNumber) -> map(result, rowNumber, json))
                .optional();
    }

    @Override
    public Optional<PendingAction> findLatestPendingOwned(long conversationId, long memberId,
                                                          Instant now) {
        return jdbc.sql("""
                        SELECT id, conversation_id, member_id, payload_json, payload_hash,
                               idempotency_key, status, expires_at, executed_at, version
                        FROM ai_pending_action
                        WHERE conversation_id = :conversationId AND member_id = :memberId
                          AND status = 'PENDING' AND expires_at > :now
                        ORDER BY id DESC
                        LIMIT 1
                        """)
                .param("conversationId", conversationId)
                .param("memberId", memberId)
                .param("now", Timestamp.from(now))
                .query((result, rowNumber) -> map(result, rowNumber, json))
                .optional();
    }

    @Override
    public boolean markConfirmed(PendingAction confirmed, Instant now) {
        if (confirmed.id() == null || confirmed.status() != PendingActionStatus.CONFIRMED
                || confirmed.version() < 1) {
            throw new IllegalArgumentException("A persisted confirmed action is required");
        }
        return jdbc.sql("""
                        UPDATE ai_pending_action
                        SET status = 'CONFIRMED', version = version + 1
                        WHERE id = :id AND member_id = :memberId AND status = 'PENDING'
                          AND version = :expectedVersion AND expires_at > :now
                          AND payload_hash = :payloadHash
                        """)
                .param("id", confirmed.id())
                .param("memberId", confirmed.memberId())
                .param("expectedVersion", confirmed.version() - 1)
                .param("now", Timestamp.from(now))
                .param("payloadHash", confirmed.payloadHash())
                .update() == 1;
    }

    @Override
    public boolean markExecuted(long id, long memberId, long expectedVersion, Instant now) {
        return transition(id, memberId, expectedVersion, PendingActionStatus.CONFIRMED,
                PendingActionStatus.EXECUTED, now, true);
    }

    @Override
    public boolean markFailed(long id, long memberId, long expectedVersion, Instant now) {
        return transition(id, memberId, expectedVersion, PendingActionStatus.CONFIRMED,
                PendingActionStatus.FAILED, now, false);
    }

    @Override
    public boolean markCancelled(long id, long memberId, long expectedVersion, Instant now) {
        return transition(id, memberId, expectedVersion, PendingActionStatus.PENDING,
                PendingActionStatus.CANCELLED, now, false);
    }

    private boolean transition(long id, long memberId, long expectedVersion,
                               PendingActionStatus expectedStatus, PendingActionStatus nextStatus,
                               Instant now, boolean executed) {
        return jdbc.sql("""
                        UPDATE ai_pending_action
                        SET status = :nextStatus,
                            executed_at = CASE WHEN :executed = 1 THEN :now ELSE executed_at END,
                            version = version + 1
                        WHERE id = :id AND member_id = :memberId AND status = :expectedStatus
                          AND version = :expectedVersion AND expires_at > :now
                        """)
                .param("nextStatus", nextStatus.name())
                .param("executed", executed ? 1 : 0)
                .param("now", Timestamp.from(now))
                .param("id", id)
                .param("memberId", memberId)
                .param("expectedStatus", expectedStatus.name())
                .param("expectedVersion", expectedVersion)
                .update() == 1;
    }

    private static PendingAction map(ResultSet result, int rowNumber, JdbcJsonCodec json)
            throws SQLException {
        Map<String, Object> payload = json.readMap(result.getString("payload_json"));
        CartActionPayload cart = new CartActionPayload(number(payload, "productId").longValue(),
                number(payload, "skuId").longValue(), number(payload, "quantity").intValue());
        Timestamp executedAt = result.getTimestamp("executed_at");
        return PendingAction.rehydrate(result.getLong("id"), result.getLong("conversation_id"),
                result.getLong("member_id"), cart, result.getString("payload_hash"),
                result.getString("idempotency_key"),
                PendingActionStatus.valueOf(result.getString("status")),
                result.getTimestamp("expires_at").toInstant(),
                executedAt == null ? null : executedAt.toInstant(), result.getLong("version"));
    }

    private static Number number(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (!(value instanceof Number number)) {
            throw new IllegalStateException("Persisted cart payload is invalid");
        }
        return number;
    }
}
