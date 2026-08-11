package com.macro.mall.agent.api;

import static com.macro.mall.agent.api.dto.AgentApiModels.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.api.sse.AgentSseMapper;
import com.macro.mall.agent.api.sse.AgentSseKeepAlive;
import com.macro.mall.agent.api.sse.AgentSseMapper.AgentSseData;
import com.macro.mall.agent.application.AgentConversationService;
import com.macro.mall.agent.application.AgentEventReplayService;
import com.macro.mall.agent.application.AgentOrchestrator;
import com.macro.mall.agent.application.AgentTurnCommand;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/agent/conversations")
@Validated
public class AgentConversationController {

    private final CurrentMemberPort currentMember;
    private final AgentConversationService conversations;
    private final AgentOrchestrator orchestrator;
    private final AgentEventReplayService replay;
    private final AgentSseMapper sse;
    private final AgentSseKeepAlive keepAlive;
    private final ObjectMapper json;

    public AgentConversationController(CurrentMemberPort currentMember,
                                       AgentConversationService conversations,
                                       AgentOrchestrator orchestrator,
                                       AgentEventReplayService replay, AgentSseMapper sse,
                                       ObjectProvider<AgentSseKeepAlive> keepAlive,
                                       ObjectMapper json) {
        this.currentMember = currentMember;
        this.conversations = conversations;
        this.orchestrator = orchestrator;
        this.replay = replay;
        this.sse = sse;
        this.keepAlive = keepAlive.getIfAvailable(AgentSseKeepAlive::new);
        this.json = json;
    }

    @PostMapping
    public CommonResult<ConversationResponse> create(
            @Valid @RequestBody CreateConversationRequest request) {
        return CommonResult.success(ConversationResponse.from(
                conversations.create(memberId(), request.title())));
    }

    @GetMapping
    public CommonResult<ConversationPageResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return CommonResult.success(ConversationPageResponse.from(
                conversations.list(memberId(), page, size)));
    }

    @GetMapping("/{id}")
    public CommonResult<ConversationDetailResponse> detail(@PathVariable @Positive long id) {
        return CommonResult.success(ConversationDetailResponse.from(
                conversations.detail(id, memberId()), json));
    }

    @DeleteMapping("/{id}")
    public CommonResult<Void> delete(@PathVariable @Positive long id) {
        conversations.delete(id, memberId());
        return CommonResult.success(null);
    }

    @PostMapping(path = "/{conversationId}/messages",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AgentSseData>> send(
            @PathVariable @Positive long conversationId,
            @Valid @RequestBody SendAgentMessageRequest request) {
        long owner = memberId();
        conversations.requireOwned(conversationId, owner);
        return keepAlive.wrap(orchestrator.stream(
                new AgentTurnCommand(conversationId, owner, request.content()))
                .map(sse::toProtocolSafeServerSentEvent));
    }

    @GetMapping(path = "/{conversationId}/messages/{messageId}/events",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AgentSseData>> replay(
        @PathVariable @Positive long conversationId,
        @PathVariable @Positive long messageId,
        @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId) {
        String validatedLastEventId = validateLastEventId(lastEventId);
        return keepAlive.wrap(replay.replay(conversationId, messageId, memberId(),
                validatedLastEventId).map(sse::toProtocolSafeServerSentEvent));
    }

    private static String validateLastEventId(String value) {
        if (value == null) return null;
        try {
            if (Long.parseLong(value) < 0) {
                throw com.macro.mall.agent.application.AgentApplicationException.badRequest(
                        "INVALID_LAST_EVENT_ID");
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw com.macro.mall.agent.application.AgentApplicationException.badRequest(
                    "INVALID_LAST_EVENT_ID");
        }
    }

    private long memberId() {
        long value = currentMember.requireMemberId();
        if (value < 1) {
            throw com.macro.mall.agent.application.AgentApplicationException.unauthorized(
                    "AUTHENTICATION_REQUIRED");
        }
        return value;
    }
}
