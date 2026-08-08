package com.macro.mall.agent.application;

import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.MessageRole;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.infrastructure.ai.AgentSystemPrompt;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
public class AgentOrchestrator {

    private static final int HISTORY_LIMIT = 40;
    private static final Duration CANCELLATION_JOIN_BUDGET = Duration.ofMillis(100);

    private final ChatModel chatModel;
    private final ShoppingToolFactory toolFactory;
    private final ConversationRepository conversations;
    private final AgentMessageRepository messages;
    private final AgentToolCallRepository toolCalls;
    private final AgentEventRepository events;
    private final AgentProperties properties;
    private final AgentClock clock;
    private final AgentResponseAssembler assembler;
    private final AgentExecutionPool executionPool;

    public AgentOrchestrator(ChatModel chatModel, ShoppingToolFactory toolFactory,
                             ConversationRepository conversations, AgentMessageRepository messages,
                             AgentToolCallRepository toolCalls, AgentEventRepository events,
                             AgentProperties properties, AgentClock clock,
                             AgentResponseAssembler assembler,
                             AgentExecutionPool executionPool) {
        this.chatModel = chatModel;
        this.toolFactory = toolFactory;
        this.conversations = conversations;
        this.messages = messages;
        this.toolCalls = toolCalls;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
        this.assembler = assembler;
        this.executionPool = executionPool;
    }

    public Flux<AgentEvent> stream(AgentTurnCommand command) {
        Flux<AgentEvent> serverOwned = Flux.defer(() -> {
            conversations.findOwned(command.conversationId(), command.memberId())
                    .orElseThrow(() -> AgentApplicationException.notFound(
                            "CONVERSATION_NOT_FOUND"));
            messages.append(AgentMessage.user(command.conversationId(), command.content(),
                    clock.now()));
            AgentMessage assistant = messages.append(AgentMessage.assistantPending(
                    command.conversationId(), AgentSystemPrompt.VERSION, properties.model(),
                    clock.now()));
            ExecutionState state = ExecutionState.start(command, assistant.id(),
                    UUID.randomUUID().toString(), properties.maxToolCalls(),
                    properties.turnTimeout());
            Mono<List<AgentEvent>> work = Mono.fromCallable(() -> {
                        if (!state.tryStartExecution()) {
                            return List.<AgentEvent>of();
                        }
                        try {
                            return executeTurn(command, state);
                        } finally {
                            state.markExecutionFinished();
                        }
                    })
                    .doOnCancel(state::requestTurnCancellation)
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(properties.turnTimeout())
                    .onErrorResume(TimeoutException.class, failure -> {
                        state.requestTurnCancellation();
                        state.cancelCurrentDependency(CANCELLATION_JOIN_BUDGET);
                        state.awaitExecutionFinished(CANCELLATION_JOIN_BUDGET);
                        return Mono.just(failTurn(state, "TURN_TIMEOUT"));
                    });
            return work
                    .flatMapMany(Flux::fromIterable)
                    .onErrorResume(failure -> recoverUnexpected(state));
        });
        return serverOwned.cache();
    }

