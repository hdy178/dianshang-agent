package com.macro.mall.agent.api;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentFeedbackService;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(controllers = AgentFeedbackController.class)
@Import(AgentExceptionHandler.class)
class AgentFeedbackControllerTest {

    @Autowired
    private WebTestClient client;

    @MockitoBean
    private CurrentMemberPort currentMember;

    @MockitoBean
    private AgentFeedbackService feedback;

    @BeforeEach
    void authenticate() {
        when(currentMember.requireMemberId()).thenReturn(42L);
    }

    @Test
    void submitsOwnedMessageFeedback() {
        when(feedback.submit(8L, 42L, 1, "HELPFUL", "准确", "eval-1"))
                .thenReturn(11L);

        client.post().uri("/agent/messages/8/feedback")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"rating":1,"issueTag":"HELPFUL","comment":"准确",
                         "evaluationId":"eval-1"}
                        """)
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.id").isEqualTo(11)
                .jsonPath("$.data.messageId").isEqualTo(8);

        verify(feedback).submit(8L, 42L, 1, "HELPFUL", "准确", "eval-1");
    }

    @Test
    void validatesFeedbackAllowlistBoundsAndUnknownFields() {
        for (String body : new String[]{
                "{\"rating\":0}",
                "{\"rating\":2}",
                "{\"rating\":-1,\"issueTag\":\"NOT_ALLOWED\"}",
                "{\"rating\":1,\"comment\":\"" + "x".repeat(501) + "\"}",
                "{\"rating\":1,\"evaluationId\":\"" + "x".repeat(81) + "\"}",
                "{\"rating\":1,\"member_id\":99}"}) {
            client.post().uri("/agent/messages/8/feedback")
                    .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                    .exchange().expectStatus().isBadRequest();
        }
    }

    @Test
    void otherOwnerIs404AndDuplicateIsStable409() {
        when(feedback.submit(8L, 42L, -1, "INCORRECT", null, null))
                .thenThrow(AgentApplicationException.notFound("MESSAGE_NOT_FOUND"));
        when(feedback.submit(9L, 42L, -1, "INCORRECT", null, null))
                .thenThrow(AgentApplicationException.conflict("FEEDBACK_ALREADY_EXISTS"));

        String body = "{\"rating\":-1,\"issueTag\":\"INCORRECT\"}";
        client.post().uri("/agent/messages/8/feedback").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isNotFound();
        client.post().uri("/agent/messages/9/feedback").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("FEEDBACK_ALREADY_EXISTS");
    }
}
