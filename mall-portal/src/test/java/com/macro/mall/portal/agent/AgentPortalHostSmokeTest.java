package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.macro.mall.agent.api.AgentConversationController;
import com.macro.mall.agent.api.AgentExceptionHandler;
import com.macro.mall.agent.application.AgentOrchestrator;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentFeedbackRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import com.macro.mall.agent.infrastructure.ratelimit.AgentRateLimiter;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.MallPortalApplication;
import com.macro.mall.portal.domain.MemberDetails;
import com.macro.mall.portal.repository.MemberBrandAttentionRepository;
import com.macro.mall.portal.repository.MemberProductCollectionRepository;
import com.macro.mall.portal.repository.MemberReadHistoryRepository;
import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.security.util.JwtTokenUtil;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(classes = MallPortalApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.profiles.active=test,agent-mock",
                "spring.ai.model.chat=none",
                "spring.ai.model.embedding=none",
                "spring.ai.model.image=none",
                "spring.ai.model.audio.speech=none",
                "spring.ai.model.audio.transcription=none",
                "spring.ai.model.moderation=none",
                "mall.agent.mock-enabled=true",
                "spring.datasource.url=" + AgentPortalHostSmokeTest.DATABASE_URL,
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "spring.rabbitmq.listener.direct.auto-startup=false",
                "spring.data.mongodb.repositories.type=none",
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration",
                "spring.task.scheduling.enabled=false"
        })
@ContextConfiguration(initializers = AgentPortalHostSmokeTest.LegacySchemaInitializer.class)
@AutoConfigureMockMvc
@Import(AgentPortalHostSmokeTest.LegacyFailureController.class)
class AgentPortalHostSmokeTest {

    static final String DATABASE_URL =
            "jdbc:h2:mem:agent-portal-task1;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private UmsMemberService members;

    @MockitoBean
    private JwtTokenUtil jwtTokenUtil;

    @MockitoBean
    private AgentRateLimiter rateLimiter;

    @MockitoBean
    private MemberBrandAttentionRepository memberBrandAttention;

    @MockitoBean
    private MemberProductCollectionRepository memberProductCollection;

    @MockitoBean
    private MemberReadHistoryRepository memberReadHistory;

    @Test
    void realPortalHostOwnsTheCompleteAgentRuntime() {
        assertThat(context.getBean(AgentConversationController.class)).isNotNull();
        assertThat(context.getBean(AgentOrchestrator.class)).isNotNull();
        assertThat(context.getBean(AgentExceptionHandler.class)).isNotNull();

        assertJdbcRepository(ConversationRepository.class);
        assertJdbcRepository(AgentMessageRepository.class);
        assertJdbcRepository(PendingActionRepository.class);
        assertJdbcRepository(AgentToolCallRepository.class);
        assertJdbcRepository(AgentEventRepository.class);
        assertJdbcRepository(AgentFeedbackRepository.class);

        Map<String, CurrentMemberPort> identityPorts =
                context.getBeansOfType(CurrentMemberPort.class);
        assertThat(identityPorts).hasSize(1);
        assertThat(identityPorts.values().iterator().next())
                .isInstanceOf(PortalCurrentMemberAdapter.class);
        assertThat(context.getBean(com.macro.mall.agent.domain.port.ProductCatalogPort.class))
                .isInstanceOf(PortalProductCatalogAdapter.class);
        assertThat(context.getBean(com.macro.mall.agent.domain.port.PromotionPort.class))
                .isInstanceOf(PortalPromotionAdapter.class);
        assertThat(context.getBean(CartPort.class)).isInstanceOf(PortalCartAdapter.class);
        assertThat(context.getBean(MemberPreferencePort.class))
                .isInstanceOf(PortalMemberPreferenceAdapter.class);
        assertThat(context.getBean(PreferenceCachePort.class))
                .isInstanceOf(RedisPreferenceCacheAdapter.class);
    }

    @Test
    void agentFlywayBaselinesANonEmptyLegacySchemaAndRunsItsMigration() {
        assertThat(count("SELECT COUNT(*) FROM legacy_order WHERE id = 41")).isOne();
        assertThat(count("SELECT COUNT(*) FROM ai_conversation")).isZero();
        assertThat(count("SELECT COUNT(*) FROM flyway_agent_schema_history "
                + "WHERE version = '1' AND success = TRUE")).isOne();
        assertThat(count("SELECT COUNT(*) FROM flyway_agent_schema_history "
                + "WHERE version = '2' AND success = TRUE")).isOne();
        assertThat(count("SELECT COUNT(*) FROM ai_cart_execution")).isZero();
    }

    @Test
    void agentAdviceDoesNotHandleLegacyControllers() throws Exception {
        mvc.perform(get("/home/task1-legacy-failure"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("legacy-handler"))
                .andExpect(jsonPath("$.traceId").doesNotExist());
    }

    @Test
    void servletHostRateLimitsAuthenticatedAgentRequests() throws Exception {
        UmsMember member = new UmsMember();
        member.setId(42L);
        member.setUsername("rate-limited-member");
        MemberDetails principal = new MemberDetails(member);
        when(jwtTokenUtil.getUserNameFromToken("rate-limit-token"))
                .thenReturn("rate-limited-member");
        when(members.loadUserByUsername("rate-limited-member")).thenReturn(principal);
        when(jwtTokenUtil.validateToken("rate-limit-token", principal)).thenReturn(true);
        when(members.getCurrentMember()).thenAnswer(ignored ->
                SecurityContextHolder.getContext().getAuthentication() == null ? null : member);
        when(rateLimiter.acquire(42L, "198.51.100.24")).thenReturn(false);

        mvc.perform(get("/agent/conversations")
                        .header("Authorization", "Bearer rate-limit-token")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.24");
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"));

        verify(rateLimiter).acquire(42L, "198.51.100.24");
    }

    @Test
    void authenticatedAsyncDispatchCompletesWithoutASecondAuthorizationFailure() throws Exception {
        UmsMember member = new UmsMember();
        member.setId(43L);
        member.setUsername("async-member");
        MemberDetails principal = new MemberDetails(member);
        when(jwtTokenUtil.getUserNameFromToken("async-token")).thenReturn("async-member");
        when(members.loadUserByUsername("async-member")).thenReturn(principal);
        when(jwtTokenUtil.validateToken("async-token", principal)).thenReturn(true);

        var result = mvc.perform(get("/protected-async")
                        .header("Authorization", "Bearer async-token"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string("complete"));
    }

    private <T> void assertJdbcRepository(Class<T> port) {
        Map<String, T> beans = context.getBeansOfType(port);
        assertThat(beans).hasSize(1);
        assertThat(beans.values().iterator().next().getClass().getName())
                .contains(".infrastructure.persistence.Jdbc");
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    static final class LegacySchemaInitializer
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            try (Connection connection = DriverManager.getConnection(DATABASE_URL, "sa", "");
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE legacy_order (id BIGINT PRIMARY KEY)");
                statement.execute("INSERT INTO legacy_order (id) VALUES (41)");
            } catch (Exception exception) {
                throw new IllegalStateException("Could not initialize the host smoke schema",
                        exception);
            }
        }
    }

    @RestController
    static final class LegacyFailureController {

        @GetMapping("/home/task1-legacy-failure")
        void fail() {
            throw new ApiException("legacy-handler");
        }

        @GetMapping("/protected-async")
        Callable<String> protectedAsync() {
            return () -> "complete";
        }
    }
}
