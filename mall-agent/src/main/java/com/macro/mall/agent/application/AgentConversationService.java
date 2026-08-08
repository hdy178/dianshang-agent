package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgentConversationService {

    private final ConversationRepository conversations;
    private final AgentMessageRepository messages;
    private final AgentClock clock;

    public AgentConversationService(ConversationRepository conversations,
                                    AgentMessageRepository messages, AgentClock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.clock = clock;
    }

    public Conversation create(long memberId, String title) {
        requireMember(memberId);
        String normalized = title == null ? "" : title.trim();
        if (normalized.isEmpty() || normalized.length() > 120) {
            throw AgentApplicationException.badRequest("INVALID_TITLE");
        }
        return conversations.save(Conversation.start(memberId, normalized, clock.now()));
    }

    public ConversationPage list(long memberId, int page, int size) {
        requireMember(memberId);
        if (page < 0 || size < 1 || size > 50) {
            throw AgentApplicationException.badRequest("INVALID_PAGINATION");
        }
        long offset;
        try {
            offset = Math.multiplyExact((long) page, size);
        } catch (ArithmeticException overflow) {
            throw AgentApplicationException.badRequest("INVALID_PAGINATION");
        }
        List<Conversation> found = conversations.findOwnedPage(memberId, size + 1, offset);
        boolean hasNext = found.size() > size;
        List<Conversation> items = hasNext ? List.copyOf(found.subList(0, size)) : List.copyOf(found);
        return new ConversationPage(items, page, size, hasNext);
    }

    public Conversation requireOwned(long conversationId, long memberId) {
        requirePositive(conversationId);
        requireMember(memberId);
        return conversations.findOwned(conversationId, memberId)
                .orElseThrow(() -> AgentApplicationException.notFound("CONVERSATION_NOT_FOUND"));
    }

    public ConversationDetails detail(long conversationId, long memberId) {
        Conversation conversation = requireOwned(conversationId, memberId);
        return new ConversationDetails(conversation,
                messages.findOwnedConversation(conversationId, memberId));
    }

    @Transactional
    public void delete(long conversationId, long memberId) {
        requireOwned(conversationId, memberId);
        if (!conversations.deleteOwnedCascade(conversationId, memberId)) {
            throw AgentApplicationException.notFound("CONVERSATION_NOT_FOUND");
        }
    }

    private static void requireMember(long memberId) {
        if (memberId < 1) {
            throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        }
    }

    private static void requirePositive(long id) {
        if (id < 1) {
            throw AgentApplicationException.badRequest("INVALID_ID");
        }
    }

    public record ConversationPage(List<Conversation> items, int page, int size,
                                   boolean hasNext) {
    }

    public record ConversationDetails(Conversation conversation, List<AgentMessage> messages) {
    }
}
