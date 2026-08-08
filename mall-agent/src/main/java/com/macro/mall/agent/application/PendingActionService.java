package com.macro.mall.agent.application;

import com.macro.mall.agent.application.PendingActionTransactionCoordinator.ConfirmationClaim;
import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.port.CartPort;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class PendingActionService {

    private final PendingActionTransactionCoordinator transactions;
    private final PendingActionFailureRecorder failureRecorder;
    private final CartPort cartPort;
    private final AgentClock clock;
    private final Duration pendingActionTtl;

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
        try {
            PendingAction action = PendingAction.create(conversationId, memberId, payload, now,
                    pendingActionTtl, idempotencyKey);
            return transactions.save(action);
        } catch (IllegalArgumentException exception) {
            throw AgentApplicationException.badRequest("INVALID_ACTION");
        }
    }

    public ActionConfirmation confirm(long actionId, long memberId) {
        Instant now = clock.now();
        ConfirmationClaim claim = transactions.claim(actionId, memberId, now);
        if (claim.replayed()) {
            return ActionConfirmation.replayed(claim.actionId());
        }

        PendingAction confirmed = claim.confirmed();
        CartMutationResult result;
        try {
            result = cartPort.add(confirmed.toConfirmedCartAction());
        } catch (RuntimeException cartFailure) {
            failureRecorder.record(confirmed.id(), confirmed.memberId(), confirmed.version(), now);
            throw AgentApplicationException.badGateway("CART_EXECUTION_FAILED");
        }

        transactions.markExecuted(confirmed, now);
        return ActionConfirmation.executed(confirmed.id(), result.cartItemId(), result.quantity());
    }

    public void cancel(long actionId, long memberId) {
        transactions.cancel(actionId, memberId, clock.now());
    }
}
