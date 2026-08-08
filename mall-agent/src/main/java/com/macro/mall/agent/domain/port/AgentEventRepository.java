package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.AgentEvent;
import java.util.List;

public interface AgentEventRepository {

    void append(AgentEvent event);

    List<AgentEvent> replayOwned(long conversationId, long messageId, long memberId,
                                 long afterSequence);
}
