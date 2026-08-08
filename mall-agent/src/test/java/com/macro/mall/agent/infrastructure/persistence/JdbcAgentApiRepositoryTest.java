package com.macro.mall.agent.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.application.AgentConversationService;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.model.AgentFeedback;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentFeedbackRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.time.Duration;
import java.time.Instant;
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
class JdbcAgentApiRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    @Autowired ConversationRepository conversations;
    @Autowired AgentMessageRepository messages;
    @Autowired AgentToolCallRepository toolCalls;
    @Autowired PendingActionRepository actions;
    @Autowired AgentEventRepository events;
    @Autowired AgentFeedbackRepository feedback;
    @Autowired AgentConversationService conversationService;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.sql("DELETE FROM ai_feedback").update();
        jdbc.sql("DELETE FROM ai_agent_event").update();
        jdbc.sql("DELETE FROM ai_tool_call").update();
        jdbc.sql("DELETE FROM ai_message").update();
        jdbc.sql("DELETE FROM ai_pending_action").update();
        jdbc.sql("DELETE FROM ai_user_memory").update();
        jdbc.sql("DELETE FROM ai_conversation").update();
    }

    @Test
    void listAndDetailAreOwnerScopedBoundedAndChronological() {
        Conversation first = conversations.save(Conversation.start(42L, "first", NOW));
        Conversation second = conversations.save(Conversation.start(42L, "second",
                NOW.plusSeconds(1)));
        conversations.save(Conversation.start(99L, "other", NOW.plusSeconds(2)));
        messages.append(AgentMessage.user(second.id(), "one", NOW));
        messages.append(AgentMessage.user(second.id(), "two", NOW.plusMillis(1)));

        AgentConversationService.ConversationPage page = conversationService.list(42L, 0, 1);

        assertThat(page.items()).extracting(Conversation::id).containsExactly(second.id());
        assertThat(page.hasNext()).isTrue();
        assertThat(conversationService.detail(second.id(), 42L).messages())
                .extracting(AgentMessage::content).containsExactly("one", "two");
        assertThatThrownBy(() -> conversationService.detail(first.id(), 99L))
                .hasFieldOrPropertyWithValue("code", "CONVERSATION_NOT_FOUND");
    }

    @Test
    void deletingOwnedConversationCascadesDerivedRowsButPreservesGlobalPreferences() {
        Conversation owned = conversations.save(Conversation.start(42L, "owned", NOW));
        Conversation kept = conversations.save(Conversation.start(42L, "kept", NOW));
        AgentMessage ownedMessage = messages.append(AgentMessage.assistantPending(
                owned.id(), "p", "m", NOW));
        AgentMessage keptMessage = messages.append(AgentMessage.assistantPending(
                kept.id(), "p", "m", NOW));
        long tool = toolCalls.start(ownedMessage.id(), "searchProducts", "{}", NOW);
        toolCalls.succeed(tool, "{}", 1);
        events.append(new AgentEvent(owned.id(), ownedMessage.id(), 0, AgentEventType.MESSAGE_STARTED,
                "trace", Map.of("status", "STARTED"), null, NOW));
        actions.save(PendingAction.create(owned.id(), 42L, new CartActionPayload(1, 2, 1), NOW,
                Duration.ofMinutes(10), "owned-action"));
        feedback.save(AgentFeedback.create(ownedMessage.id(), 42L, 1, "HELPFUL", null, null, NOW));
        jdbc.sql("INSERT INTO ai_user_memory (member_id, preference_key, value_json, "
                        + "source_message_id, consent_version, created_at) "
                        + "VALUES (42, 'brand', '{}', :sourceMessageId, 'v1', :now)")
                .param("sourceMessageId", ownedMessage.id())
                .param("now", java.sql.Timestamp.from(NOW)).update();

        conversationService.delete(owned.id(), 42L);

        assertThat(count("ai_conversation", "id", owned.id())).isZero();
        assertThat(count("ai_message", "conversation_id", owned.id())).isZero();
        assertThat(count("ai_pending_action", "conversation_id", owned.id())).isZero();
        assertThat(count("ai_agent_event", "conversation_id", owned.id())).isZero();
        assertThat(count("ai_tool_call", "message_id", ownedMessage.id())).isZero();
        assertThat(count("ai_feedback", "message_id", ownedMessage.id())).isZero();
        assertThat(count("ai_conversation", "id", kept.id())).isOne();
        assertThat(count("ai_message", "id", keptMessage.id())).isOne();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_user_memory WHERE member_id=42")
                .query(Long.class).single()).isOne();
        assertThat(jdbc.sql("SELECT source_message_id FROM ai_user_memory WHERE member_id=42")
                .query(Long.class).optional()).isEmpty();
    }

    @Test
    void deletedConversationCannotRaceInOrphanedDerivedRows() {
        Conversation deleted = conversations.save(Conversation.start(42L, "deleted", NOW));
        AgentMessage deletedMessage = messages.append(AgentMessage.user(
                deleted.id(), "gone", NOW));
        conversationService.delete(deleted.id(), 42L);

        assertThatThrownBy(() -> jdbc.sql("INSERT INTO ai_message "
                        + "(conversation_id, role, content_text, created_at) "
                        + "VALUES (:conversationId, 'USER', 'orphan', :now)")
                .param("conversationId", deleted.id())
                .param("now", java.sql.Timestamp.from(NOW)).update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO ai_pending_action "
                        + "(conversation_id, member_id, action_type, payload_json, payload_hash, "
                        + "idempotency_key, status, expires_at, version, created_at) VALUES "
                        + "(:conversationId, 42, 'ADD_TO_CART', '{}', :hash, 'orphan-action', "
                        + "'PENDING', :expiresAt, 0, :now)")
                .param("conversationId", deleted.id()).param("hash", "a".repeat(64))
                .param("expiresAt", java.sql.Timestamp.from(NOW.plusSeconds(60)))
                .param("now", java.sql.Timestamp.from(NOW)).update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO ai_agent_event "
                        + "(conversation_id, message_id, sequence_no, event_type, payload_json, "
                        + "created_at) VALUES (:conversationId, :messageId, 0, 'MESSAGE_STARTED', "
                        + "'{}', :now)")
                .param("conversationId", deleted.id()).param("messageId", deletedMessage.id())
                .param("now", java.sql.Timestamp.from(NOW)).update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO ai_feedback "
                        + "(message_id, member_id, rating, created_at) "
                        + "VALUES (:messageId, 42, 1, :now)")
                .param("messageId", deletedMessage.id())
                .param("now", java.sql.Timestamp.from(NOW)).update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_message WHERE conversation_id = :id")
                .param("id", deleted.id()).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_pending_action WHERE conversation_id = :id")
                .param("id", deleted.id()).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_agent_event WHERE conversation_id = :id")
                .param("id", deleted.id()).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_feedback WHERE message_id = :id")
                .param("id", deletedMessage.id()).query(Long.class).single()).isZero();
    }

    @Test
    void crossOwnerDeleteIs404AndDoesNotDeleteAnything() {
        Conversation owned = conversations.save(Conversation.start(42L, "owned", NOW));
        messages.append(AgentMessage.user(owned.id(), "keep", NOW));

        assertThatThrownBy(() -> conversationService.delete(owned.id(), 99L))
                .hasFieldOrPropertyWithValue("code", "CONVERSATION_NOT_FOUND");
        assertThat(count("ai_conversation", "id", owned.id())).isOne();
        assertThat(count("ai_message", "conversation_id", owned.id())).isOne();
    }

    @Test
    void feedbackInsertRequiresOwnedMessageAndUniquenessIsEnforced() {
        Conversation owned = conversations.save(Conversation.start(42L, "owned", NOW));
        AgentMessage message = messages.append(AgentMessage.user(owned.id(), "m", NOW));
        AgentFeedback first = AgentFeedback.create(message.id(), 42L, 1, "HELPFUL", "ok",
                "eval-1", NOW);

        assertThat(feedback.save(first).id()).isPositive();
        assertThatThrownBy(() -> feedback.save(first))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(feedback.messageIsOwned(message.id(), 99L)).isFalse();
        assertThatThrownBy(() -> feedback.save(AgentFeedback.create(message.id(), 99L, -1,
                "INCORRECT", null, null, NOW))).isInstanceOf(DataIntegrityViolationException.class);
    }

    private long count(String table, String column, long id) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :id")
                .param("id", id).query(Long.class).single();
    }
}
