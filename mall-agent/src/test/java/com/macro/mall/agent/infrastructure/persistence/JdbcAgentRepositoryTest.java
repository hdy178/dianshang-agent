package com.macro.mall.agent.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = AgentPersistenceTestApplication.class)
@ActiveProfiles("test")
class JdbcAgentRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    @Autowired
    private ConversationRepository conversations;

    @Autowired
    private AgentMessageRepository messages;

    @Autowired
    private AgentToolCallRepository toolCalls;

    @Autowired
    private PendingActionRepository actions;

    @Autowired
    private AgentEventRepository events;

    @Autowired
    private JdbcJsonCodec json;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.sql("DELETE FROM ai_agent_event").update();
        jdbc.sql("DELETE FROM ai_tool_call").update();
        jdbc.sql("DELETE FROM ai_message").update();
        jdbc.sql("DELETE FROM ai_pending_action").update();
        jdbc.sql("DELETE FROM ai_conversation").update();
        jdbc.sql("""
                INSERT INTO ai_conversation
                    (id, member_id, title, status, model_mode, last_active_at,
                     created_at, updated_at, version)
                VALUES (1, 42, 'fixture', 'ACTIVE', 'SPRING_AI', :now, :now, :now, 0)
                """).param("now", java.sql.Timestamp.from(NOW)).update();
        jdbc.sql("""
                INSERT INTO ai_message
                    (id, conversation_id, role, content_text, created_at)
                VALUES (7, 1, 'ASSISTANT', '', :now),
                       (8, 1, 'ASSISTANT', '', :now)
                """).param("now", java.sql.Timestamp.from(NOW)).update();
    }

    @Test
    void conversationLookupIsScopedToMember() {
        Conversation saved = conversations.save(Conversation.start(42L, "开发本推荐", NOW));

        assertThat(conversations.findOwned(saved.id(), 42L)).contains(saved);
        assertThat(conversations.findOwned(saved.id(), 99L)).isEmpty();
    }

    @Test
    void idempotencyKeyIsUniquePerMember() {
        PendingAction first = pending(1L, 42L, "idem-1", NOW, Duration.ofMinutes(10));
        PendingAction otherMember = pending(1L, 99L, "idem-1", NOW, Duration.ofMinutes(10));
        actions.save(first);
        actions.save(otherMember);

        assertThatThrownBy(() -> actions.save(first))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void pendingActionCreatedAtUsesInjectedAgentClock() {
        PendingAction saved = actions.save(pending(1L, 42L, "idem-clock", NOW,
                Duration.ofMinutes(10)));

        Instant createdAt = jdbc.sql("SELECT created_at FROM ai_pending_action WHERE id = :id")
                .param("id", saved.id())
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();

        assertThat(createdAt).isEqualTo(NOW);
    }

    @Test
    void latestPendingLookupEnforcesOwnerConversationStatusAndExpiry() {
        PendingAction first = actions.save(pending(1L, 42L, "idem-first", NOW,
                Duration.ofMinutes(10)));
        PendingAction latest = actions.save(pending(1L, 42L, "idem-latest", NOW,
                Duration.ofMinutes(10)));
        actions.save(pending(1L, 99L, "idem-other", NOW, Duration.ofMinutes(10)));

        assertThat(actions.findLatestPendingOwned(1L, 42L, NOW.plusSeconds(1)))
                .get().extracting(PendingAction::id).isEqualTo(latest.id());
        assertThat(actions.markCancelled(latest.id(), 42L, latest.version(),
                NOW.plusSeconds(2))).isTrue();
        assertThat(actions.findLatestPendingOwned(1L, 42L, NOW.plusSeconds(3)))
                .get().extracting(PendingAction::id).isEqualTo(first.id());
        assertThat(actions.findLatestPendingOwned(1L, 99L, NOW.plusSeconds(3)))
                .get().extracting(PendingAction::memberId).isEqualTo(99L);
        assertThat(actions.findLatestPendingOwned(1L, 42L, NOW.plus(Duration.ofMinutes(11))))
                .isEmpty();
    }

    @Test
    void pendingActionTransitionsRequireOwnerExpectedStatusVersionAndUnexpiredRow() {
        PendingAction saved = actions.save(pending(1L, 42L, "idem-lock", NOW,
                Duration.ofMinutes(10)));
        PendingAction confirmed = saved.confirm(42L, NOW.plusSeconds(1));

        assertThat(actions.markConfirmed(confirmed, NOW.plusSeconds(2))).isTrue();
        assertThat(actions.markConfirmed(confirmed, NOW.plusSeconds(3))).isFalse();
        assertThat(actions.markExecuted(saved.id(), 99L, confirmed.version(), NOW.plusSeconds(4)))
                .isFalse();
        assertThat(actions.markExecuted(saved.id(), 42L, 0L, NOW.plusSeconds(4))).isFalse();
        assertThat(actions.markExecuted(saved.id(), 42L, confirmed.version(), NOW.plusSeconds(4)))
                .isTrue();
        assertThat(actions.findOwned(saved.id(), 42L))
                .get()
                .extracting(PendingAction::status, PendingAction::version)
                .containsExactly(PendingActionStatus.EXECUTED, 2L);
    }

    @Test
    void expiredPendingActionCannotBeConfirmedInStorage() {
        PendingAction saved = actions.save(pending(1L, 42L, "idem-expired", NOW,
                Duration.ofMinutes(1)));
        PendingAction confirmedBeforeExpiry = saved.confirm(42L, NOW.plusSeconds(30));

        assertThat(actions.markConfirmed(confirmedBeforeExpiry, NOW.plus(Duration.ofMinutes(1))))
                .isFalse();
        assertThat(actions.findOwned(saved.id(), 42L)).get()
                .extracting(PendingAction::status, PendingAction::version)
                .containsExactly(PendingActionStatus.PENDING, 0L);
    }

    @Test
    void rehydratedConfirmedActionDoesNotCarryExecutionCapability() {
        PendingAction saved = actions.save(pending(1L, 42L, "idem-rehydrate", NOW,
                Duration.ofMinutes(10)));
        PendingAction confirmed = saved.confirm(42L, NOW.plusSeconds(1));
        assertThat(actions.markConfirmed(confirmed, NOW.plusSeconds(2))).isTrue();

        PendingAction rehydrated = actions.findOwned(saved.id(), 42L).orElseThrow();

        assertThat(rehydrated.status()).isEqualTo(PendingActionStatus.CONFIRMED);
        assertThatThrownBy(rehydrated::toConfirmedCartAction)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action has no live confirmation");
    }

    @Test
    void messageHistoryIsAppendOrderedAndAssistantCompletionIsPersisted() {
        Conversation conversation = conversations.save(Conversation.start(42L, "消息", NOW));
        AgentMessage user = messages.append(AgentMessage.user(conversation.id(), "帮我选商品", NOW));
        AgentMessage assistant = messages.append(AgentMessage.assistantPending(
                conversation.id(), "prompt-v1", "qwen-plus", NOW.plusMillis(1)));

        messages.completeAssistant(assistant.id(), "推荐完成", "{\"count\":1}",
                12, 8, 40L, 120L);

        List<AgentMessage> history = messages.findConversationHistory(conversation.id(), 10);
        assertThat(history).extracting(AgentMessage::id).containsExactly(user.id(), assistant.id());
        assertThat(history.get(1))
                .extracting(AgentMessage::content, AgentMessage::structuredContent,
                        AgentMessage::inputTokens, AgentMessage::outputTokens,
                        AgentMessage::firstTokenMs, AgentMessage::totalLatencyMs)
                .containsExactly("推荐完成", "{\"count\":1}", 12, 8, 40L, 120L);
    }

    @Test
    void messageHistoryReturnsLatestFortyInChronologicalOrder() {
        Conversation conversation = conversations.save(Conversation.start(42L, "history", NOW));
        List<Long> ids = new java.util.ArrayList<>();
        for (int index = 0; index < 45; index++) {
            AgentMessage saved = messages.append(AgentMessage.user(conversation.id(),
                    "message-" + index, NOW.plusMillis(index)));
            ids.add(saved.id());
        }

        List<AgentMessage> history = messages.findConversationHistory(conversation.id(), 40);

        assertThat(history).hasSize(40);
        assertThat(history).extracting(AgentMessage::id)
                .containsExactlyElementsOf(ids.subList(5, 45));
        assertThat(history).extracting(AgentMessage::content)
                .containsExactlyElementsOf(java.util.stream.IntStream.range(5, 45)
                        .mapToObj(index -> "message-" + index)
                        .toList());
    }

    @Test
    void eventReplayIsPersistedOrderedFilteredAndOwnerScoped() {
        Conversation conversation = conversations.save(Conversation.start(42L, "事件", NOW));
        AgentMessage message = messages.append(AgentMessage.assistantPending(
                conversation.id(), "prompt-v1", "qwen-plus", NOW));
        events.append(event(conversation.id(), message.id(), 2L, "第二段"));
        events.append(event(conversation.id(), message.id(), 1L, "第一段"));

        assertThat(events.replayOwned(conversation.id(), message.id(), 42L, 0L))
                .extracting(AgentEvent::sequence)
                .containsExactly(1L, 2L);
        assertThat(events.replayOwned(conversation.id(), message.id(), 42L, 1L))
                .extracting(AgentEvent::sequence)
                .containsExactly(2L);
        assertThat(events.replayOwned(conversation.id(), message.id(), 99L, 0L)).isEmpty();
    }

    @Test
    void completedEventReplayRetainsNestedUsageCounts() {
        Conversation conversation = conversations.save(Conversation.start(42L, "usage", NOW));
        AgentMessage message = messages.append(AgentMessage.assistantPending(
                conversation.id(), "prompt-v1", "qwen-plus", NOW));
        AgentEvent completed = new AgentEvent(conversation.id(), message.id(), 1L,
                AgentEventType.MESSAGE_COMPLETED, "trace-usage", Map.of(
                "status", "COMPLETED",
                "latencyMs", 120L,
                "usage", Map.of("inputCount", 12, "outputCount", 8, "totalCount", 20)),
                null, NOW.plusMillis(120));
        events.append(completed);

        AgentEvent replayed = events.replayOwned(
                conversation.id(), message.id(), 42L, 0L).get(0);

        assertThat(replayed.data()).containsEntry("status", "COMPLETED")
                .containsEntry("latencyMs", 120);
        assertThat(replayed.data().get("usage")).isEqualTo(Map.of(
                "inputCount", 12,
                "outputCount", 8,
                "totalCount", 20));
    }

    @Test
    void toolAuditPersistsOnlyStrictRedactedCartSummary() {
        long toolCallId = toolCalls.start(7L, "prepareAddToCart", """
                {"productId":10,"skuId":11,"quantity":2,"payloadHash":"abc123",
                 "email":"alice@example.com","authorization":"Bearer eyJhbGciOiJIUzI1NiJ9.secret",
                 "api_key":"key-value","secret":"secret-value","notes":"Bearer leaked-token"}
                """, NOW);
        toolCalls.succeed(toolCallId, """
                {"productId":10,"skuId":11,"quantity":2,"payloadHash":"abc123",
                 "customerEmail":"alice@example.com","Authorization":"Bearer result-token",
                 "apiKey":"result-key","client_secret":"result-secret","raw":"private"}
                """, 25L);

        Map<String, Object> arguments = storedJson(toolCallId, "arguments_json");
        Map<String, Object> result = storedJson(toolCallId, "result_summary_json");

        assertThat(arguments).containsExactlyInAnyOrderEntriesOf(Map.of(
                "productId", 10, "skuId", 11, "quantity", 2, "payloadHash", "abc123"));
        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of(
                "productId", 10, "skuId", 11, "quantity", 2, "payloadHash", "abc123"));
        String persisted = arguments + " " + result;
        assertThat(persisted).doesNotContain("alice@example.com", "Bearer", "eyJhbGci",
                "key-value", "result-key", "secret-value", "result-secret", "private");
    }

    @Test
    void toolAuditValidatesEveryAllowlistedArrayElementBeforeInsertion() {
        String overlongDimension = "x".repeat(129);
        long toolCallId = toolCalls.start(8L, "getProductDetails", """
                {"productIds":[10,"alice@example.com","Bearer leaked-token",11,0,-1,1.5,
                               [13],{"productId":14}],
                 "skuIds":[21,"api_key=key-value","authorization: Bearer auth-token",22,0],
                 "dimensions":["price","battery","cotton","secret=secret-value","prompt=hidden-prompt",
                               "reasoning=private-reasoning","api key private-key",
                               "authorization credentials","secret material","prompt hidden",
                               "reasoning trace","chain-of-thought private","CoT private",
                               "c.o.t. trace","c-o-t hidden","c_o_t internal","C O T private","%s",
                               ["Bearer nested-token"],
                               {"dimensions":["alice@example.com"]}]}
                """.formatted(overlongDimension), NOW);

        Map<String, Object> arguments = storedJson(toolCallId, "arguments_json");

        assertThat(arguments).containsEntry("productIds", List.of(10, 11));
        assertThat(arguments).containsEntry("skuIds", List.of(21, 22));
        assertThat(arguments).containsEntry("dimensions", List.of("price", "battery", "cotton"));
        String persisted = arguments.toString();
        assertThat(persisted).doesNotContain("alice@example.com", "Bearer", "leaked-token",
                "api_key", "key-value", "authorization", "auth-token", "secret-value",
                "hidden-prompt", "private-reasoning", "private-key", "credentials", "material",
                "trace", "chain-of-thought", "CoT", "c.o.t.", "c-o-t", "c_o_t", "C O T",
                overlongDimension);
    }

    @Test
    void jsonCodecIgnoresPolymorphicTypeMetadataAndReturnsPlainData() {
        Map<String, Object> decoded = json.readMap("""
                {"@class":"java.lang.ProcessBuilder","name":"safe","nested":{"@type":"java.lang.Runtime"}}
                """);

        assertThat(decoded).containsEntry("name", "safe");
        assertThat(decoded).doesNotContainKeys("@class");
        assertThat(decoded.get("nested")).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) decoded.get("nested")).containsKey("@type")).isFalse();
    }

    private PendingAction pending(long conversationId, long memberId, String idempotencyKey,
                                  Instant now, Duration ttl) {
        return PendingAction.create(conversationId, memberId,
                new CartActionPayload(10L, 11L, 2), now, ttl, idempotencyKey);
    }

    private AgentEvent event(long conversationId, long messageId, long sequence, String delta) {
        return new AgentEvent(conversationId, messageId, sequence, AgentEventType.TEXT_DELTA,
                "trace-1", Map.of("delta", delta), null, NOW.plusMillis(sequence));
    }

    private Map<String, Object> storedJson(long toolCallId, String column) {
        String value = jdbc.sql("SELECT " + column + " FROM ai_tool_call WHERE id = :id")
                .param("id", toolCallId)
                .query(String.class)
                .single();
        return json.readMap(value);
    }
}
