package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.ConfirmedCartAction;

public interface CartPort {

    CartMutationResult add(ConfirmedCartAction action);
}