    private List<AgentEvent> executeTurn(AgentTurnCommand command, ExecutionState state) {
        List<AgentEvent> emitted = new ArrayList<>();
        persist(emitted, AgentEvents.started(state.conversationId(), state.assistantMessageId(),
                state.nextSequence(), state.traceId(), clock.now()), state);

        AgentExecutionContext context = new AgentExecutionContext(state.memberId(),
                state.conversationId(), state.assistantMessageId(), state.traceId(),
                state::requireSideEffectAllowed);
        ToolCallback[] callbacks = toolFactory.create(context);
        Map<String, ToolCallback> callbackByName = new LinkedHashMap<>();
        Arrays.stream(callbacks).forEach(callback -> callbackByName.put(
                callback.getToolDefinition().name(), callback));
        List<Message> history = buildHistory(command, state.assistantMessageId());
        ToolCallingChatOptions options = OpenAiChatOptions.builder()
                .model(properties.model())
                .toolCallbacks(callbacks)
                .internalToolExecutionEnabled(false)
                .build();
        int inputTokens = 0;
        int outputTokens = 0;

        while (!state.terminated() && !state.turnCancellationRequested()) {
            Prompt prompt = new Prompt(List.copyOf(history), options);
            ModelResult modelResult = executeModel(prompt, state);
            if (state.terminated() || state.turnCancellationRequested()) {
                return emitted;
            }
            if (!modelResult.succeeded()) {
                return finishFailure(emitted, state, modelResult.errorCode());
            }
            ChatResponse response = modelResult.response();
            if (response == null || response.getResult() == null
                    || response.getResult().getOutput() == null) {
                return finishFailure(emitted, state, "MODEL_RESPONSE_INVALID");
            }
            Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            if (usage != null) {
                inputTokens = addTokens(inputTokens, nullableToken(usage.getPromptTokens()));
                outputTokens = addTokens(outputTokens,
                        nullableToken(usage.getCompletionTokens()));
            }
            AssistantMessage output = response.getResult().getOutput();
            if (!output.hasToolCalls()) {
                String content = output.getText() == null ? "" : output.getText();
                if (!content.isBlank()) {
                    persist(emitted, AgentEvents.delta(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            content, clock.now()), state);
                }
                if (!state.terminate()) {
                    return emitted;
                }
                messages.completeAssistant(state.assistantMessageId(), content,
                        assembler.structuredContent(), inputTokens, outputTokens, 0L,
                        state.elapsedMillis());
                persistTerminal(emitted, AgentEvents.completed(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        state.elapsedMillis(), inputTokens, outputTokens, clock.now()));
                return emitted;
            }

            history.add(output);
            List<ToolResponseMessage.ToolResponse> toolResponses = new ArrayList<>();
            for (AssistantMessage.ToolCall requested : output.getToolCalls()) {
                if (state.terminated() || state.turnCancellationRequested()) {
                    return emitted;
                }
                if (!state.consumeToolCall()) {
                    return finishFailure(emitted, state, "TOOL_BUDGET_EXCEEDED");
                }
                ToolCallback callback = callbackByName.get(requested.name());
                if (callback == null) {
                    return finishFailure(emitted, state, "UNKNOWN_TOOL");
                }
                String safeArguments = assembler.auditArguments(requested.name(),
                        requested.arguments());
                long auditId;
                try {
                    auditId = toolCalls.start(state.assistantMessageId(), requested.name(),
                            safeArguments, clock.now());
                } catch (RuntimeException auditFailure) {
                    return finishFailure(emitted, state, "TOOL_AUDIT_FAILED");
                }
                persist(emitted, AgentEvents.toolStarted(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        requested.name(), auditId, clock.now()), state);

                ToolResult toolResult = executeTool(callback, requested.arguments(), state);
                if (!toolResult.succeeded()) {
                    toolCalls.fail(auditId, toolResult.errorCode(), toolResult.durationMs());
                    persist(emitted, AgentEvents.toolFailed(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            requested.name(), auditId, toolResult.durationMs(),
                            toolResult.errorCode(), clock.now()), state);
                    if (state.turnCancellationRequested()) {
                        return emitted;
                    }
                    return finishFailure(emitted, state, toolResult.errorCode());
                }
                if (state.turnCancellationRequested()) {
                    return emitted;
                }

                String result = toolResult.result();
                toolCalls.succeed(auditId, assembler.auditResult(result),
                        toolResult.durationMs());
                persist(emitted, AgentEvents.toolCompleted(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        requested.name(), auditId, toolResult.durationMs(),
                        assembler.resultCount(result), clock.now()), state);
                Map<String, Object> artifact = assembler.artifactData(requested.name(), result);
                if (!artifact.isEmpty()) {
                    persist(emitted, AgentEvents.artifact(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            artifact, clock.now()), state);
                }
                Map<String, Object> action = assembler.actionData(requested.name(), result);
                if (!action.isEmpty()) {
                    persist(emitted, AgentEvents.actionRequired(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            action, clock.now()), state);
                }
                toolResponses.add(new ToolResponseMessage.ToolResponse(requested.id(),
                        requested.name(), assembler.modelResult(result)));
            }
            history.add(ToolResponseMessage.builder().responses(toolResponses).build());
        }
        return emitted;
    }

