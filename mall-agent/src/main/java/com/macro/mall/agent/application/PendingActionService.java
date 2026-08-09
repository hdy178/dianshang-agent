package com.macro.mall.agent.application;

import com.macro.mall.agent.application.PendingActionTransactionCoordinator.ConfirmationClaim;
import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.infrastructure.metrics.AgentMetrics;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PendingActionService {

    private final PendingActionTransactionCoordinator transactions;
    private final PendingActionFailureRecorder failureRecorder;
    private final CartPort cartPort;
    private final AgentClock clock;
    private final Duration pendingActionTtl;

    @Autowired(required = false)
    private AgentMetrics metrics = AgentMetrics.noop();

    public PendingActionService(PendingActionTransactionCoordinator transactions,
                                PendingActionFailureRecorder failureRecorder,
                                CartPort cartPort,
                                AgentClock clock,
                                AgentProperties properties) {
        this.transactions = transactions;
        this.failureRecorder = failureRecorder;
        this.cartPort = cartPort;
        this.clock = clock;
        this.pendingActionTtl = properties.pendingActionTtl();
    }

    public PendingAction prepare(long conversationId, long memberId, CartActionPayload payload,
                                 String idempotencyKey) {
        if (conversationId < 1 || memberId < 1 || payload == null
                || idempotencyKey == null || idempotencyKey.isBlank()) {
            throw AgentApplicationException.badRequest("INVALID_ACTION");
        }
        Instant now = clock.now();
        PendingAction action;
        try {
            action = PendingAction.create(conversationId, memberId, payload, now,
                    pendingActionTtl, idempotencyKey);
        } catch (IllegalArgumentException exception) {
            throw AgentApplicationException.badRequest("INVALID_ACTION");
        }
        try {
            return transactions.save(action);
        } catch (DataAccessException persistenceFailure) {
            if (isDuplicateKey(persistenceFailure)) {
                throw AgentApplicationException.conflict("ACTION_ALREADY_PREPARED");
            }
            throw AgentApplicationException.serviceUnavailable("ACTION_PREPARATION_FAILED");
        }
    }

    public Optional<PendingAction> pending(long conversationId, long memberId) {
        if (conversationId < 1 || memberId < 1) {
            throw AgentApplicationException.badRequest("INVALID_ACTION_QUERY");
        }
        return transactions.findLatestPendingOwned(conversationId, memberId, clock.now());
    }

    public ActionConfirmation confirm(long actionId, long memberId) {
        Instant now = clock.now();
        ConfirmationClaim claim = transactions.claim(actionId, memberId, now);
        if (claim.replayed()) {
            metrics.confirmation("replayed");
            return ActionConfirmation.replayed(claim.actionId());
        }

        PendingAction confirmed = claim.confirmed();
        CartMutationResult result;
        try {
            result = cartPort.add(claim.recovery()
                    ? confirmed.toRecoveryCartAction()
                    : confirmed.toConfirmedCartAction());
        } catch (RuntimeException cartFailure) {
            failureRecorder.record(confirmed.id(), confirmed.memberId(), confirmed.version(), now);
            metrics.confirmation("failed");
            throw AgentApplicationException.badGateway("CART_EXECUTION_FAILED");
        }

        transactions.markExecuted(confirmed, now);
        metrics.confirmation(result.replayed() ? "replayed" : "confirmed");
        return ActionConfirmation.executed(confirmed.id(), result.cartItemId(), result.quantity(),
                result.replayed());
    }

    public void cancel(long actionId, long memberId) {
        transactions.cancel(actionId, memberId, clock.now());
        metrics.confirmation("cancelled");
    }

    private static boolean isDuplicateKey(DataAccessException failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 20; depth++) {
            if (cause instanceof DuplicateKeyException) {
                return true;
            }
            if (cause instanceof SQLException sqlException
                    && isDuplicateSqlState(sqlException)) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private static boolean isDuplicateSqlState(SQLException exception) {
        return exception.getErrorCode() == 1062
                || "23505".equals(exception.getSQLState());
    }
}
