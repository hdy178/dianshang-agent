package com.macro.mall.agent.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentPreferenceService;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(controllers = AgentPreferenceController.class)
@Import(AgentExceptionHandler.class)
class AgentPreferenceControllerTest {

    @Autowired
    private WebTestClient client;

    @MockitoBean
    private CurrentMemberPort currentMember;

    @MockitoBean
    private AgentPreferenceService preferences;

    @BeforeEach
    void authenticate() {
        when(currentMember.requireMemberId()).thenReturn(42L);
    }

    @Test
    void enablesConsentWithOnlyAllowlistedShoppingPreferences() {
        MemberPreferences saved = new MemberPreferences(Set.of(1L), Set.of(2L),
                new BigDecimal("6000"), Map.of("color", "black"));
        when(preferences.setConsent(42L, true, saved)).thenReturn(saved);

        client.put().uri("/agent/preferences/consent")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"enabled":true,"brandIds":[1],"categoryIds":[2],
                         "typicalBudget":6000,"attributes":{"color":"black"}}
                        """)
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.enabled").isEqualTo(true)
                .jsonPath("$.data.consentVersion").isEqualTo("v1")
                .jsonPath("$.data.preferences.brandIds[0]").isEqualTo(1);

        verify(preferences).setConsent(42L, true, saved);
    }

    @Test
    void disabledConsentAndDeleteClearMemberPreferences() {
        when(preferences.setConsent(42L, false, MemberPreferences.empty()))
                .thenReturn(MemberPreferences.empty());

        client.put().uri("/agent/preferences/consent")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"enabled\":false}")
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.enabled").isEqualTo(false);
        client.delete().uri("/agent/preferences").exchange().expectStatus().isOk();

        verify(preferences).clear(42L);
    }

    @Test
    void rejectsIdentitySensitiveUnknownAndUnapprovedAttributeFields() {
        for (String body : new String[]{
                "{\"enabled\":true,\"memberId\":99}",
                "{\"enabled\":true,\"address\":\"secret\"}",
                "{\"enabled\":true,\"phone\":\"123\"}",
                "{\"enabled\":true,\"payment\":\"card\"}",
                "{\"enabled\":true,\"attributes\":{\"authorization\":\"Bearer x\"}}",
                "{\"enabled\":true,\"brandIds\":[0]}"}) {
            client.put().uri("/agent/preferences/consent")
                    .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                    .exchange().expectStatus().isBadRequest();
        }
        verify(preferences, never()).setConsent(any(Long.class), any(Boolean.class), any());
    }
}
