package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
public class AgentEventReplayService {

    private final AgentMessageRepository messages;
    private final AgentEventRepository events;

    public AgentEventReplayService(AgentMessageRepository messages, AgentEventRepository events) {
        this.messages = messages;
        this.events = events;
    }

    public Flux<AgentEvent> replay(long conversationId, long messageId, long memberId,
                                   String lastEventId) {
        if (conversationId < 1 || messageId < 1) {
            throw AgentApplicationException.badRequest("INVALID_ID");
        }
        if (memberId < 1) {
            throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        }
        long after = parseLastEventId(lastEventId);
        if (!messages.existsOwned(conversationId, messageId, memberId)) {
            throw AgentApplicationException.notFound("MESSAGE_NOT_FOUND");
        }
        return Flux.fromIterable(events.replayOwned(conversationId, messageId, memberId, after));
    }

    private static long parseLastEventId(String value) {
        if (value == null) {
            return -1L;
        }
        try {
            long parsed = Long.parseLong(value);
            if (parsed < 0) {
                throw AgentApplicationException.badRequest("INVALID_LAST_EVENT_ID");
            }
            return parsed;
        } catch (NumberFormatException invalid) {
            throw AgentApplicationException.badRequest("INVALID_LAST_EVENT_ID");
        }
    }
}
