package com.macro.mall.agent.application;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Mutable state owned by one subscription to one agent turn. */
public final class ExecutionState {

    private final AgentTurnCommand command;
    private final long assistantMessageId;
    private final String traceId;
    private final int maxToolCalls;
    private final long startedNanos;
    private final long deadlineNanos;
    private final AtomicBoolean terminated = new AtomicBoolean();
    private final AtomicBoolean toolCancellationRequested = new AtomicBoolean();
    private final AtomicBoolean turnCancellationRequested = new AtomicBoolean();
    private final AtomicBoolean executionClaimed = new AtomicBoolean();
    private final AtomicReference<AgentExecutionPool.Execution<?>> currentDependency =
            new AtomicReference<>();
    private final AtomicLong sideEffectEpoch = new AtomicLong();
    private final CountDownLatch executionFinished = new CountDownLatch(1);
    private long sequence;
    private int executedToolCalls;

    private ExecutionState(AgentTurnCommand command, long assistantMessageId, String traceId,
                           int maxToolCalls, Duration turnTimeout) {
        this.command = command;
        this.assistantMessageId = assistantMessageId;
        this.traceId = traceId;
        this.maxToolCalls = maxToolCalls;
        this.startedNanos = System.nanoTime();
        this.deadlineNanos = saturatingAdd(startedNanos, turnTimeout.toNanos());
    }

    public static ExecutionState start(AgentTurnCommand command, long assistantMessageId,
                                       String traceId, int maxToolCalls, Duration turnTimeout) {
        if (maxToolCalls < 1 || maxToolCalls > 5) {
            throw new IllegalArgumentException("Invalid tool budget");
        }
        if (turnTimeout == null || turnTimeout.isZero() || turnTimeout.isNegative()) {
            throw new IllegalArgumentException("Invalid turn timeout");
        }
        return new ExecutionState(command, assistantMessageId, traceId, maxToolCalls,
                turnTimeout);
    }

    public long conversationId() {
        return command.conversationId();
    }

    public long memberId() {
        return command.memberId();
    }

    public long assistantMessageId() {
        return assistantMessageId;
    }

    public String traceId() {
        return traceId;
    }

    public synchronized long nextSequence() {
        return ++sequence;
    }

    public synchronized boolean consumeToolCall() {
        if (executedToolCalls >= maxToolCalls) {
            return false;
        }
        executedToolCalls++;
        return true;
    }

    public boolean terminate() {
        return terminated.compareAndSet(false, true);
    }

    public boolean terminated() {
        return terminated.get();
    }

    public void requestToolCancellation() {
        toolCancellationRequested.set(true);
    }

    public void clearToolCancellation() {
        toolCancellationRequested.set(false);
    }

    public void requestTurnCancellation() {
        turnCancellationRequested.set(true);
        if (executionClaimed.compareAndSet(false, true)) {
            executionFinished.countDown();
        }
    }

    public boolean registerDependency(AgentExecutionPool.Execution<?> dependency) {
        if (dependency == null) {
            throw new IllegalArgumentException("Dependency execution is required");
        }
        if (!currentDependency.compareAndSet(null, dependency)) {
            throw new IllegalStateException("A dependency execution is already registered");
        }
        if (terminated() || turnCancellationRequested()) {
            dependency.cancel();
            return false;
        }
        return true;
    }

    public void clearDependency(AgentExecutionPool.Execution<?> dependency) {
        currentDependency.compareAndSet(dependency, null);
    }

    public boolean cancelCurrentDependency(Duration joinTimeout) {
        AgentExecutionPool.Execution<?> dependency = currentDependency.get();
        return dependency == null || cancelDependency(dependency, joinTimeout);
    }

    public boolean cancelDependency(AgentExecutionPool.Execution<?> dependency,
                                    Duration joinTimeout) {
        if (dependency == null || joinTimeout == null || joinTimeout.isNegative()) {
            throw new IllegalArgumentException("Invalid dependency cancellation request");
        }
        dependency.cancel();
        try {
            boolean completed = dependency.await(joinTimeout);
            if (!completed) {
                dependency.markAbandoned();
            }
            return completed;
        } catch (InterruptedException interrupted) {
            dependency.markAbandoned();
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public boolean turnCancellationRequested() {
        return turnCancellationRequested.get();
    }

    public boolean deadlineExceeded() {
        return System.nanoTime() - deadlineNanos >= 0;
    }

    public void requireSideEffectAllowed() {
        if (terminated() || toolCancellationRequested.get() || turnCancellationRequested()
                || deadlineExceeded() || Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("Agent execution no longer permits side effects");
        }
        sideEffectEpoch.incrementAndGet();
    }

    public long sideEffectEpoch() {
        return sideEffectEpoch.get();
    }

    public void markExecutionFinished() {
        executionFinished.countDown();
    }

    public boolean tryStartExecution() {
        return executionClaimed.compareAndSet(false, true);
    }

    public boolean awaitExecutionFinished(Duration timeout) {
        if (timeout == null || timeout.isNegative()) {
            throw new IllegalArgumentException("Invalid execution join timeout");
        }
        try {
            return executionFinished.await(timeout.toNanos(),
                    java.util.concurrent.TimeUnit.NANOSECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public long elapsedMillis() {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private static long saturatingAdd(long left, long right) {
        long result = left + right;
        if (((left ^ result) & (right ^ result)) < 0) {
            return Long.MAX_VALUE;
        }
        return result;
    }
}
