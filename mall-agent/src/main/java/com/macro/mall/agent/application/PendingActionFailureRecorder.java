package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PendingActionFailureRecorder {

    private final PendingActionRepository repository;

    public PendingActionFailureRecorder(PendingActionRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(long actionId, long memberId, long expectedVersion, Instant now) {
        boolean recorded;
        try {
            recorded = repository.markFailed(actionId, memberId, expectedVersion, now);
        } catch (RuntimeException persistenceFailure) {
            throw AgentApplicationException.serviceUnavailable("ACTION_FAILURE_AUDIT_FAILED");
        }
        if (!recorded) {
            throw AgentApplicationException.conflict("ACTION_FAILURE_AUDIT_CONFLICT");
        }
    }
}
