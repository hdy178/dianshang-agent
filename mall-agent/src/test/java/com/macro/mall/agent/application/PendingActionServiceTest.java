package com.macro.mall.agent.application;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.model.PayloadHasher;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class PendingActionServiceTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final long ACTION_ID = 9L;
    private static final long CONVERSATION_ID = 7L;
    private static final long MEMBER_ID = 42L;
    private static final CartActionPayload PAYLOAD = new CartActionPayload(100L, 101L, 2);

    @Mock
    private PendingActionRepository repository;
    @Mock
    private CartPort cartPort;
    @Mock
    private PendingActionFailureRecorder failureRecorder;

    private PendingActionService service;

    @BeforeEach
    void setUp() {
        service = new PendingActionService(
                new PendingActionTransactionCoordinator(repository),
                failureRecorder,
                cartPort,
                () -> NOW,
                properties());
    }

    @Test
    void preparePersistsTrustedOwnerAndConfiguredExpiry() {
        when(repository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        PendingAction prepared = service.prepare(
                CONVERSATION_ID, MEMBER_ID, PAYLOAD, "idem-prepare");

        ArgumentCaptor<PendingAction> saved = ArgumentCaptor.forClass(PendingAction.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().memberId()).isEqualTo(MEMBER_ID);
        assertThat(saved.getValue().conversationId()).isEqualTo(CONVERSATION_ID);
        assertThat(saved.getValue().expiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(prepared.id()).isEqualTo(ACTION_ID);
        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void restoresOnlyTheCurrentOwnerScopedPendingAction() {
        PendingAction pending = action(PendingActionStatus.PENDING, NOW.plus(TTL), 0L);
        when(repository.findLatestPendingOwned(CONVERSATION_ID, MEMBER_ID, NOW))
                .thenReturn(Optional.of(pending));

        assertThat(service.pending(CONVERSATION_ID, MEMBER_ID)).containsSame(pending);

        verify(repository).findLatestPendingOwned(CONVERSATION_ID, MEMBER_ID, NOW);
        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void duplicatePrepareHasStableConflictWithoutLeakingConstraintDetails() {
        when(repository.save(any())).thenThrow(new DuplicateKeyException(
                "uk_ai_pending_member_idempotency secret=do-not-leak"));

        assertSanitizedPreparationFailure(
                () -> service.prepare(CONVERSATION_ID, MEMBER_ID, PAYLOAD, "idem-prepare"),
                "ACTION_ALREADY_PREPARED", HttpStatus.CONFLICT);

        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void genericIntegrityViolationWithMysqlDuplicateRootCauseIsClassifiedAsConflict() {
        SQLException duplicate = new SQLException(
                "Duplicate entry secret=do-not-leak", "23000", 1062);
        when(repository.save(any())).thenThrow(new DataIntegrityViolationException(
                "constraint uk_ai_pending_member_idempotency", duplicate));

        assertSanitizedPreparationFailure(
                () -> service.prepare(CONVERSATION_ID, MEMBER_ID, PAYLOAD, "idem-prepare"),
                "ACTION_ALREADY_PREPARED", HttpStatus.CONFLICT);
    }

    @Test
    void ordinaryPreparationPersistenceFailureHasStableServiceUnavailableCode() {
        when(repository.save(any())).thenThrow(new DataAccessResourceFailureException(
                "database host secret=do-not-leak"));

        assertSanitizedPreparationFailure(
                () -> service.prepare(CONVERSATION_ID, MEMBER_ID, PAYLOAD, "idem-prepare"),
                "ACTION_PREPARATION_FAILED", HttpStatus.SERVICE_UNAVAILABLE);

        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void confirmExecutesLiveCartCommandExactlyOnceAndReplaysExecutedAction() {
        PendingAction pending = action(PendingActionStatus.PENDING, NOW.plus(TTL), 0L);
        PendingAction executed = action(PendingActionStatus.EXECUTED, NOW.plus(TTL), 2L);
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(pending), Optional.of(executed));
        when(repository.markConfirmed(any(), any())).thenReturn(true);
        when(repository.markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW)).thenReturn(true);
        when(cartPort.add(any())).thenReturn(new CartMutationResult(88L, 2, false));

        ActionConfirmation first = service.confirm(ACTION_ID, MEMBER_ID);
        ActionConfirmation replay = service.confirm(ACTION_ID, MEMBER_ID);

        assertThat(first)
                .extracting(ActionConfirmation::actionId, ActionConfirmation::cartItemId,
                        ActionConfirmation::quantity, ActionConfirmation::replayed)
                .containsExactly(ACTION_ID, 88L, 2, false);
        assertThat(replay.replayed()).isTrue();
        verify(cartPort, times(1)).add(any());
        verify(repository, times(1)).markConfirmed(any(), any());
        verify(repository, times(1)).markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW);
        verifyNoInteractions(failureRecorder);
    }

    @Test
    void ownerMismatchIsNotFoundAndNeverCallsCart() {
        when(repository.findOwned(ACTION_ID, 99L)).thenReturn(Optional.empty());

        assertCodeAndStatus(() -> service.confirm(ACTION_ID, 99L),
                "ACTION_NOT_FOUND", HttpStatus.NOT_FOUND);

        verifyNoInteractions(cartPort, failureRecorder);
        verify(repository, never()).markConfirmed(any(), any());
    }

    @Test
    void expiredActionHasStableConflictAndNeverCallsCart() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.PENDING, NOW, 0L)));

        assertCodeAndStatus(() -> service.confirm(ACTION_ID, MEMBER_ID),
                "ACTION_EXPIRED", HttpStatus.CONFLICT);

        verifyNoInteractions(cartPort, failureRecorder);
        verify(repository, never()).markConfirmed(any(), any());
    }

    @Test
    void cancelledAndFailedActionsHaveStableCodesAndNeverCallCart() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.CANCELLED, NOW.plus(TTL), 1L)),
                        Optional.of(action(PendingActionStatus.FAILED, NOW.plus(TTL), 2L)));

        assertCodeAndStatus(() -> service.confirm(ACTION_ID, MEMBER_ID),
                "ACTION_CANCELLED", HttpStatus.CONFLICT);
        assertCodeAndStatus(() -> service.confirm(ACTION_ID, MEMBER_ID),
                "ACTION_FAILED", HttpStatus.CONFLICT);

        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void onlyPendingOwnedActionCanBeCancelled() {
        PendingAction pending = action(PendingActionStatus.PENDING, NOW.plus(TTL), 3L);
        when(repository.findOwned(ACTION_ID, MEMBER_ID)).thenReturn(Optional.of(pending));
        when(repository.markCancelled(ACTION_ID, MEMBER_ID, 3L, NOW)).thenReturn(true);

        service.cancel(ACTION_ID, MEMBER_ID);

        verify(repository).markCancelled(ACTION_ID, MEMBER_ID, 3L, NOW);
        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void cancellingNonPendingOrExpiredActionIsRejectedWithoutCartCall() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.EXECUTED, NOW.plus(TTL), 2L)),
                        Optional.of(action(PendingActionStatus.PENDING, NOW, 0L)));

        assertCodeAndStatus(() -> service.cancel(ACTION_ID, MEMBER_ID),
                "ACTION_ALREADY_EXECUTED", HttpStatus.CONFLICT);
        assertCodeAndStatus(() -> service.cancel(ACTION_ID, MEMBER_ID),
                "ACTION_EXPIRED", HttpStatus.CONFLICT);

        verify(repository, never()).markCancelled(anyLong(), anyLong(), anyLong(), any());
        verifyNoInteractions(cartPort, failureRecorder);
    }

    @Test
    void losingConfirmationOptimisticLockNeverCallsCart() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.PENDING, NOW.plus(TTL), 0L)));
        when(repository.markConfirmed(any(), any())).thenReturn(false);

        assertCodeAndStatus(() -> service.confirm(ACTION_ID, MEMBER_ID),
                "ACTION_STATE_CHANGED", HttpStatus.CONFLICT);

        verifyNoInteractions(cartPort, failureRecorder);
        verify(repository, never()).markExecuted(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void cartFailureIsAuditedWithConfirmedVersionAndDoesNotLeakCause() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.PENDING, NOW.plus(TTL), 0L)));
        when(repository.markConfirmed(any(), any())).thenReturn(true);
        when(cartPort.add(any())).thenThrow(new IllegalStateException("db password=do-not-leak"));

        assertThatThrownBy(() -> service.confirm(ACTION_ID, MEMBER_ID))
                .isInstanceOfSatisfying(AgentApplicationException.class, exception -> {
                    assertThat(exception.code()).isEqualTo("CART_EXECUTION_FAILED");
                    assertThat(exception.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(exception.getMessage()).doesNotContain("password", "do-not-leak");
                    assertThat(exception.getCause()).isNull();
                });

        verify(failureRecorder).record(ACTION_ID, MEMBER_ID, 1L, NOW);
        verify(repository, never()).markExecuted(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void cartCrossingExpiryFinalizesWithTheSuccessfulClaimTimestamp() {
        Instant expiresAt = NOW.plusSeconds(1);
        AgentClock crossingClock = new SequenceClock(NOW, expiresAt.plusSeconds(1));
        service = new PendingActionService(
                new PendingActionTransactionCoordinator(repository),
                failureRecorder,
                cartPort,
                crossingClock,
                properties());
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.PENDING, expiresAt, 0L)));
        when(repository.markConfirmed(any(), any())).thenReturn(true);
        when(repository.markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW)).thenReturn(true);
        when(cartPort.add(any())).thenReturn(new CartMutationResult(88L, 2, false));

        ActionConfirmation result = service.confirm(ACTION_ID, MEMBER_ID);

        assertThat(result.replayed()).isFalse();
        verify(repository).markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW);
    }

    @Test
    void confirmedRetryReplaysIdempotentCartReceiptAndFinalizesExecution() {
        when(repository.findOwned(ACTION_ID, MEMBER_ID))
                .thenReturn(Optional.of(action(PendingActionStatus.PENDING, NOW.plus(TTL), 0L)),
                        Optional.of(action(PendingActionStatus.CONFIRMED, NOW.plus(TTL), 1L)));
        when(repository.markConfirmed(any(), any())).thenReturn(true);
        when(repository.markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW)).thenReturn(false, true);
        when(cartPort.add(any())).thenReturn(
                new CartMutationResult(88L, 2, false),
                new CartMutationResult(88L, 2, true));

        assertCodeAndStatus(() -> service.confirm(ACTION_ID, MEMBER_ID),
                "ACTION_FINALIZATION_CONFLICT", HttpStatus.CONFLICT);
        ActionConfirmation recovered = service.confirm(ACTION_ID, MEMBER_ID);

        assertThat(recovered)
                .extracting(ActionConfirmation::actionId, ActionConfirmation::cartItemId,
                        ActionConfirmation::quantity, ActionConfirmation::replayed)
                .containsExactly(ACTION_ID, 88L, 2, true);
        verify(cartPort, times(2)).add(any());
        verify(repository, times(2)).markExecuted(ACTION_ID, MEMBER_ID, 1L, NOW);
        verifyNoInteractions(failureRecorder);
    }

    private static void assertCodeAndStatus(ThrowingCall call, String code, HttpStatus status) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(AgentApplicationException.class, exception -> {
                    assertThat(exception.code()).isEqualTo(code);
                    assertThat(exception.status()).isEqualTo(status);
                    assertThat(exception.getMessage()).isEqualTo(code);
                });
    }

    private static void assertSanitizedPreparationFailure(ThrowingCall call, String code,
                                                          HttpStatus status) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(AgentApplicationException.class, exception -> {
                    assertThat(exception.code()).isEqualTo(code);
                    assertThat(exception.status()).isEqualTo(status);
                    assertThat(exception.getMessage()).isEqualTo(code);
                    assertThat(exception.getMessage())
                            .doesNotContain("constraint", "secret", "do-not-leak");
                    assertThat(exception.getCause()).isNull();
                });
    }

    private static PendingAction action(PendingActionStatus status, Instant expiresAt, long version) {
        return PendingAction.rehydrate(ACTION_ID, CONVERSATION_ID, MEMBER_ID, PAYLOAD,
                PayloadHasher.sha256(PAYLOAD), "idem-1", status, expiresAt,
                status == PendingActionStatus.EXECUTED ? NOW.minusSeconds(1) : null, version);
    }

    private static PendingAction withId(PendingAction action) {
        return PendingAction.rehydrate(ACTION_ID, action.conversationId(), action.memberId(),
                action.payload(), action.payloadHash(), action.idempotencyKey(), action.status(),
                action.expiresAt(), action.executedAt(), action.version());
    }

    private static AgentProperties properties() {
        return new AgentProperties("qwen-plus", 5, Duration.ofSeconds(45),
                Duration.ofSeconds(3), TTL, 90, false);
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run();
    }

    private static final class SequenceClock implements AgentClock {

        private final Instant[] instants;
        private int index;

        private SequenceClock(Instant... instants) {
            this.instants = instants;
        }

        @Override
        public Instant now() {
            return instants[Math.min(index++, instants.length - 1)];
        }
    }
}
