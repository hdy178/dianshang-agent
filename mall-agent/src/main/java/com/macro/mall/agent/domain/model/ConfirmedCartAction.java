package com.macro.mall.agent.domain.model;

import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;

/**
 * A cart mutation command materialized only after a pending action has been confirmed.
 */
public final class ConfirmedCartAction {

    private final long memberId;
    private final CartActionPayload payload;
    private final String idempotencyKey;

    ConfirmedCartAction(long memberId, CartActionPayload payload, String idempotencyKey) {
        this.memberId = memberId;
        this.payload = payload;
        this.idempotencyKey = idempotencyKey;
    }

    public long memberId() {
        return memberId;
    }

    public CartActionPayload payload() {
        return payload;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }
}
