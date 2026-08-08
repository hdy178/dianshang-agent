package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;

public interface CartPort {

    CartMutationResult add(long memberId, CartActionPayload payload, String idempotencyKey);
}
