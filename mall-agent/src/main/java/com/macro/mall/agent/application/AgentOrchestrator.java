package com.macro.mall.agent.application;

import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.MessageRole;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.ConversationTurnLeasePort;
import com.macro.mall.agent.infrastructure.ai.AgentSystemPrompt;
import com.macro.mall.agent.infrastructure.metrics.AgentMetrics;
import com.macro.mall.agent.infrastructure.resilience.AgentResilienceConfiguration.AgentResiliencePolicies;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.MessageAggregator;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

@Service
public class AgentOrchestrator {

    private static final Logger LOGGER = LoggerFactory.getLogger(AgentOrchestrator.class);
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
    private final ConcurrentMap<Long, ConversationTurnGate> turnGates =
            new ConcurrentHashMap<>();
    private ConversationTurnLeasePort turnLeases =
            (conversationId, waitTimeout, leaseDuration) ->
                    ConversationTurnLeasePort.Lease.NONE;

    @Autowired(required = false)
    private AgentMetrics metrics = AgentMetrics.noop();

    @Autowired(required = false)
    private AgentResiliencePolicies resilience = AgentResiliencePolicies.noop();

    @Autowired(required = false)
    void configureConversationTurnLeasePort(ConversationTurnLeasePort turnLeases) {
        this.turnLeases = turnLeases;
    }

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
        Sinks.Many<AgentEvent> sink = Sinks.many().replay().all();
        AtomicBoolean started = new AtomicBoolean();
        return Flux.defer(() -> {
            if (started.compareAndSet(false, true)) {
                startServerExecution(command, sink);
            }
            return sink.asFlux();
        });
    }

    private void startServerExecution(AgentTurnCommand command, Sinks.Many<AgentEvent> sink) {
        AtomicReference<ExecutionState> stateRef = new AtomicReference<>();
        Mono.fromRunnable(() -> {
            ConversationTurnGate gate = acquireTurnGate(command.conversationId());
            Duration turnTimeout = properties.turnTimeout();
            try {
                conversations.findOwned(command.conversationId(), command.memberId())
                        .orElseThrow(() -> AgentApplicationException.notFound(
                                "CONVERSATION_NOT_FOUND"));
                try (ConversationTurnLeasePort.Lease ignored = turnLeases.acquire(
                        command.conversationId(), turnTimeout, turnTimeout.plusSeconds(5))) {
                    messages.append(AgentMessage.user(command.conversationId(), command.content(),
                            clock.now()));
                    AgentMessage assistant = messages.append(AgentMessage.assistantPending(
                            command.conversationId(), AgentSystemPrompt.VERSION, properties.model(),
                            clock.now()));
                    ExecutionState state = ExecutionState.start(command, assistant.id(),
                            UUID.randomUUID().toString(), properties.maxToolCalls(),
                            properties.turnTimeout());
                    stateRef.set(state);
                    if (!state.tryStartExecution()) {
                        return;
                    }
                    try {
                        executeTurn(command, state, sink);
                    } finally {
                        state.markExecutionFinished();
                    }
                }
            } finally {
                releaseTurnGate(command.conversationId(), gate);
            }
        }).subscribeOn(executionPool.turnScheduler())
                .timeout(properties.turnTimeout())
                .onErrorResume(TimeoutException.class, failure -> {
                    ExecutionState state = stateRef.get();
                    if (state == null) {
                        sink.tryEmitError(AgentApplicationException.serviceUnavailable(
                                "TURN_TIMEOUT"));
                        return Mono.empty();
                    }
                    state.requestTurnCancellation();
                    state.cancelCurrentDependency(CANCELLATION_JOIN_BUDGET);
                    state.awaitExecutionFinished(CANCELLATION_JOIN_BUDGET);
                    failTurn(state, "TURN_TIMEOUT", sink);
                    return Mono.empty();
                })
                .onErrorResume(failure -> {
                    ExecutionState state = stateRef.get();
                    if (state == null) {
                        if (failure instanceof AgentApplicationException applicationFailure) {
                            sink.tryEmitError(applicationFailure);
                        } else {
                            String code = containsRejection(failure)
                                    ? "AGENT_BUSY" : "AGENT_EXECUTION_FAILED";
                            sink.tryEmitError(AgentApplicationException.serviceUnavailable(code));
                        }
                    } else {
                        recoverUnexpected(state, sink);
                    }
                    return Mono.empty();
                })
                .doFinally(ignored -> sink.tryEmitComplete())
                .subscribe(ignored -> { }, failure -> sink.tryEmitError(
                        AgentApplicationException.serviceUnavailable("AGENT_EXECUTION_FAILED")));
    }

    private ConversationTurnGate acquireTurnGate(long conversationId) {
        ConversationTurnGate gate = turnGates.compute(conversationId, (ignored, current) -> {
            ConversationTurnGate retained = current == null
                    ? new ConversationTurnGate() : current;
            retained.users++;
            return retained;
        });
        try {
            gate.lock.lockInterruptibly();
            return gate;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            releaseTurnGateReference(conversationId, gate);
            throw new CancellationException("Interrupted while waiting for conversation turn");
        }
    }

    private void releaseTurnGate(long conversationId, ConversationTurnGate gate) {
        gate.lock.unlock();
        releaseTurnGateReference(conversationId, gate);
    }

    private void releaseTurnGateReference(long conversationId, ConversationTurnGate gate) {
        turnGates.computeIfPresent(conversationId, (ignored, current) -> {
            if (current != gate) {
                return current;
            }
            current.users--;
            return current.users == 0 ? null : current;
        });
    }

    private static final class ConversationTurnGate {
        private final ReentrantLock lock = new ReentrantLock(true);
        private int users;
    }

    private void executeTurn(AgentTurnCommand command, ExecutionState state,
                             Sinks.Many<AgentEvent> sink) {
        AgentResponseAssembler.TurnAccumulator structured = assembler.newTurn();
        StringBuilder assistantContent = new StringBuilder();
        AtomicLong firstTokenMs = new AtomicLong(-1L);
        persist(sink, AgentEvents.started(state.conversationId(), state.assistantMessageId(),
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
            ModelResult modelResult = executeModel(prompt, state, sink, assistantContent,
                    firstTokenMs);
            if (state.terminated() || state.turnCancellationRequested()) {
                return;
            }
            if (!modelResult.succeeded()) {
                finishFailure(sink, state, modelResult.errorCode());
                return;
            }
            ChatResponse response = modelResult.response();
            if (response == null || response.getResult() == null
                    || response.getResult().getOutput() == null) {
                finishFailure(sink, state, "MODEL_RESPONSE_INVALID");
                return;
            }
            Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            if (usage != null) {
                int promptTokens = nullableToken(usage.getPromptTokens());
                int completionTokens = nullableToken(usage.getCompletionTokens());
                inputTokens = addTokens(inputTokens, promptTokens);
                outputTokens = addTokens(outputTokens, completionTokens);
                metrics.modelTokens(properties.model(), promptTokens, completionTokens);
            }
            AssistantMessage output = response.getResult().getOutput();
            if (!output.hasToolCalls()) {
                String content = assistantContent.toString();
                if (!state.terminate()) {
                    return;
                }
                messages.completeAssistant(state.assistantMessageId(), content,
                        structured.structuredContent(), inputTokens, outputTokens,
                        Math.max(0L, firstTokenMs.get()),
                        state.elapsedMillis());
                persistTerminal(sink, AgentEvents.completed(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        state.elapsedMillis(), inputTokens, outputTokens, clock.now()));
                return;
            }

            history.add(output);
            List<ToolResponseMessage.ToolResponse> toolResponses = new ArrayList<>();
            for (AssistantMessage.ToolCall requested : output.getToolCalls()) {
                if (state.terminated() || state.turnCancellationRequested()) {
                    return;
                }
                if (!state.consumeToolCall()) {
                    finishFailure(sink, state, "TOOL_BUDGET_EXCEEDED");
                    return;
                }
                ToolCallback callback = callbackByName.get(requested.name());
                if (callback == null) {
                    finishFailure(sink, state, "UNKNOWN_TOOL");
                    return;
                }
                String safeArguments = assembler.auditArguments(requested.name(),
                        requested.arguments());
                long auditId;
                try {
                    auditId = toolCalls.start(state.assistantMessageId(), requested.name(),
                            safeArguments, clock.now());
                } catch (RuntimeException auditFailure) {
                    finishFailure(sink, state, "TOOL_AUDIT_FAILED");
                    return;
                }
                persist(sink, AgentEvents.toolStarted(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        requested.name(), auditId, clock.now()), state);

                ToolResult toolResult = executeTool(callback, requested.arguments(), state);
                if (!toolResult.succeeded()) {
                    toolCalls.fail(auditId, toolResult.errorCode(), toolResult.durationMs());
                    persist(sink, AgentEvents.toolFailed(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            requested.name(), auditId, toolResult.durationMs(),
                            toolResult.errorCode(), clock.now()), state);
                    if (state.turnCancellationRequested()) {
                        return;
                    }
                    finishFailure(sink, state, toolResult.errorCode());
                    return;
                }
                if (state.turnCancellationRequested()) {
                    return;
                }

                String result = toolResult.result();
                structured.record(requested.name(), result);
                toolCalls.succeed(auditId, assembler.auditResult(result),
                        toolResult.durationMs());
                persist(sink, AgentEvents.toolCompleted(state.conversationId(),
                        state.assistantMessageId(), state.nextSequence(), state.traceId(),
                        requested.name(), auditId, toolResult.durationMs(),
                        assembler.resultCount(result), clock.now()), state);
                Map<String, Object> artifact = assembler.artifactData(requested.name(), result);
                if (!artifact.isEmpty()) {
                    persist(sink, AgentEvents.artifact(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            artifact, clock.now()), state);
                }
                Map<String, Object> action = assembler.actionData(requested.name(), result);
                if (!action.isEmpty()) {
                    persist(sink, AgentEvents.actionRequired(state.conversationId(),
                            state.assistantMessageId(), state.nextSequence(), state.traceId(),
                            action, clock.now()), state);
                }
                toolResponses.add(new ToolResponseMessage.ToolResponse(requested.id(),
                        requested.name(), assembler.modelResult(result)));
            }
            history.add(ToolResponseMessage.builder().responses(toolResponses).build());
        }
    }

    private ModelResult executeModel(Prompt prompt, ExecutionState state,
                                     Sinks.Many<AgentEvent> sink,
                                     StringBuilder assistantContent,
                                     AtomicLong firstTokenMs) {
        long startedNanos = System.nanoTime();
        AgentExecutionPool.Execution<ChatResponse> execution;
        try {
            execution = executionPool.submit(() -> {
                return resilience.model(() -> {
                    AtomicReference<ChatResponse> aggregated = new AtomicReference<>();
                    Flux<ChatResponse> raw = chatModel.stream(prompt)
                            .doOnNext(chunk -> appendRawText(chunk, state, sink, assistantContent,
                                    firstTokenMs));
                    new MessageAggregator().aggregate(raw, aggregated::set).blockLast();
                    return aggregated.get();
                });
            });
        } catch (RejectedExecutionException rejected) {
            return recordModel(new ModelResult(null, "AGENT_BUSY"), startedNanos);
        }
        boolean registered = state.registerDependency(execution);
        try {
            if (!registered) {
                boolean joined = state.cancelDependency(execution,
                        CANCELLATION_JOIN_BUDGET);
                return recordModel(cancelledModelResult(joined), startedNanos);
            }
            execution.awaitOutcome();
            Throwable failure = execution.failure();
            if (failure == null) {
                return recordModel(new ModelResult(execution.result(), null), startedNanos);
            }
            return recordModel(new ModelResult(null, containsTimeout(failure)
                    ? "MODEL_TIMEOUT" : containsCircuitOpen(failure)
                    ? "MODEL_CIRCUIT_OPEN" : "MODEL_CALL_FAILED"), startedNanos);
        } catch (InterruptedException interrupted) {
            state.requestTurnCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            Thread.currentThread().interrupt();
            return recordModel(cancelledModelResult(joined), startedNanos);
        } catch (CancellationException cancelled) {
            return recordModel(cancelledModelResult(state.cancelDependency(execution,
                    CANCELLATION_JOIN_BUDGET)), startedNanos);
        } finally {
            state.clearDependency(execution);
        }
    }

    private void appendRawText(ChatResponse chunk, ExecutionState state,
                               Sinks.Many<AgentEvent> sink, StringBuilder assistantContent,
                               AtomicLong firstTokenMs) {
        if (chunk == null || chunk.getResult() == null || chunk.getResult().getOutput() == null) {
            return;
        }
        String delta = chunk.getResult().getOutput().getText();
        if (delta == null || delta.isEmpty() || state.terminated()
                || state.turnCancellationRequested()) {
            return;
        }
        long elapsed = state.elapsedMillis();
        if (firstTokenMs.compareAndSet(-1L, elapsed)) {
            metrics.firstToken(Duration.ofMillis(elapsed), "success");
        }
        assistantContent.append(delta);
        persist(sink, AgentEvents.delta(state.conversationId(), state.assistantMessageId(),
                state.nextSequence(), state.traceId(), delta, clock.now()), state);
    }

    private ModelResult cancelledModelResult(boolean joined) {
        return new ModelResult(null,
                joined ? "MODEL_TIMEOUT" : "MODEL_CANCELLATION_PENDING");
    }

    private ToolResult executeTool(ToolCallback callback, String arguments,
                                   ExecutionState state) {
        long startedNanos = System.nanoTime();
        long sideEffectEpochBeforeCall = state.sideEffectEpoch();
        String toolName = callback.getToolDefinition().name();
        AgentExecutionPool.Execution<String> execution;
        try {
            execution = executionPool.submit(() -> resilience.tool(() -> {
                try {
                    return callback.call(arguments);
                } catch (RuntimeException failure) {
                    LOGGER.warn("Agent tool execution failed: tool={}, failureType={}, arguments={}",
                            toolName, failure.getClass().getSimpleName(),
                            assembler.auditArguments(toolName, arguments));
                    throw failure;
                }
            }));
        } catch (RejectedExecutionException rejected) {
            return recordTool(toolName, new ToolResult(null, "AGENT_BUSY", elapsedMillis(startedNanos)), startedNanos);
        }
        boolean registered = state.registerDependency(execution);
        try {
            if (!registered) {
                return recordTool(toolName, cancelledToolResult(state.cancelDependency(execution,
                        CANCELLATION_JOIN_BUDGET), startedNanos), startedNanos);
            }
            if (execution.awaitOutcome(properties.toolTimeout())) {
                return recordTool(toolName, completedToolResult(execution.result(), execution.failure(), startedNanos), startedNanos);
            }
            state.requestToolCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            if (!joined) {
                return recordTool(toolName, new ToolResult(null, "TOOL_CANCELLATION_PENDING",
                        elapsedMillis(startedNanos)), startedNanos);
            }
            if (state.sideEffectEpoch() != sideEffectEpochBeforeCall
                    && execution.failure() == null) {
                state.clearToolCancellation();
                return recordTool(toolName, new ToolResult(execution.result() == null ? "{}" : execution.result(),
                        null, elapsedMillis(startedNanos)), startedNanos);
            }
            return recordTool(toolName, new ToolResult(null, "TOOL_TIMEOUT", properties.toolTimeout().toMillis()), startedNanos);
        } catch (InterruptedException interrupted) {
            state.requestTurnCancellation();
            boolean joined = state.cancelDependency(execution, CANCELLATION_JOIN_BUDGET);
            Thread.currentThread().interrupt();
            return recordTool(toolName, cancelledToolResult(joined, startedNanos), startedNanos);
        } catch (CancellationException cancelled) {
            return recordTool(toolName, cancelledToolResult(state.cancelDependency(execution,
                    CANCELLATION_JOIN_BUDGET), startedNanos), startedNanos);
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
        return new ToolResult(null, containsCircuitOpen(failure)
                ? "TOOL_CIRCUIT_OPEN" : "TOOL_EXECUTION_FAILED", elapsedMillis(startedNanos));
    }

    private ModelResult recordModel(ModelResult result, long startedNanos) {
        String status = result.succeeded() ? "success"
                : result.errorCode().contains("TIMEOUT") ? "timeout"
                : result.errorCode().contains("CIRCUIT") ? "degraded" : "failed";
        metrics.modelFinished(properties.model(), status,
                Duration.ofMillis(elapsedMillis(startedNanos)), 0, 0);
        if (result.errorCode() != null && result.errorCode().contains("CIRCUIT")) {
            metrics.circuitOpened("model");
            metrics.degraded(result.errorCode());
        }
        return result;
    }

    private ToolResult recordTool(String tool, ToolResult result, long startedNanos) {
        String status = result.succeeded() ? "success"
                : result.errorCode().contains("TIMEOUT") ? "timeout"
                : result.errorCode().contains("CIRCUIT") ? "degraded" : "failed";
        metrics.toolFinished(tool, status, Duration.ofMillis(elapsedMillis(startedNanos)));
        if (result.errorCode() != null && result.errorCode().contains("CIRCUIT")) {
            metrics.circuitOpened("tool");
            metrics.degraded(result.errorCode());
        }
        return result;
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

    private void finishFailure(Sinks.Many<AgentEvent> sink, ExecutionState state, String code) {
        if (!state.terminate()) {
            return;
        }
        messages.failAssistant(state.assistantMessageId(), "", code, state.elapsedMillis());
        persistTerminal(sink, AgentEvents.failed(state.conversationId(),
                state.assistantMessageId(), state.nextSequence(), state.traceId(), code,
                clock.now()));
    }

    private void failTurn(ExecutionState state, String code, Sinks.Many<AgentEvent> sink) {
        if (state.terminate()) {
            messages.failAssistant(state.assistantMessageId(), "", code, state.elapsedMillis());
            persistTerminal(sink, AgentEvents.failed(state.conversationId(),
                    state.assistantMessageId(), state.nextSequence(), state.traceId(), code,
                    clock.now()));
        }
    }

    private void recoverUnexpected(ExecutionState state, Sinks.Many<AgentEvent> sink) {
        try {
            failTurn(state, "AGENT_EXECUTION_FAILED", sink);
        } catch (RuntimeException persistenceFailure) {
            sink.tryEmitError(AgentApplicationException.serviceUnavailable(
                    "AGENT_PERSISTENCE_FAILED"));
        }
    }

    private void persist(Sinks.Many<AgentEvent> sink, AgentEvent event, ExecutionState state) {
        if (state.terminated()) {
            return;
        }
        events.append(event);
        sink.emitNext(event, Sinks.EmitFailureHandler.busyLooping(Duration.ofMillis(100)));
    }

    private void persistTerminal(Sinks.Many<AgentEvent> sink, AgentEvent event) {
        events.append(event);
        sink.emitNext(event, Sinks.EmitFailureHandler.busyLooping(Duration.ofMillis(100)));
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

    private static boolean containsRejection(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (current instanceof RejectedExecutionException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean containsCircuitOpen(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (current instanceof CallNotPermittedException) {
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
