package com.macro.mall.portal.agent.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.macro.mall.agent.application.AgentOrchestrator;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.agent.domain.port.PromotionPort;
import com.macro.mall.portal.MallPortalApplication;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(classes = MallPortalApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = "spring.profiles.active=local,agent-mock")
@AutoConfigureMockMvc
class LocalAgentProfileTest {

    @Autowired ApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    @Test
    void realHostUsesUniqueLocalPortsModelRepositoriesAndAllMigrations() {
        assertExactlyOne(CurrentMemberPort.class, LocalCurrentMemberPort.class);
        assertExactlyOne(ProductCatalogPort.class, LocalProductCatalogAdapter.class);
        assertExactlyOne(PromotionPort.class, LocalPromotionAdapter.class);
        assertExactlyOne(CartPort.class, LocalCartAdapter.class);
        assertExactlyOne(MemberPreferencePort.class, LocalMemberPreferenceAdapter.class);
        assertExactlyOne(PreferenceCachePort.class, LocalPreferenceCacheAdapter.class);
        assertThat(context.getBean(ChatModel.class)).isInstanceOf(LocalDeterministicChatModel.class);
        assertThat(context.getBean(AgentOrchestrator.class)).isNotNull();
        assertThat(context.getBean(ConversationRepository.class).getClass().getName())
                .contains("JdbcConversationRepository");
        assertThat(context.getBean(AgentMessageRepository.class).getClass().getName())
                .contains("JdbcAgentMessageRepository");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM flyway_agent_schema_history "
                + "WHERE version IN ('1','2','900') AND success=TRUE", Long.class)).isEqualTo(3L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class)).isZero();
    }

    @Test
    void authenticatedOwnerCanCreateListAndCompleteBasicAgentTurnWithoutKey() throws Exception {
        String created = mvc.perform(post("/agent/conversations")
                        .contentType("application/json")
                        .content("{\"title\":\"本地导购\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value(1))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(created.replaceAll(".*\\\"id\\\":(\\d+).*", "$1"));

        mvc.perform(post("/agent/conversations/{id}/messages", id)
                        .contentType("application/json")
                        .accept("text/event-stream")
                        .content("{\"content\":\"你好\"}"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("本地模拟导购助手", "completed"));

        mvc.perform(get("/agent/conversations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].memberId").value(1));
    }

    private <T> void assertExactlyOne(Class<T> port, Class<?> implementation) {
        Map<String, T> beans = context.getBeansOfType(port);
        assertThat(beans).hasSize(1);
        assertThat(beans.values().iterator().next()).isInstanceOf(implementation);
    }
}
