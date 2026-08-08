package com.macro.mall.agent.domain.model;

import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import java.time.Duration;
import java.time.Instant;

public record PendingAction(
        Long id, long conversationId, long memberId, CartActionPayload payload,
        String payloadHash, String idempotencyKey, PendingActionStatus status,
        Instant expiresAt, Instant executedAt, long version) {

    public static PendingAction create(long conversationId, long memberId,
                                       CartActionPayload payload, Instant now,
                                       Duration ttl, String idempotencyKey) {
        return new PendingAction(null, conversationId, memberId, payload,
                PayloadHasher.sha256(payload), idempotencyKey,
                PendingActionStatus.PENDING, now.plus(ttl), null, 0L);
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
                idempotencyKey, PendingActionStatus.CONFIRMED, expiresAt, null, version + 1);
    }

    public ConfirmedCartAction toConfirmedCartAction() {
        if (status != PendingActionStatus.CONFIRMED) {
            throw new IllegalStateException("Action is not confirmed");
        }
        if (!PayloadHasher.sha256(payload).equals(payloadHash)) {
            throw new IllegalStateException("Action payload does not match hash");
        }
        return new ConfirmedCartAction(memberId, payload, idempotencyKey);
    }
}
