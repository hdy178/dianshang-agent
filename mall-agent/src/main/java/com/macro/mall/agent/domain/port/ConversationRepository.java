package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.Conversation;
import java.util.List;
import java.util.Optional;

public interface ConversationRepository {

    Conversation save(Conversation conversation);

    Optional<Conversation> findOwned(long id, long memberId);

    List<Conversation> findOwnedPage(long memberId, int limit, long offset);

    boolean deleteOwnedCascade(long id, long memberId);
}
