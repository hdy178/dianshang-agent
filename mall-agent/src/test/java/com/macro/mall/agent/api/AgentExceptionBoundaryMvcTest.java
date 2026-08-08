package com.macro.mall.agent.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.macro.mall.agent.application.PendingActionService;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AgentActionController.class,
        LegacyHostTestController.class})
@Import({AgentExceptionHandler.class, GlobalExceptionHandler.class})
class AgentExceptionBoundaryMvcTest {

    @Autowired MockMvc mvc;
    @MockitoBean CurrentMemberPort currentMember;
    @MockitoBean PendingActionService actions;

    @Test
    void springSecurityAuthenticationFailureUsesStableAgent401Envelope() throws Exception {
        when(currentMember.requireMemberId())
                .thenThrow(new InsufficientAuthenticationException("credential detail"));

        mvc.perform(post("/agent/actions/9/confirm"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").value("Authentication is required"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.cause").doesNotExist());
    }

    @Test
    void nonAgentControllerStillUsesLegacyHostExceptionHandler() throws Exception {
        mvc.perform(get("/legacy/failure"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("legacy-handler"))
                .andExpect(jsonPath("$.traceId").doesNotExist());
    }
}
