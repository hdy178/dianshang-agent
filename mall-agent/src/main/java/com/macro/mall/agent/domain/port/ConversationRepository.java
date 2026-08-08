package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.Conversation;
import java.util.Optional;

public interface ConversationRepository {

    Conversation save(Conversation conversation);

    Optional<Conversation> findOwned(long id, long memberId);
}
