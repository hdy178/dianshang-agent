package com.macro.mall.portal.agent.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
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
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.ConfirmedCartAction;
import com.macro.mall.portal.MallPortalApplication;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Constructor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;

@SpringBootTest(classes = MallPortalApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.profiles.active=local,agent-mock",
                "spring.ai.model.chat=none"
        })
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ExtendWith(OutputCaptureExtension.class)
class LocalAgentProfileTest {

    @Autowired ApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired LocalMemberAuthenticationFilter localAuthentication;
    @Autowired Environment environment;

    @Test
    void realHostUsesUniqueLocalPortsModelRepositoriesAndAllMigrations() {
        assertThat(environment.getActiveProfiles()).contains("local");
        assertThat(environment.getProperty("server.port")).isEqualTo("8085");
        assertThat(environment.getProperty("management.health.redis.enabled"))
                .isEqualTo("false");
        assertThat(environment.getProperty("mall.agent.rate-limit.redis-enabled"))
                .isEqualTo("false");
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
                + "WHERE version IN ('1','2','3','900') AND success=TRUE", Long.class)).isEqualTo(4L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class))
                .isGreaterThanOrEqualTo(0L);
    }

    @Test
    void authenticatedOwnerCanCreateListAndCompleteBasicAgentTurnWithoutKey() throws Exception {
        String created = mvc.perform(post("/agent/conversations")
                .contentType("application/json")
                        .content("{\"title\":\"本地导购\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).path("data").path("id").longValue();
        assertThat(jdbc.queryForObject("SELECT member_id FROM ai_conversation WHERE id=?",
                Long.class, id)).isEqualTo(1L);

        MvcResult streaming = mvc.perform(post("/agent/conversations/{id}/messages", id)
                        .contentType("application/json")
                        .accept("text/event-stream")
                        .content("{\"content\":\"你好\"}"))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(streaming))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse()
                        .getContentAsString(StandardCharsets.UTF_8))
                        .contains("ThinkBook 14+ 2026", "message.completed"));

        mvc.perform(get("/agent/conversations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(id));
    }

    @Test
    void localCartUsesReceiptForExactlyOnceReplayAndRejectsPayloadMismatch() throws Exception {
        CartPort cart = context.getBean(CartPort.class);
        ConfirmedCartAction action = action(new CartActionPayload(1001L, 10011L, 1),
                "local-receipt-1");
        AtomicReference<CartMutationResult> first = new AtomicReference<>();
        AtomicReference<CartMutationResult> replay = new AtomicReference<>();

        localAuthentication.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (request, response) -> {
                    first.set(cart.add(action));
                    replay.set(cart.add(action));
                });

        assertThat(first.get().replayed()).isFalse();
        assertThat(replay.get().replayed()).isTrue();
        assertThat(replay.get().cartItemId()).isEqualTo(first.get().cartItemId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item WHERE member_id=1",
                Long.class)).isOne();

        ConfirmedCartAction mismatch = action(new CartActionPayload(1001L, 10011L, 2),
                "local-receipt-1");
        assertThatThrownBy(() -> localAuthentication.doFilter(new MockHttpServletRequest(),
                new MockHttpServletResponse(), (request, response) -> cart.add(mismatch)))
                .isInstanceOf(com.macro.mall.agent.application.AgentApplicationException.class)
                .hasMessage("CART_IDEMPOTENCY_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item WHERE member_id=1",
                Long.class)).isOne();
    }

    @Test
    void concurrentSameReceiptAddsOneLocalCartRow() throws Exception {
        CartPort cart = context.getBean(CartPort.class);
        ConfirmedCartAction action = action(new CartActionPayload(1002L, 10021L, 1),
                "local-concurrent-receipt");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<CartMutationResult> call = () -> {
                start.await();
                AtomicReference<CartMutationResult> result = new AtomicReference<>();
                localAuthentication.doFilter(new MockHttpServletRequest(),
                        new MockHttpServletResponse(),
                        (request, response) -> result.set(cart.add(action)));
                return result.get();
            };
            Future<CartMutationResult> left = executor.submit(call);
            Future<CartMutationResult> right = executor.submit(call);
            start.countDown();

            assertThat(List.of(left.get().replayed(), right.get().replayed()))
                    .containsExactlyInAnyOrder(false, true);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item "
                    + "WHERE member_id=1 AND product_id=1002", Long.class)).isOne();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void startupAndAgentRequestsContainNoExternalConnectionAttempts(CapturedOutput output) {
        assertThat(output.getAll()).doesNotContainIgnoringCase(
                "communications link failure",
                "redisconnectionfailure",
                "mongosocketopenexception",
                "amqpconnectexception",
                "dashscope.aliyuncs.com",
                "localhost:3306",
                "localhost:6379",
                "localhost:27017",
                "localhost:5672");
    }

    private static ConfirmedCartAction action(CartActionPayload payload, String key)
            throws Exception {
        Constructor<ConfirmedCartAction> constructor = ConfirmedCartAction.class
                .getDeclaredConstructor(long.class, CartActionPayload.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(1L, payload, key);
    }

    private <T> void assertExactlyOne(Class<T> port, Class<?> implementation) {
        Map<String, T> beans = context.getBeansOfType(port);
        assertThat(beans).hasSize(1);
        assertThat(beans.values().iterator().next()).isInstanceOf(implementation);
    }
}
