package com.macro.mall.agent.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentConversationService;
import com.macro.mall.agent.application.AgentEventReplayService;
import com.macro.mall.agent.application.AgentEvents;
import com.macro.mall.agent.application.AgentOrchestrator;
import com.macro.mall.agent.application.AgentTurnCommand;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.ConversationStatus;
import com.macro.mall.agent.domain.model.MessageRole;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@WebFluxTest(controllers = AgentConversationController.class)
@Import({AgentExceptionHandler.class, com.macro.mall.agent.api.sse.AgentSseMapper.class})
class AgentConversationControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    @Autowired
    private WebTestClient client;

    @MockitoBean
    private CurrentMemberPort currentMember;

    @MockitoBean
    private AgentConversationService conversations;

    @MockitoBean
    private AgentOrchestrator orchestrator;

    @MockitoBean
    private AgentEventReplayService replay;

    @BeforeEach
    void authenticate() {
        when(currentMember.requireMemberId()).thenReturn(42L);
    }

    @Test
    void createsListsReadsAndDeletesOnlyCurrentMembersConversations() {
        Conversation conversation = conversation(7L, 42L, "开发本推荐");
        AgentMessage message = new AgentMessage(8L, 7L, MessageRole.ASSISTANT, "推荐完成",
                "{\"kind\":\"answer\",\"count\":1}", "prompt-v1", "qwen-plus", 1, 2,
                10L, 20L, null, NOW);
        when(conversations.create(42L, "开发本推荐")).thenReturn(conversation);
        when(conversations.list(42L, 0, 20)).thenReturn(
                new AgentConversationService.ConversationPage(List.of(conversation), 0, 20,
                        false));
        when(conversations.detail(7L, 42L)).thenReturn(
                new AgentConversationService.ConversationDetails(conversation, List.of(message)));

        client.post().uri("/agent/conversations")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"title\":\"开发本推荐\"}")
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.id").isEqualTo(7)
                .jsonPath("$.data.title").isEqualTo("开发本推荐");
        client.get().uri("/agent/conversations?page=0&size=20")
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.items[0].id").isEqualTo(7)
                .jsonPath("$.data.hasNext").isEqualTo(false);
        client.get().uri("/agent/conversations/7")
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.messages[0].structuredContent.kind")
                .isEqualTo("answer");
        client.delete().uri("/agent/conversations/7")
                .exchange().expectStatus().isOk();

        verify(conversations).delete(7L, 42L);
    }

    @Test
    void rejectsUnknownIdentityAndInvalidConversationInputs() {
        client.post().uri("/agent/conversations")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"title\":\"ok\",\"memberId\":99}")
                .exchange().expectStatus().isBadRequest();
        client.post().uri("/agent/conversations")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"title\":\"   \"}")
                .exchange().expectStatus().isBadRequest();
        client.get().uri("/agent/conversations?page=-1&size=51")
                .exchange().expectStatus().isBadRequest();
        client.get().uri("/agent/conversations/0")
                .exchange().expectStatus().isBadRequest();

        verify(conversations, never()).create(eq(42L), any());
    }

    @Test
    void ownerMismatchIsIndistinguishableFromMissingConversation() {
        when(conversations.detail(7L, 42L)).thenThrow(
                AgentApplicationException.notFound("CONVERSATION_NOT_FOUND"));

        client.get().uri("/agent/conversations/7")
                .exchange().expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("CONVERSATION_NOT_FOUND")
                .jsonPath("$.traceId").isNotEmpty()
                .jsonPath("$.cause").doesNotExist();
    }

    @Test
    void missingAuthenticationReturnsStable401() {
        when(currentMember.requireMemberId()).thenThrow(
                AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED"));

        client.get().uri("/agent/conversations")
                .exchange().expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("AUTHENTICATION_REQUIRED");
    }

    @Test
    void streamsFrozenTypedEventsWithIdsAndMetadata() {
        when(conversations.requireOwned(7L, 42L)).thenReturn(conversation(7L, 42L, "会话"));
        when(orchestrator.stream(new AgentTurnCommand(7L, 42L, "推荐开发本")))
                .thenReturn(Flux.just(
                        AgentEvents.started(7L, 8L, 0L, "trace-1", NOW),
                        AgentEvents.delta(7L, 8L, 1L, "trace-1", "推荐", NOW.plusMillis(1)),
                        AgentEvents.toolStarted(7L, 8L, 2L, "trace-1", "searchProducts", 9L,
                                NOW.plusMillis(2)),
                        AgentEvents.toolCompleted(7L, 8L, 3L, "trace-1", "searchProducts", 9L,
                                12L, 2, NOW.plusMillis(3)),
                        AgentEvents.completed(7L, 8L, 4L, "trace-1", 20L, 3, 4,
                                NOW.plusMillis(4))));

        client.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("{\"content\":\"推荐开发本\"}")
                .exchange().expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class).value(body -> {
                    org.assertj.core.api.Assertions.assertThat(body)
                            .contains("id:0", "event:message.started", "\"type\":\"message.started\"",
                                    "\"sequence\":0", "\"traceId\":\"trace-1\"",
                                    "\"conversationId\":7", "\"messageId\":8",
                                    "\"occurredAt\":\"2026-08-08T10:00:00Z\"")
                            .contains("id:1", "event:message.delta", "event:tool.started",
                                    "event:tool.completed", "event:message.completed");
                });
    }

    @Test
    void invalidArtifactAfterStreamCommitBecomesProtocolMessageFailed() {
        when(conversations.requireOwned(7L, 42L)).thenReturn(conversation(7L, 42L, "会话"));
        AgentEvent invalidArtifact = new AgentEvent(7L, 8L, 1L,
                AgentEventType.ARTIFACT_UPDATED, "trace-1",
                Map.of("artifactType", "raw-html", "text", "unsafe"), null,
                NOW.plusMillis(1));
        when(orchestrator.stream(new AgentTurnCommand(7L, 42L, "推荐开发本")))
                .thenReturn(Flux.just(
                        AgentEvents.started(7L, 8L, 0L, "trace-1", NOW), invalidArtifact));

        client.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("{\"content\":\"推荐开发本\"}")
                .exchange().expectStatus().isOk()
                .expectBody(String.class).value(body -> org.assertj.core.api.Assertions
                        .assertThat(body).contains("event:message.started", "id:1",
                                "event:message.failed", "\"errorCode\":\"INVALID_ARTIFACT_TYPE\"")
                        .doesNotContain("raw-html", "unsafe"));
    }

    @Test
    void sendRejectsInvalidBodyIdentityAndContentBounds() {
        client.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"content\":\"ok\",\"userId\":99}")
                .exchange().expectStatus().isBadRequest();
        client.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"content\":\"\"}")
                .exchange().expectStatus().isBadRequest();
        client.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"content\":\"" + "x".repeat(2001) + "\"}")
                .exchange().expectStatus().isBadRequest();
        verify(orchestrator, never()).stream(any());
    }

    @Test
    void replayWithoutHeaderIncludesSequenceZeroAndHeaderReturnsOnlyLaterEvents() {
        when(replay.replay(7L, 8L, 42L, null)).thenReturn(Flux.just(
                AgentEvents.started(7L, 8L, 0L, "trace-r", NOW),
                AgentEvents.delta(7L, 8L, 1L, "trace-r", "一", NOW.plusMillis(1))));
        when(replay.replay(7L, 8L, 42L, "1")).thenReturn(Flux.just(
                AgentEvents.delta(7L, 8L, 2L, "trace-r", "二", NOW.plusMillis(2)),
                AgentEvents.completed(7L, 8L, 3L, "trace-r", 10L, 1, 1,
                        NOW.plusMillis(3))));

        client.get().uri("/agent/conversations/7/messages/8/events")
                .accept(MediaType.TEXT_EVENT_STREAM).exchange().expectStatus().isOk()
                .expectBody(String.class).value(body -> org.assertj.core.api.Assertions
                        .assertThat(body).contains("id:0", "id:1"));
        client.get().uri("/agent/conversations/7/messages/8/events")
                .header("Last-Event-ID", "1").accept(MediaType.TEXT_EVENT_STREAM)
                .exchange().expectStatus().isOk().expectBody(String.class)
                .value(body -> org.assertj.core.api.Assertions.assertThat(body)
                        .contains("id:2", "id:3").doesNotContain("id:1\n"));

        verify(orchestrator, never()).stream(any());
    }

    @Test
    void replayRejectsMalformedOrNegativeLastEventIdAndHidesOtherOwners() {
        when(replay.replay(7L, 8L, 42L, "0")).thenThrow(
                AgentApplicationException.notFound("MESSAGE_NOT_FOUND"));

        client.get().uri("/agent/conversations/7/messages/8/events")
                .header("Last-Event-ID", "oops").exchange().expectStatus().isBadRequest();
        client.get().uri("/agent/conversations/7/messages/8/events")
                .header("Last-Event-ID", "-1").exchange().expectStatus().isBadRequest();
        client.get().uri("/agent/conversations/7/messages/8/events")
                .header("Last-Event-ID", "0").exchange().expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("MESSAGE_NOT_FOUND");
    }

    @Test
    void genericErrorsAreSanitized() {
        when(conversations.list(42L, 0, 20)).thenThrow(
                new IllegalStateException("SQL SELECT password='secret'"));

        client.get().uri("/agent/conversations")
                .exchange().expectStatus().is5xxServerError()
                .expectBody().jsonPath("$.code").isEqualTo("INTERNAL_ERROR")
                .jsonPath("$.message").isEqualTo("The request could not be completed")
                .jsonPath("$.traceId").isNotEmpty()
                .jsonPath("$.stackTrace").doesNotExist()
                .jsonPath("$.cause").doesNotExist()
                .jsonPath("$.data").doesNotExist();
    }

    private static Conversation conversation(long id, long memberId, String title) {
        return new Conversation(id, memberId, title, ConversationStatus.ACTIVE, "SPRING_AI",
                NOW, NOW, NOW, 0L);
    }
}
