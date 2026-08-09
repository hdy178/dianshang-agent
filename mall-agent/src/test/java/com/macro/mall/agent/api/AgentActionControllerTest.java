package com.macro.mall.agent.api;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.ActionConfirmation;
import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.PendingActionService;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(controllers = AgentActionController.class)
@Import(AgentExceptionHandler.class)
class AgentActionControllerTest {

    @Autowired
    private WebTestClient client;

    @MockitoBean
    private CurrentMemberPort currentMember;

    @MockitoBean
    private PendingActionService actions;

    @BeforeEach
    void authenticate() {
        when(currentMember.requireMemberId()).thenReturn(42L);
    }

    @Test
    void confirmsAndCancelsUsingOnlyAuthenticatedMember() {
        when(actions.confirm(9L, 42L)).thenReturn(ActionConfirmation.executed(9L, 88L, 2));

        client.post().uri("/agent/actions/9/confirm").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.actionId").isEqualTo(9)
                .jsonPath("$.data.cartItemId").isEqualTo(88)
                .jsonPath("$.data.replayed").isEqualTo(false);
        client.post().uri("/agent/actions/9/cancel").exchange().expectStatus().isOk();

        verify(actions).confirm(9L, 42L);
        verify(actions).cancel(9L, 42L);
    }

    @Test
    void invalidIdsAreRejectedAndOwnerMismatchIsHidden() {
        when(actions.confirm(9L, 42L)).thenThrow(
                AgentApplicationException.notFound("ACTION_NOT_FOUND"));

        client.post().uri("/agent/actions/0/confirm").exchange().expectStatus().isBadRequest();
        client.post().uri("/agent/actions/9/confirm").exchange().expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("ACTION_NOT_FOUND");
    }

    @Test
    void returnsTheCurrentOwnerScopedPendingActionForConversationRecovery() {
        Instant now = Instant.parse("2026-08-09T01:00:00Z");
        PendingAction pending = PendingAction.create(7L, 42L,
                new CartActionPayload(101L, 202L, 2), now, Duration.ofMinutes(10), "idem");
        pending = PendingAction.rehydrate(9L, pending.conversationId(), pending.memberId(),
                pending.payload(), pending.payloadHash(), pending.idempotencyKey(),
                pending.status(), pending.expiresAt(), null, pending.version());
        when(actions.pending(7L, 42L)).thenReturn(Optional.of(pending));

        client.get().uri("/agent/actions/pending?conversationId=7").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.data.pendingActionId").isEqualTo(9)
                .jsonPath("$.data.productId").isEqualTo(101)
                .jsonPath("$.data.skuId").isEqualTo(202)
                .jsonPath("$.data.quantity").isEqualTo(2)
                .jsonPath("$.data.status").isEqualTo("PENDING");

        verify(actions).pending(7L, 42L);
    }
}
