package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.port.CheckoutPort.PendingWrite;

public interface HumanServicePort {
    PendingWrite prepareHandoff(long conversationId, long memberId, HandoffRequest request,
                                String idempotencyKey);

    record HandoffRequest(String sourceType, long sourceId, String reason) {
    }
}
