package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PendingActionTransactionCoordinator {

    private final PendingActionRepository repository;

    public PendingActionTransactionCoordinator(PendingActionRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public PendingAction save(PendingAction action) {
        return repository.save(action);
    }

    @Transactional(readOnly = true)
    public Optional<PendingAction> findLatestPendingOwned(long conversationId, long memberId,
                                                          Instant now) {
        return repository.findLatestPendingOwned(conversationId, memberId, now);
    }

    @Transactional
    public ConfirmationClaim claim(long actionId, long memberId, Instant now) {
        PendingAction action = findOwned(actionId, memberId);
        switch (action.status()) {
            case EXECUTED:
                return ConfirmationClaim.replayed(action.id());
            case CANCELLED:
                throw AgentApplicationException.conflict("ACTION_CANCELLED");
            case FAILED:
                throw AgentApplicationException.conflict("ACTION_FAILED");
            case EXPIRED:
                throw AgentApplicationException.conflict("ACTION_EXPIRED");
            case CONFIRMED:
                return ConfirmationClaim.recovery(action);
            case PENDING:
                return confirmPending(action, memberId, now);
            default:
                throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
        }
    }

    @Transactional
    public void markExecuted(PendingAction confirmed, Instant now) {
        if (!repository.markExecuted(confirmed.id(), confirmed.memberId(),
                confirmed.version(), now)) {
            throw AgentApplicationException.conflict("ACTION_FINALIZATION_CONFLICT");
        }
    }

    @Transactional
    public void cancel(long actionId, long memberId, Instant now) {
        PendingAction action = findOwned(actionId, memberId);
        switch (action.status()) {
            case EXECUTED:
                throw AgentApplicationException.conflict("ACTION_ALREADY_EXECUTED");
            case CANCELLED:
                throw AgentApplicationException.conflict("ACTION_CANCELLED");
            case FAILED:
                throw AgentApplicationException.conflict("ACTION_FAILED");
            case EXPIRED:
                throw AgentApplicationException.conflict("ACTION_EXPIRED");
            case CONFIRMED:
                throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
            case PENDING:
                cancelPending(action, now);
                return;
            default:
                throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
        }
    }

    private ConfirmationClaim confirmPending(PendingAction pending, long memberId, Instant now) {
        if (!now.isBefore(pending.expiresAt())) {
            throw AgentApplicationException.conflict("ACTION_EXPIRED");
        }
        PendingAction confirmed = pending.confirm(memberId, now);
        if (!repository.markConfirmed(confirmed, now)) {
            throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
        }
        return ConfirmationClaim.claimed(confirmed);
    }

    private void cancelPending(PendingAction pending, Instant now) {
        if (!now.isBefore(pending.expiresAt())) {
            throw AgentApplicationException.conflict("ACTION_EXPIRED");
        }
        if (!repository.markCancelled(pending.id(), pending.memberId(), pending.version(), now)) {
            throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
        }
    }

    private PendingAction findOwned(long actionId, long memberId) {
        return repository.findOwned(actionId, memberId)
                .orElseThrow(() -> AgentApplicationException.notFound("ACTION_NOT_FOUND"));
    }

    public record ConfirmationClaim(PendingAction confirmed, long actionId, boolean replayed,
                                    boolean recovery) {

        private static ConfirmationClaim claimed(PendingAction confirmed) {
            return new ConfirmationClaim(confirmed, confirmed.id(), false, false);
        }

        private static ConfirmationClaim recovery(PendingAction confirmed) {
            return new ConfirmationClaim(confirmed, confirmed.id(), false, true);
        }

        private static ConfirmationClaim replayed(long actionId) {
            return new ConfirmationClaim(null, actionId, true, false);
        }
    }
}
