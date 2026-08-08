package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import java.util.List;

public interface PromotionPort {

    PromotionQuote quote(long memberId, List<CartCandidate> candidates);
}