    private ModelResult executeModel(Prompt prompt, ExecutionState state) {
        AgentExecutionPool.Execution<ChatResponse> execution;
        try {
            execution = executionPool.submit(() -> chatModel.call(prompt));
        } catch (RejectedExecutionException rejected) {
            return new ModelResult(null, "AGENT_BUSY");
        }
        boolean registered = state.registerDependency(execution);
        try {
            if (!registered) {
                boolean joined = state.cancelDependency(execution,
                        CANCELLATION_JOIN_BUDGET);
                return cancelledModelResult(joined);
            }
            execution.awaitOutcome();
            Throwable failure = execution.failure();
            if (failure == null) {
                return new ModelResult(execution.result(), null);
            }
            return new ModelResult(null, containsTimeout(failure)
                    ? "MODEL_TIMEOUT" : "MODEL_CALL_FAILED");
        } catch (InterruptedException interrupted) {
            state.requestTurnCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            Thread.currentThread().interrupt();
            return cancelledModelResult(joined);
        } catch (CancellationException cancelled) {
            return cancelledModelResult(state.cancelDependency(execution,
                    CANCELLATION_JOIN_BUDGET));
        } finally {
            state.clearDependency(execution);
        }
    }

    private ModelResult cancelledModelResult(boolean joined) {
        return new ModelResult(null,
                joined ? "MODEL_TIMEOUT" : "MODEL_CANCELLATION_PENDING");
    }

    private ToolResult executeTool(ToolCallback callback, String arguments,
                                   ExecutionState state) {
        long startedNanos = System.nanoTime();
        long sideEffectEpochBeforeCall = state.sideEffectEpoch();
        AgentExecutionPool.Execution<String> execution;
        try {
            execution = executionPool.submit(() -> callback.call(arguments));
        } catch (RejectedExecutionException rejected) {
            return new ToolResult(null, "AGENT_BUSY", elapsedMillis(startedNanos));
        }
        boolean registered = state.registerDependency(execution);
        try {
            if (!registered) {
                return cancelledToolResult(state.cancelDependency(execution,
                        CANCELLATION_JOIN_BUDGET), startedNanos);
            }
            if (execution.awaitOutcome(properties.toolTimeout())) {
                return completedToolResult(execution.result(), execution.failure(), startedNanos);
            }
            state.requestToolCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            if (!joined) {
                return new ToolResult(null, "TOOL_CANCELLATION_PENDING",
                        elapsedMillis(startedNanos));
            }
            if (state.sideEffectEpoch() != sideEffectEpochBeforeCall
                    && execution.failure() == null) {
                state.clearToolCancellation();
                return new ToolResult(execution.result() == null ? "{}" : execution.result(),
                        null, elapsedMillis(startedNanos));
            }
            return new ToolResult(null, "TOOL_TIMEOUT", properties.toolTimeout().toMillis());
        } catch (InterruptedException interrupted) {
            state.requestTurnCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            Thread.currentThread().interrupt();
            return cancelledToolResult(joined, startedNanos);
        } catch (CancellationException cancelled) {
            return cancelledToolResult(state.cancelDependency(execution,
                    CANCELLATION_JOIN_BUDGET), startedNanos);
        } finally {
            state.clearDependency(execution);
        }
    }

