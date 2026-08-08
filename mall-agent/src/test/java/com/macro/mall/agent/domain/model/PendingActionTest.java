package com.macro.mall.agent.domain.model;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PendingActionTest {

    @Test
    void confirmedActionCannotBeConfirmedTwice() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");

        PendingAction confirmed = pending.confirm(42L, Instant.parse("2026-08-08T10:01:00Z"));

        assertThatThrownBy(() -> confirmed.confirm(42L, Instant.parse("2026-08-08T10:02:00Z")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action is not pending");
    }

    @Test
    void anotherMemberCannotConfirmAction() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");

        assertThatThrownBy(() -> pending.confirm(99L, Instant.parse("2026-08-08T10:01:00Z")))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Action owner mismatch");
    }

    @Test
    void onlyConfirmedActionsCanBecomeCartCommands() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");
        PendingAction confirmed = pending.confirm(42L, Instant.parse("2026-08-08T10:01:00Z"));
        PendingAction cancelled = new PendingAction(
                null, 7L, 42L, new CartActionPayload(100L, 101L, 1),
                PayloadHasher.sha256(new CartActionPayload(100L, 101L, 1)), "idem-1",
                PendingActionStatus.CANCELLED, Instant.parse("2026-08-08T10:10:00Z"), null, 0L);

        assertThatThrownBy(pending::toConfirmedCartAction)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action is not confirmed");
        assertThatThrownBy(cancelled::toConfirmedCartAction)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action is not confirmed");

        ConfirmedCartAction command = confirmed.toConfirmedCartAction();

        assertThat(command.memberId()).isEqualTo(42L);
        assertThat(command.payload()).isEqualTo(new CartActionPayload(100L, 101L, 1));
    }

    @Test
    void actionCannotBeConfirmedAtOrAfterExpiry() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");

        assertThatThrownBy(() -> pending.confirm(42L, Instant.parse("2026-08-08T10:10:00Z")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action expired");
    }
}
