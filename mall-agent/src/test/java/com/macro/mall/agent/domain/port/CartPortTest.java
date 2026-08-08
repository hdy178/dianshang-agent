package com.macro.mall.agent.domain.port;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static org.assertj.core.api.Assertions.assertThat;

import com.macro.mall.agent.domain.model.ConfirmedCartAction;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CartPortTest {

    @Test
    void acceptsOnlyAConfirmedCartAction() {
        PendingAction confirmed = PendingAction.create(
                        7L, 42L, new CartActionPayload(100L, 101L, 1),
                        Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1")
                .confirm(42L, Instant.parse("2026-08-08T10:01:00Z"));
        CartPort port = action -> new CartMutationResult(99L, action.payload().quantity(), false);

        CartMutationResult result = port.add(confirmed.toConfirmedCartAction());

        assertThat(result.cartItemId()).isEqualTo(99L);
        assertThat(result.quantity()).isEqualTo(1);
    }
}
