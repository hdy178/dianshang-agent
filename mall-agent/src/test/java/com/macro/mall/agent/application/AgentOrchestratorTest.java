package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.ConversationStatus;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.ConversationTurnLeasePort;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import reactor.core.publisher.Flux;
import reactor.core.Disposable;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

class AgentOrchestratorTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    private final ChatModel chatModel = mock(ChatModel.class);
    private final ShoppingToolFactory toolFactory = mock(ShoppingToolFactory.class);
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final AgentMessageRepository messages = mock(AgentMessageRepository.class);
    private final AgentToolCallRepository toolCalls = mock(AgentToolCallRepository.class);
    private final AgentEventRepository events = mock(AgentEventRepository.class);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final List<AgentEvent> persisted = Collections.synchronizedList(new ArrayList<>());
    private AgentOrchestrator orchestrator;
    private AgentExecutionPool executionPool;

    @BeforeEach
    void setUp() {
        executionPool = new AgentExecutionPool(4, 16);
        when(conversations.findOwned(7L, 42L)).thenReturn(Optional.of(new Conversation(
                7L, 42L, "owned", ConversationStatus.ACTIVE, "SPRING_AI", NOW, NOW, NOW, 0L)));
        AtomicLong messageIds = new AtomicLong(100L);
        when(messages.append(any())).thenAnswer(invocation -> withId(
                invocation.getArgument(0), messageIds.incrementAndGet()));
        when(toolCalls.start(anyLong(), anyString(), anyString(), any())).thenReturn(501L);
        doAnswer(invocation -> {
            persisted.add(invocation.getArgument(0));
            return null;
        }).when(events).append(any());
        when(toolFactory.create(any())).thenAnswer(invocation -> new ToolCallback[] {
                callback("searchProducts", arguments -> "{\"products\":[]}")
        });
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofSeconds(45), Duration.ofSeconds(3)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);
    }

    @AfterEach
    void closeExecutionPool() {
        executionPool.close();
    }

    @Test
    void persistsOwnedUserAndPendingAssistantBeforeCallingModel() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));

        StepVerifier.create(orchestrator.stream(command()))
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_STARTED)
                .expectNextMatches(event -> event.type() == AgentEventType.TEXT_DELTA)
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_COMPLETED)
                .verifyComplete();

        InOrder order = inOrder(conversations, messages, chatModel);
        order.verify(conversations).findOwned(7L, 42L);
        order.verify(messages, times(2)).append(any());
        order.verify(chatModel).stream(any(Prompt.class));
        verify(messages).completeAssistant(anyLong(), org.mockito.ArgumentMatchers.eq("done"),
                anyString(), anyInt(), anyInt(), anyLong(), anyLong());
    }

    @Test
    void acquiresAndReleasesCrossInstanceLeaseForTheWholeTurn() {
        ConversationTurnLeasePort leases = mock(ConversationTurnLeasePort.class);
        ConversationTurnLeasePort.Lease lease = mock(ConversationTurnLeasePort.Lease.class);
        when(leases.acquire(7L, Duration.ofSeconds(45), Duration.ofSeconds(50)))
                .thenReturn(lease);
        orchestrator.configureConversationTurnLeasePort(leases);
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));

        StepVerifier.create(orchestrator.stream(command()))
                .thenConsumeWhile(event -> true)
                .verifyComplete();

        InOrder order = inOrder(conversations, leases, messages, chatModel, lease);
        order.verify(conversations).findOwned(7L, 42L);
        order.verify(leases).acquire(7L, Duration.ofSeconds(45), Duration.ofSeconds(50));
        order.verify(messages, times(2)).append(any());
        order.verify(chatModel).stream(any(Prompt.class));
        order.verify(lease).close();
    }

    @Test
    void rejectsConversationOwnedByAnotherMemberBeforeAnyPersistenceOrModelCall() {
        ConversationTurnLeasePort leases = mock(ConversationTurnLeasePort.class);
        orchestrator.configureConversationTurnLeasePort(leases);
        when(conversations.findOwned(7L, 99L)).thenReturn(Optional.empty());

        StepVerifier.create(orchestrator.stream(new AgentTurnCommand(7L, 99L, "find a phone")))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(AgentApplicationException.class);
                    assertThat(((AgentApplicationException) error).code())
                            .isEqualTo("CONVERSATION_NOT_FOUND");
                })
                .verify();

        verify(messages, never()).append(any());
        verify(chatModel, never()).stream(any(Prompt.class));
        verifyNoInteractions(leases);
    }

    @Test
    void disablesInternalExecutionAndUsesCallbacksCreatedForAuthenticatedTurn() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));

        StepVerifier.create(orchestrator.stream(command())).thenConsumeWhile(event -> true).verifyComplete();

        ArgumentCaptor<AgentExecutionContext> context = ArgumentCaptor.forClass(AgentExecutionContext.class);
        verify(toolFactory).create(context.capture());
        assertThat(context.getValue().memberId()).isEqualTo(42L);
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        assertThat(prompt.getValue().getOptions()).isInstanceOf(ToolCallingChatOptions.class);
        ToolCallingChatOptions options = (ToolCallingChatOptions) prompt.getValue().getOptions();
        assertThat(options.getInternalToolExecutionEnabled()).isFalse();
        assertThat(options.getToolCallbacks()).hasSize(1);
    }

    @Test
    void executesFiveCallsButNeverExecutesTheSixth() {
        ToolCallback callback = callback("searchProducts", arguments -> "{\"products\":[]}");
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {callback});
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(toolCalls(6)));

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result).isNotNull();
        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TOOL_BUDGET_EXCEEDED");
        assertThat(result.get(result.size() - 1).type()).isEqualTo(AgentEventType.MESSAGE_FAILED);
        verify(toolCalls, times(5)).start(anyLong(), anyString(), anyString(), any());
        verify(messages).failAssistant(anyLong(), anyString(),
                org.mockito.ArgumentMatchers.eq("TOOL_BUDGET_EXCEEDED"), anyLong());
    }

    @Test
    void toolFailureIsAuditedAndExposedOnlyAsStableDomainEvents() {
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {
                callback("searchProducts", arguments -> {
                    throw new IllegalStateException("secret backend stack");
                })
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(toolCalls(1)));

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result).extracting(AgentEvent::type)
                .contains(AgentEventType.TOOL_STARTED, AgentEventType.TOOL_FAILED,
                        AgentEventType.MESSAGE_FAILED);
        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TOOL_EXECUTION_FAILED");
        assertThat(result).allSatisfy(event -> assertThat(event.toString())
                .doesNotContain("secret backend stack"));
        verify(toolCalls).fail(org.mockito.ArgumentMatchers.eq(501L),
                org.mockito.ArgumentMatchers.eq("TOOL_EXECUTION_FAILED"),
                org.mockito.ArgumentMatchers.longThat(duration -> duration >= 0L));
        verify(messages).failAssistant(anyLong(), anyString(),
                org.mockito.ArgumentMatchers.eq("TOOL_EXECUTION_FAILED"), anyLong());
    }

    @Test
    void toolTimeoutFailsTurnWithStableCode() {
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {
                callback("searchProducts", arguments -> {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    return "{}";
                })
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(toolCalls(1)));
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofSeconds(2), Duration.ofMillis(20)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TOOL_TIMEOUT");
        verify(toolCalls).fail(501L, "TOOL_TIMEOUT", 20L);
    }

    @Test
    void turnTimeoutCompletesPendingAssistantAsFailed() {
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            Thread.sleep(200);
            return response(text("late"));
        });
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofMillis(20), Duration.ofSeconds(1)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TURN_TIMEOUT");
        verify(messages).failAssistant(anyLong(), anyString(),
                org.mockito.ArgumentMatchers.eq("TURN_TIMEOUT"), anyLong());
    }

    @Test
    void turnTimeoutInterruptsModelAndNeverLateCompletesOrFailsTwice() throws Exception {
        CountDownLatch modelStarted = new CountDownLatch(1);
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            modelStarted.countDown();
            try {
                Thread.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return response(text("late result"));
        });
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofMillis(20), Duration.ofSeconds(1)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();
        assertThat(modelStarted.await(1, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(250);

        assertThat(result).isNotNull();
        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TURN_TIMEOUT");
        verify(messages, never()).completeAssistant(anyLong(), anyString(), anyString(), anyInt(),
                anyInt(), anyLong(), anyLong());
        verify(messages, times(1)).failAssistant(anyLong(), anyString(),
                org.mockito.ArgumentMatchers.eq("TURN_TIMEOUT"), anyLong());
        assertThat(persisted).filteredOn(event -> event.type() == AgentEventType.MESSAGE_FAILED)
                .hasSize(1);
    }

    @Test
    void turnDeadlineDoesNotWaitForeverForModelThatIgnoresInterrupt() throws Exception {
        CountDownLatch modelStarted = new CountDownLatch(1);
        CountDownLatch modelInterrupted = new CountDownLatch(1);
        CountDownLatch releaseModel = new CountDownLatch(1);
        CountDownLatch modelExited = new CountDownLatch(1);
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            modelStarted.countDown();
            awaitIgnoringInterrupt(releaseModel, modelInterrupted);
            modelExited.countDown();
            return response(text("late ignored-interrupt result"));
        });
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofMillis(40), Duration.ofSeconds(1)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        Future<List<AgentEvent>> response = caller.submit(
                () -> orchestrator.stream(command()).collectList().block());

        try {
            assertThat(modelStarted.await(1, TimeUnit.SECONDS)).isTrue();
            List<AgentEvent> result = response.get(1, TimeUnit.SECONDS);
            int persistedAtTerminal = persisted.size();

            assertThat(result).isNotNull();
            assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TURN_TIMEOUT");
            assertThat(modelInterrupted.await(1, TimeUnit.SECONDS)).isTrue();
            releaseModel.countDown();
            assertThat(modelExited.await(1, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(100);
            assertThat(persisted).hasSize(persistedAtTerminal);
            verify(messages, never()).completeAssistant(anyLong(), anyString(), anyString(),
                    anyInt(), anyInt(), anyLong(), anyLong());
            verify(messages, times(1)).failAssistant(anyLong(), anyString(),
                    org.mockito.ArgumentMatchers.eq("TURN_TIMEOUT"), anyLong());
        } finally {
            releaseModel.countDown();
            caller.shutdownNow();
            caller.awaitTermination(1, TimeUnit.SECONDS);
        }
    }

    @Test
    void toolTimeoutPreventsPrepareFromStartingAfterDelayedPureStage() throws Exception {
        PendingActionService pendingActions = mock(PendingActionService.class);
        CountDownLatch pureStageStarted = new CountDownLatch(1);
        when(toolFactory.create(any())).thenAnswer(invocation -> {
            AgentExecutionContext context = invocation.getArgument(0);
            return new ToolCallback[] {callback("prepareAddToCart", arguments -> {
                pureStageStarted.countDown();
                try {
                    Thread.sleep(200);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                requireSideEffectAllowed(context);
                pendingActions.prepare(7L, 42L,
                        new com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload(
                                10L, 101L, 2), "test-idempotency");
                return "{\"pendingActionId\":77}";
            })};
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", "prepareAddToCart",
                                "{\"productId\":10,\"skuId\":101,\"quantity\":2}")))
                        .build())))));
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofSeconds(2), Duration.ofMillis(20)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();
        assertThat(pureStageStarted.await(1, TimeUnit.SECONDS)).isTrue();

        assertThat(result).isNotNull();
        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("TOOL_TIMEOUT");
        verify(pendingActions, org.mockito.Mockito.after(250).never())
                .prepare(anyLong(), anyLong(), any(), anyString());
    }

    @Test
    void toolTimeoutAbandonsIgnoredInterruptBeforePrepareGateWithoutLateWrite() throws Exception {
        CountDownLatch toolStarted = new CountDownLatch(1);
        CountDownLatch releaseTool = new CountDownLatch(1);
        CountDownLatch toolExited = new CountDownLatch(1);
        PendingActionService pendingActions = mock(PendingActionService.class);
        when(toolFactory.create(any())).thenAnswer(invocation -> {
            AgentExecutionContext context = invocation.getArgument(0);
            return new ToolCallback[] {callback("prepareAddToCart", arguments -> {
                try {
                    toolStarted.countDown();
                    awaitIgnoringInterrupt(releaseTool);
                    context.requireSideEffectAllowed();
                    pendingActions.prepare(7L, 42L,
                            new com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload(
                                    10L, 101L, 2), "test-orphan-idempotency");
                    return "{\"pendingActionId\":77}";
                } finally {
                    toolExited.countDown();
                }
            })};
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", "prepareAddToCart",
                                "{\"productId\":10,\"skuId\":101,\"quantity\":2}")))
                        .build())))));
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofSeconds(2), Duration.ofMillis(20)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        Future<List<AgentEvent>> response = caller.submit(
                () -> orchestrator.stream(command()).collectList().block());

        try {
            assertThat(toolStarted.await(1, TimeUnit.SECONDS)).isTrue();
            List<AgentEvent> result = response.get(1, TimeUnit.SECONDS);
            int persistedAtTerminal = persisted.size();

            assertThat(result).isNotNull();
            assertThat(result.get(result.size() - 1).errorCode())
                    .isEqualTo("TOOL_CANCELLATION_PENDING");
            verify(toolCalls).fail(org.mockito.ArgumentMatchers.eq(501L),
                    org.mockito.ArgumentMatchers.eq("TOOL_CANCELLATION_PENDING"),
                    org.mockito.ArgumentMatchers.longThat(duration -> duration >= 20L));
            releaseTool.countDown();
            assertThat(toolExited.await(1, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(100);
            assertThat(persisted).hasSize(persistedAtTerminal);
            verify(pendingActions, never()).prepare(anyLong(), anyLong(), any(), anyString());
            verify(messages, never()).completeAssistant(anyLong(), anyString(), anyString(),
                    anyInt(), anyInt(), anyLong(), anyLong());
            verify(messages, times(1)).failAssistant(anyLong(), anyString(),
                    org.mockito.ArgumentMatchers.eq("TOOL_CANCELLATION_PENDING"), anyLong());
        } finally {
            releaseTool.countDown();
            caller.shutdownNow();
            caller.awaitTermination(1, TimeUnit.SECONDS);
        }
    }

    @Test
    void prepareAlreadyInsidePersistenceReturnsRecoverableResultBeforeAnyTerminalEvent() {
        when(toolFactory.create(any())).thenAnswer(invocation -> {
            AgentExecutionContext context = invocation.getArgument(0);
            return new ToolCallback[] {callback("prepareAddToCart", arguments -> {
                context.requireSideEffectAllowed();
                try {
                    Thread.sleep(200);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return "{\"pendingActionId\":77,\"productId\":10,\"skuId\":101,"
                        + "\"quantity\":2,\"status\":\"PENDING\"}";
            })};
        });
        ChatResponse request = new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", "prepareAddToCart",
                                "{\"productId\":10,\"skuId\":101,\"quantity\":2}")))
                        .build())));
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                response(request), response(text("confirm when ready")));
        orchestrator = new AgentOrchestrator(chatModel, toolFactory, conversations, messages,
                toolCalls, events, properties(Duration.ofSeconds(2), Duration.ofMillis(20)),
                () -> NOW, new AgentResponseAssembler(json), executionPool);

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result).extracting(AgentEvent::type)
                .contains(AgentEventType.TOOL_COMPLETED, AgentEventType.ACTION_REQUIRED,
                        AgentEventType.MESSAGE_COMPLETED)
                .doesNotContain(AgentEventType.TOOL_FAILED, AgentEventType.MESSAGE_FAILED);
    }

    @Test
    void clientCancellationDoesNotAbandonAnAlreadyStartedReadOnlyTurn() throws Exception {
        CountDownLatch modelStarted = new CountDownLatch(1);
        CountDownLatch allowModelToFinish = new CountDownLatch(1);
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            modelStarted.countDown();
            allowModelToFinish.await(1, TimeUnit.SECONDS);
            return response(text("done after disconnect"));
        });

        Disposable subscription = orchestrator.stream(command()).subscribe();
        assertThat(modelStarted.await(1, TimeUnit.SECONDS)).isTrue();
        subscription.dispose();
        allowModelToFinish.countDown();

        verify(messages, org.mockito.Mockito.timeout(1000)).completeAssistant(anyLong(),
                org.mockito.ArgumentMatchers.eq("done after disconnect"), anyString(),
                anyInt(), anyInt(), anyLong(), anyLong());
    }

    @Test
    void repeatedSubscribersObserveOneServerOwnedExecution() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));
        Flux<AgentEvent> stream = orchestrator.stream(command());

        List<AgentEvent> first = stream.collectList().block();
        List<AgentEvent> replayed = stream.collectList().block();

        assertThat(replayed).isEqualTo(first);
        verify(chatModel, times(1)).stream(any(Prompt.class));
        verify(messages, times(2)).append(any());
        verify(messages, times(1)).completeAssistant(anyLong(), anyString(), anyString(), anyInt(),
                anyInt(), anyLong(), anyLong());
    }

    @Test
    void oneTurnWorkerAndOneDependencyWorkerCompleteImmediateModelWithoutSelfStarvation() {
        AgentExecutionPool isolatedPool = new AgentExecutionPool(1, 0, 1, 0);
        AgentOrchestrator isolated = new AgentOrchestrator(chatModel, toolFactory, conversations,
                messages, toolCalls, events, properties(Duration.ofSeconds(5),
                Duration.ofSeconds(1)), () -> NOW, new AgentResponseAssembler(json), isolatedPool);
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));

        long started = System.nanoTime();
        try {
            List<AgentEvent> result = isolated.stream(command()).collectList()
                    .block(Duration.ofSeconds(2));

            assertThat(result).isNotNull();
            assertThat(result.get(result.size() - 1).type())
                    .isEqualTo(AgentEventType.MESSAGE_COMPLETED);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(
                    Duration.ofSeconds(2));
        } finally {
            isolatedPool.close();
        }
    }

    @Test
    void saturatedTurnCoordinatorFailsSecondTurnWithStableBusyError() throws Exception {
        CountDownLatch modelStarted = new CountDownLatch(1);
        CountDownLatch releaseModel = new CountDownLatch(1);
        AtomicLong calls = new AtomicLong();
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            if (calls.incrementAndGet() == 1L) {
                modelStarted.countDown();
                releaseModel.await();
            }
            return response(text("done"));
        });
        AgentExecutionPool isolatedPool = new AgentExecutionPool(2, 0, 1, 0);
        AgentOrchestrator isolated = new AgentOrchestrator(chatModel, toolFactory, conversations,
                messages, toolCalls, events, properties(Duration.ofSeconds(5),
                Duration.ofSeconds(1)), () -> NOW, new AgentResponseAssembler(json), isolatedPool);
        Disposable first = isolated.stream(command()).subscribe();
        assertThat(modelStarted.await(1, TimeUnit.SECONDS)).isTrue();

        try {
            StepVerifier.create(isolated.stream(command()))
                    .expectErrorSatisfies(failure -> {
                        assertThat(failure).isInstanceOf(AgentApplicationException.class);
                        assertThat(((AgentApplicationException) failure).code())
                                .isEqualTo("AGENT_BUSY");
                    })
                    .verify(Duration.ofSeconds(1));
        } finally {
            releaseModel.countDown();
            first.dispose();
            isolatedPool.close();
        }
    }

    @Test
    void concurrentImmediateTurnsCompleteWithoutCoordinatorDependencyDeadlock() {
        AgentExecutionPool isolatedPool = new AgentExecutionPool(1, 16, 2, 16);
        AgentOrchestrator isolated = new AgentOrchestrator(chatModel, toolFactory, conversations,
                messages, toolCalls, events, properties(Duration.ofSeconds(5),
                Duration.ofSeconds(1)), () -> NOW, new AgentResponseAssembler(json), isolatedPool);
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(text("done")));
        List<Flux<AgentEvent>> turns = java.util.stream.LongStream.range(0, 8)
                .mapToObj(ignored -> isolated.stream(command()))
                .toList();

        long started = System.nanoTime();
        try {
            List<AgentEvent> result = Flux.merge(turns).collectList().block(Duration.ofSeconds(2));

            assertThat(result).isNotNull();
            assertThat(result.stream().filter(event ->
                    event.type() == AgentEventType.MESSAGE_COMPLETED)).hasSize(8);
            assertThat(Duration.ofNanos(System.nanoTime() - started))
                    .isLessThan(Duration.ofSeconds(2));
        } finally {
            isolatedPool.close();
        }
    }

    @Test
    void sameConversationTurnWaitsForCompletedAssistantBeforeBuildingItsPrompt()
            throws Exception {
        List<AgentMessage> storedMessages = Collections.synchronizedList(new ArrayList<>());
        AtomicLong messageIds = new AtomicLong(200L);
        doAnswer(invocation -> {
            AgentMessage saved = withId(invocation.getArgument(0),
                    messageIds.incrementAndGet());
            storedMessages.add(saved);
            return saved;
        }).when(messages).append(any());
        doAnswer(invocation -> {
            long messageId = invocation.getArgument(0);
            String content = invocation.getArgument(1);
            synchronized (storedMessages) {
                for (int index = 0; index < storedMessages.size(); index++) {
                    AgentMessage message = storedMessages.get(index);
                    if (message.id() != null && message.id() == messageId) {
                        storedMessages.set(index, withContent(message, content));
                        break;
                    }
                }
            }
            return null;
        }).when(messages).completeAssistant(anyLong(), anyString(), anyString(), anyInt(),
                anyInt(), anyLong(), anyLong());
        when(messages.findConversationHistory(7L, 40)).thenAnswer(invocation -> {
            synchronized (storedMessages) {
                return List.copyOf(storedMessages);
            }
        });

        CountDownLatch firstModelStarted = new CountDownLatch(1);
        CountDownLatch secondModelStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstModel = new CountDownLatch(1);
        AtomicLong modelCalls = new AtomicLong();
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> {
            if (modelCalls.incrementAndGet() == 1L) {
                firstModelStarted.countDown();
                releaseFirstModel.await(1, TimeUnit.SECONDS);
                return response(text("first answer"));
            }
            secondModelStarted.countDown();
            return response(text("second answer"));
        });

        ExecutorService callers = Executors.newFixedThreadPool(2);
        Future<List<AgentEvent>> first = callers.submit(() -> orchestrator.stream(
                new AgentTurnCommand(7L, 42L, "first question")).collectList().block());
        assertThat(firstModelStarted.await(1, TimeUnit.SECONDS)).isTrue();
        Future<List<AgentEvent>> second = callers.submit(() -> orchestrator.stream(
                new AgentTurnCommand(7L, 42L, "second question")).collectList().block());

        boolean secondStartedBeforeFirstCompleted;
        try {
            secondStartedBeforeFirstCompleted = secondModelStarted.await(200,
                    TimeUnit.MILLISECONDS);
        } finally {
            releaseFirstModel.countDown();
        }
        try {
            assertThat(first.get(2, TimeUnit.SECONDS)).isNotNull();
            assertThat(second.get(2, TimeUnit.SECONDS)).isNotNull();
        } finally {
            callers.shutdownNow();
        }

        assertThat(secondStartedBeforeFirstCompleted).isFalse();
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompts.capture());
        List<Message> secondInstructions = prompts.getAllValues().get(1).getInstructions();
        assertThat(secondInstructions).hasSize(4);
        assertThat(secondInstructions.get(1)).isInstanceOf(UserMessage.class);
        assertThat(secondInstructions.get(1).getText()).isEqualTo("first question");
        assertThat(secondInstructions.get(2)).isInstanceOf(AssistantMessage.class);
        assertThat(secondInstructions.get(2).getText()).isEqualTo("first answer");
        assertThat(secondInstructions.get(3)).isInstanceOf(UserMessage.class);
        assertThat(secondInstructions.get(3).getText()).isEqualTo("second question");
    }

    @Test
    void saturatedManagedExecutionPoolFailsTurnWithStableBusyCode() throws Exception {
        CountDownLatch occupied = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AgentExecutionPool saturatedPool = new AgentExecutionPool(1, 0);
        AgentExecutionPool.Execution<Void> blocker = saturatedPool.submit(() -> {
            occupied.countDown();
            release.await();
            return null;
        });
        assertThat(occupied.await(1, TimeUnit.SECONDS)).isTrue();
        AgentOrchestrator saturated = new AgentOrchestrator(chatModel, toolFactory, conversations,
                messages, toolCalls, events, properties(Duration.ofSeconds(2),
                Duration.ofMillis(20)), () -> NOW, new AgentResponseAssembler(json),
                saturatedPool);

        try {
            List<AgentEvent> result = saturated.stream(command()).collectList().block();

            assertThat(result).isNotNull();
            assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("AGENT_BUSY");
            verify(chatModel, never()).stream(any(Prompt.class));
            verify(messages, times(1)).failAssistant(anyLong(), anyString(),
                    org.mockito.ArgumentMatchers.eq("AGENT_BUSY"), anyLong());
        } finally {
            release.countDown();
            try {
                assertThat(blocker.await(Duration.ofSeconds(1))).isTrue();
            } finally {
                saturatedPool.close();
            }
        }
    }

    @Test
    void completedEventUsageMatchesPersistedAssistantTokens() {
        ChatResponse response = new ChatResponse(
                List.of(new Generation(new AssistantMessage("done"))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(12, 8, 20)).build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(response));

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        AgentEvent completed = result.stream()
                .filter(event -> event.type() == AgentEventType.MESSAGE_COMPLETED)
                .findFirst()
                .orElseThrow();
        assertThat(completed.data().get("usage")).isEqualTo(Map.of(
                "inputCount", 12,
                "outputCount", 8,
                "totalCount", 20));
        verify(messages).completeAssistant(anyLong(), org.mockito.ArgumentMatchers.eq("done"),
                anyString(), org.mockito.ArgumentMatchers.eq(12),
                org.mockito.ArgumentMatchers.eq(8), anyLong(), anyLong());
        assertThat(persisted).contains(completed);
    }

    @Test
    void everyEventIsPersistedBeforeItIsEmittedAndSequencesAreStrictlyIncreasing() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                response(toolCalls(1)), response(text("done")));

        AtomicLong previous = new AtomicLong(0L);
        StepVerifier.create(orchestrator.stream(command()))
                .thenConsumeWhile(event -> {
                    assertThat(persisted).contains(event);
                    assertThat(event.sequence()).isGreaterThan(previous.getAndSet(event.sequence()));
                    return true;
                })
                .verifyComplete();
    }

    @Test
    void startedAndRawTextChunksAreObservableBeforeModelStreamCompletes() {
        Sinks.Many<ChatResponse> model = Sinks.many().unicast().onBackpressureBuffer();
        when(chatModel.stream(any(Prompt.class))).thenReturn(model.asFlux());

        StepVerifier.create(orchestrator.stream(command()))
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_STARTED)
                .thenAwait(Duration.ofMillis(20))
                .then(() -> model.tryEmitNext(text("hel")))
                .expectNextMatches(event -> event.type() == AgentEventType.TEXT_DELTA
                        && "hel".equals(event.data().get("delta")))
                .then(() -> model.tryEmitNext(text("lo")))
                .expectNextMatches(event -> event.type() == AgentEventType.TEXT_DELTA
                        && "lo".equals(event.data().get("delta")))
                .then(model::tryEmitComplete)
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_COMPLETED)
                .verifyComplete();

        verify(messages).completeAssistant(anyLong(),
                org.mockito.ArgumentMatchers.eq("hello"), anyString(), anyInt(), anyInt(),
                org.mockito.ArgumentMatchers.longThat(firstTokenMs -> firstTokenMs > 0L),
                anyLong());
    }

    @Test
    void toolStartedIsObservableBeforeBlockingToolCompletes() throws Exception {
        CountDownLatch toolStarted = new CountDownLatch(1);
        CountDownLatch releaseTool = new CountDownLatch(1);
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {
                callback("searchProducts", arguments -> {
                    toolStarted.countDown();
                    awaitIgnoringInterrupt(releaseTool);
                    return "{\"products\":[]}";
                })
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(toolCalls(1)), Flux.just(text("done")));

        StepVerifier.create(orchestrator.stream(command()))
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_STARTED)
                .expectNextMatches(event -> event.type() == AgentEventType.TOOL_STARTED)
                .then(() -> {
                    try {
                        assertThat(toolStarted.await(1, TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError("Interrupted while awaiting tool start", interrupted);
                    }
                })
                .then(releaseTool::countDown)
                .thenConsumeWhile(event -> event.type() != AgentEventType.MESSAGE_COMPLETED)
                .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_COMPLETED)
                .verifyComplete();
    }

    @Test
    void persistedStructuredContentRestoresAllowlistedComparisonWithoutIdentityData()
            throws Exception {
        String comparison = AgentResponseAssemblerTest.comparisonResult();
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {
                callback("compareProducts", arguments -> comparison)
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(toolRequest("compareProducts", "{\"productIds\":[10,11,12],"
                        + "\"dimensions\":[\"price\",\"battery\"]}")),
                Flux.just(text("comparison ready")));
        AtomicReference<String> stored = new AtomicReference<>();
        doAnswer(invocation -> {
            stored.set(invocation.getArgument(2));
            return null;
        }).when(messages).completeAssistant(anyLong(), anyString(), anyString(), anyInt(), anyInt(),
                anyLong(), anyLong());

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        com.fasterxml.jackson.databind.JsonNode structured = json.readTree(stored.get());
        AgentMessage persistedMessage = new AgentMessage(102L, 7L,
                com.macro.mall.agent.domain.model.MessageRole.ASSISTANT, "comparison ready",
                stored.get(), "prompt-v1", "qwen-plus", 1, 2, 3L, 4L, null, NOW);
        com.macro.mall.agent.api.dto.AgentApiModels.ConversationDetailResponse detail =
                com.macro.mall.agent.api.dto.AgentApiModels.ConversationDetailResponse.from(
                        new AgentConversationService.ConversationDetails(
                                conversations.findOwned(7L, 42L).orElseThrow(),
                                List.of(persistedMessage)), json);
        assertThat(structured.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(detail.messages().get(0).structuredContent()).isEqualTo(structured);
        assertThat(structured.at("/artifacts/0/artifactType").asText()).isEqualTo("comparison");
        AgentEvent liveArtifact = result.stream()
                .filter(event -> event.type() == AgentEventType.ARTIFACT_UPDATED)
                .findFirst().orElseThrow();
        com.macro.mall.agent.api.sse.AgentSseMapper.AgentSseData liveData =
                new com.macro.mall.agent.api.sse.AgentSseMapper()
                        .toServerSentEvent(liveArtifact).data();
        com.fasterxml.jackson.databind.JsonNode liveComparison =
                json.readTree(json.writeValueAsString(liveData.comparison()));
        com.fasterxml.jackson.databind.JsonNode detailComparison = detail.messages().get(0)
                .structuredContent().at("/artifacts/0/comparison");

        assertThat(liveComparison).isEqualTo(detailComparison);
        assertThat(liveComparison.at("/rows/0/values/0/value").decimalValue())
                .isEqualByComparingTo("999.50");
        assertThat(liveComparison.toString()).contains("products", "dimensions", "rows",
                        "missingProductIds", "observedAt", "summary")
                .doesNotContain("memberId", "reasoning", "private", "prompt",
                        "alice@example.com");
    }

    @Test
    void auditArgumentsAreMinimizedBeforeRepositoryReceivesThem() {
        ChatResponse toolRequest = new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(
                                new AssistantMessage.ToolCall("call-1", "function", "searchProducts",
                                        "{\"keyword\":\"phone\",\"reasoning\":\"private\","
                                                + "\"memberId\":999,\"apiKey\":\"hidden\","
                                                + "\"page\":0,\"pageSize\":20}")))
                        .build())));
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                response(toolRequest), response(text("done")));

        orchestrator.stream(command()).collectList().block();

        ArgumentCaptor<String> audit = ArgumentCaptor.forClass(String.class);
        verify(toolCalls).start(anyLong(), anyString(), audit.capture(), any());
        assertThat(audit.getValue()).contains("keyword", "pageSize")
                .doesNotContain("reasoning", "memberId", "apiKey", "hidden", "private");
    }

    @Test
    void rejectsToolsOutsideThePerTurnWhitelistBeforeAuditOrExecution() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(response(new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", "deleteCart",
                                "{}"))).build())))));

        List<AgentEvent> result = orchestrator.stream(command()).collectList().block();

        assertThat(result.get(result.size() - 1).errorCode()).isEqualTo("UNKNOWN_TOOL");
        verify(toolCalls, never()).start(anyLong(), anyString(), anyString(), any());
    }

    @Test
    void returnsOnlyRedactedToolDataToTheModel() {
        when(toolFactory.create(any())).thenReturn(new ToolCallback[] {
                callback("searchProducts", arguments ->
                        "{\"products\":[],\"reasoning\":\"private\",\"apiKey\":\"hidden\"}")
        });
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                response(toolCalls(1)), response(text("done")));

        orchestrator.stream(command()).collectList().block();

        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompts.capture());
        ToolResponseMessage response = prompts.getAllValues().get(1).getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .findFirst()
                .orElseThrow();
        assertThat(response.getResponses().get(0).responseData()).contains("products")
                .doesNotContain("reasoning", "private", "apiKey", "hidden");
    }

    private static AgentTurnCommand command() {
        return new AgentTurnCommand(7L, 42L, "find a phone");
    }

    private static AgentProperties properties(Duration turnTimeout, Duration toolTimeout) {
        return new AgentProperties("qwen-plus", 5, turnTimeout, toolTimeout,
                Duration.ofMinutes(10), 90, false);
    }

    private static AgentMessage withId(AgentMessage message, long id) {
        return new AgentMessage(id, message.conversationId(), message.role(), message.content(),
                message.structuredContent(), message.promptVersion(), message.modelName(),
                message.inputTokens(), message.outputTokens(), message.firstTokenMs(),
                message.totalLatencyMs(), message.errorCode(), message.createdAt());
    }

    private static AgentMessage withContent(AgentMessage message, String content) {
        return new AgentMessage(message.id(), message.conversationId(), message.role(), content,
                message.structuredContent(), message.promptVersion(), message.modelName(),
                message.inputTokens(), message.outputTokens(), message.firstTokenMs(),
                message.totalLatencyMs(), message.errorCode(), message.createdAt());
    }

    private static ChatResponse text(String content) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }

    private static Flux<ChatResponse> response(ChatResponse response) {
        return Flux.just(response);
    }

    private static ChatResponse toolCalls(int count) {
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            calls.add(new AssistantMessage.ToolCall("call-" + index, "function",
                    "searchProducts", "{\"keyword\":\"phone\",\"page\":0,\"pageSize\":20}"));
        }
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder()
                .content("").toolCalls(calls).build())));
    }

    private static ChatResponse toolRequest(String name, String arguments) {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "call-1", "function", name, arguments))).build())));
    }

    private static ToolCallback callback(String name, Function<String, String> implementation) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name(name).description("test")
                        .inputSchema("{\"type\":\"object\"}").build();
            }

            @Override
            public String call(String toolInput) {
                return implementation.apply(toolInput);
            }
        };
    }

    private static void requireSideEffectAllowed(AgentExecutionContext context) {
        try {
            context.getClass().getMethod("requireSideEffectAllowed").invoke(context);
        } catch (NoSuchMethodException absentBeforeGuardWasIntroduced) {
            // The RED implementation has no server-owned side-effect gate.
        } catch (ReflectiveOperationException blocked) {
            throw new IllegalStateException("side effect was blocked", blocked);
        }
    }

    private static void awaitIgnoringInterrupt(CountDownLatch release) {
        awaitIgnoringInterrupt(release, null);
    }

    private static void awaitIgnoringInterrupt(CountDownLatch release,
                                               CountDownLatch interrupted) {
        while (release.getCount() > 0) {
            try {
                release.await();
            } catch (InterruptedException ignored) {
                // Deliberately simulate a dependency that does not cooperate with cancellation.
                if (interrupted != null) {
                    interrupted.countDown();
                }
            }
        }
    }
}
