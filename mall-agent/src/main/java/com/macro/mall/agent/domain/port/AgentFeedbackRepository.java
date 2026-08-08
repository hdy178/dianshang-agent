package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.AgentFeedback;

public interface AgentFeedbackRepository {

    AgentFeedback save(AgentFeedback feedback);

    boolean messageIsOwned(long messageId, long memberId);
}
