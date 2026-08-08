package com.macro.mall.agent.domain.model;

import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import java.time.Duration;
import java.time.Instant;

/**
 * An opaque pending cart action. Only a successful in-process confirmation can issue a cart command.
 */
public final class PendingAction {

    private final Long id;
    private final long conversationId;
    private final long memberId;
    private final CartActionPayload payload;
    private final String payloadHash;
    private final String idempotencyKey;
    private final PendingActionStatus status;
    private final Instant expiresAt;
    private final Instant executedAt;
    private final long version;
    private final ConfirmationGrant liveConfirmation;

    private PendingAction(Long id, long conversationId, long memberId, CartActionPayload payload,
                          String payloadHash, String idempotencyKey, PendingActionStatus status,
                          Instant expiresAt, Instant executedAt, long version,
                          ConfirmationGrant liveConfirmation) {
        this.id = id;
        this.conversationId = conversationId;
        this.memberId = memberId;
        this.payload = payload;
        this.payloadHash = payloadHash;
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.expiresAt = expiresAt;
        this.executedAt = executedAt;
        this.version = version;
        this.liveConfirmation = liveConfirmation;
    }

    public static PendingAction create(long conversationId, long memberId,
                                       CartActionPayload payload, Instant now,
                                       Duration ttl, String idempotencyKey) {
        return new PendingAction(null, conversationId, memberId, payload,
                PayloadHasher.sha256(payload), idempotencyKey,
                PendingActionStatus.PENDING, now.plus(ttl), null, 0L, null);
    }

    /**
     * Rebuilds a persisted action without a live confirmation capability.
     */
    public static PendingAction rehydrate(Long id, long conversationId, long memberId,
                                          CartActionPayload payload, String payloadHash,
                                          String idempotencyKey, PendingActionStatus status,
                                          Instant expiresAt, Instant executedAt, long version) {
        return new PendingAction(id, conversationId, memberId, payload, payloadHash,
                idempotencyKey, status, expiresAt, executedAt, version, null);
    }

    public PendingAction confirm(long requesterId, Instant now) {
        if (requesterId != memberId) {
            throw new SecurityException("Action owner mismatch");
        }
        if (status != PendingActionStatus.PENDING) {
            throw new IllegalStateException("Action is not pending");
        }
        if (!now.isBefore(expiresAt)) {
            throw new IllegalStateException("Action expired");
        }
        return new PendingAction(id, conversationId, memberId, payload, payloadHash,
                idempotencyKey, PendingActionStatus.CONFIRMED, expiresAt, null, version + 1,
                new ConfirmationGrant());
    }

    public ConfirmedCartAction toConfirmedCartAction() {
        if (status != PendingActionStatus.CONFIRMED) {
            throw new IllegalStateException("Action is not confirmed");
        }
        if (liveConfirmation == null) {
            throw new IllegalStateException("Action has no live confirmation");
        }
        if (!PayloadHasher.sha256(payload).equals(payloadHash)) {
            throw new IllegalStateException("Action payload does not match hash");
        }
        return new ConfirmedCartAction(memberId, payload, idempotencyKey);
    }

    /** Rebuilds an idempotent server-side cart command after confirmation was persisted. */
    public ConfirmedCartAction toRecoveryCartAction() {
        if (id == null) {
            throw new IllegalStateException("Action is not persisted");
        }
        if (status != PendingActionStatus.CONFIRMED) {
            throw new IllegalStateException("Action is not confirmed");
        }
        if (!PayloadHasher.sha256(payload).equals(payloadHash)) {
            throw new IllegalStateException("Action payload does not match hash");
        }
        return new ConfirmedCartAction(memberId, payload, idempotencyKey);
    }

    public Long id() {
        return id;
    }

    public long conversationId() {
        return conversationId;
    }

    public long memberId() {
        return memberId;
    }

    public CartActionPayload payload() {
        return payload;
    }

    public String payloadHash() {
        return payloadHash;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public PendingActionStatus status() {
        return status;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public Instant executedAt() {
        return executedAt;
    }

    public long version() {
        return version;
    }

    private static final class ConfirmationGrant {
    }
}