    private ToolResult cancelledToolResult(boolean joined, long startedNanos) {
        return new ToolResult(null,
                joined ? "TOOL_TIMEOUT" : "TOOL_CANCELLATION_PENDING",
                elapsedMillis(startedNanos));
    }

    private ToolResult completedToolResult(String result, Throwable failure,
                                           long startedNanos) {
        if (failure == null) {
            return new ToolResult(result == null ? "{}" : result, null,
                    elapsedMillis(startedNanos));
        }
        if (containsTimeout(failure)) {
            return new ToolResult(null, "TOOL_TIMEOUT", properties.toolTimeout().toMillis());
        }
        return new ToolResult(null, "TOOL_EXECUTION_FAILED", elapsedMillis(startedNanos));
    }

    private List<Message> buildHistory(AgentTurnCommand command, long pendingAssistantId) {
        List<Message> history = new ArrayList<>();
        history.add(new SystemMessage(AgentSystemPrompt.TEXT));
        List<AgentMessage> stored = messages.findConversationHistory(command.conversationId(),
                HISTORY_LIMIT);
        if (stored != null) {
            for (AgentMessage message : stored) {
                if (message.id() != null && message.id() == pendingAssistantId) {
                    continue;
                }
                if (message.content() == null || message.content().isBlank()) {
                    continue;
                }
                if (message.role() == MessageRole.USER) {
                    history.add(new UserMessage(message.content()));
                } else if (message.role() == MessageRole.ASSISTANT) {
                    history.add(new AssistantMessage(message.content()));
                }
            }
        }
        if (history.stream().noneMatch(message -> message instanceof UserMessage)) {
            history.add(new UserMessage(command.content()));
        }
        return history;
    }

    private List<AgentEvent> finishFailure(List<AgentEvent> emitted, ExecutionState state,
                                           String code) {
        if (!state.terminate()) {
            return emitted;
        }
        messages.failAssistant(state.assistantMessageId(), "", code, state.elapsedMillis());
        persistTerminal(emitted, AgentEvents.failed(state.conversationId(),
                state.assistantMessageId(), state.nextSequence(), state.traceId(), code,
                clock.now()));
        return emitted;
    }

    private List<AgentEvent> failTurn(ExecutionState state, String code) {
        List<AgentEvent> emitted = new ArrayList<>();
        if (state.terminate()) {
            messages.failAssistant(state.assistantMessageId(), "", code, state.elapsedMillis());
            persistTerminal(emitted, AgentEvents.failed(state.conversationId(),
                    state.assistantMessageId(), state.nextSequence(), state.traceId(), code,
                    clock.now()));
        }
        return emitted;
    }

    private Flux<AgentEvent> recoverUnexpected(ExecutionState state) {
        try {
            return Flux.fromIterable(failTurn(state, "AGENT_EXECUTION_FAILED"));
        } catch (RuntimeException persistenceFailure) {
            return Flux.error(AgentApplicationException.serviceUnavailable(
                    "AGENT_PERSISTENCE_FAILED"));
        }
    }

    private void persist(List<AgentEvent> target, AgentEvent event, ExecutionState state) {
        if (state.terminated()) {
            return;
        }
        events.append(event);
        target.add(event);
    }

    private void persistTerminal(List<AgentEvent> target, AgentEvent event) {
        events.append(event);
        target.add(event);
    }

    private static int nullableToken(Integer tokenCount) {
        return tokenCount == null || tokenCount < 0 ? 0 : tokenCount;
    }

    private static int addTokens(int accumulated, int additional) {
        long total = (long) accumulated + additional;
        return total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;
    }

    private static long elapsedMillis(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private static boolean containsTimeout(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (current instanceof TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private record ToolResult(String result, String errorCode, long durationMs) {

        boolean succeeded() {
            return errorCode == null;
        }
    }

    private record ModelResult(ChatResponse response, String errorCode) {

        boolean succeeded() {
            return errorCode == null;
        }
    }
}
