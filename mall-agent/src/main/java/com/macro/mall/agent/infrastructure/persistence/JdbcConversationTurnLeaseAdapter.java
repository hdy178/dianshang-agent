package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.port.ConversationTurnLeasePort;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcConversationTurnLeaseAdapter implements ConversationTurnLeasePort {

    private static final long RETRY_NANOS = Duration.ofMillis(25).toNanos();
    private final JdbcClient jdbc;

    JdbcConversationTurnLeaseAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Lease acquire(long conversationId, Duration waitTimeout, Duration leaseDuration) {
        if (conversationId < 1 || waitTimeout == null || waitTimeout.isNegative()
                || leaseDuration == null || leaseDuration.isZero()
                || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("Invalid conversation turn lease request");
        }
        String ownerToken = UUID.randomUUID().toString();
        long deadline = System.nanoTime() + waitTimeout.toNanos();
        long leaseMicros = Math.max(1L, leaseDuration.toNanos() / 1_000L);
        while (true) {
            try {
                jdbc.sql("INSERT INTO ai_conversation_turn_lease"
                                + "(conversation_id,owner_token,expires_at) VALUES"
                                + "(:conversation,:owner,TIMESTAMPADD(MICROSECOND,:lease,CURRENT_TIMESTAMP))")
                        .param("conversation", conversationId)
                        .param("owner", ownerToken)
                        .param("lease", leaseMicros)
                        .update();
                return lease(conversationId, ownerToken);
            } catch (DuplicateKeyException occupied) {
                jdbc.sql("DELETE FROM ai_conversation_turn_lease "
                                + "WHERE conversation_id=:conversation "
                                + "AND expires_at<=CURRENT_TIMESTAMP")
                        .param("conversation", conversationId)
                        .update();
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0L) {
                throw AgentApplicationException.serviceUnavailable("CONVERSATION_BUSY");
            }
            LockSupport.parkNanos(Math.min(RETRY_NANOS, remaining));
            if (Thread.interrupted()) {
                Thread.currentThread().interrupt();
                throw new CancellationException("Interrupted while waiting for conversation lease");
            }
        }
    }

    private Lease lease(long conversationId, String ownerToken) {
        AtomicBoolean released = new AtomicBoolean();
        return () -> {
            if (released.compareAndSet(false, true)) {
                jdbc.sql("DELETE FROM ai_conversation_turn_lease "
                                + "WHERE conversation_id=:conversation AND owner_token=:owner")
                        .param("conversation", conversationId)
                        .param("owner", ownerToken)
                        .update();
            }
        };
    }
}
