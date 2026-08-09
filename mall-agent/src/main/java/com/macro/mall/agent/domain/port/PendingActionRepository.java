package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.PendingAction;
import java.time.Instant;
import java.util.Optional;

public interface PendingActionRepository {

    PendingAction save(PendingAction action);

    Optional<PendingAction> findOwned(long id, long memberId);

    Optional<PendingAction> findLatestPendingOwned(long conversationId, long memberId,
                                                   Instant now);

    boolean markConfirmed(PendingAction confirmed, Instant now);

    boolean markExecuted(long id, long memberId, long expectedVersion, Instant now);

    boolean markFailed(long id, long memberId, long expectedVersion, Instant now);

    boolean markCancelled(long id, long memberId, long expectedVersion, Instant now);
}
