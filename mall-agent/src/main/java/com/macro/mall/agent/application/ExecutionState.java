package com.macro.mall.agent.application;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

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

    public void awaitExecutionFinished() {
        awaitUninterruptibly(executionFinished);
    }

    public long elapsedMillis() {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    static void awaitUninterruptibly(CountDownLatch latch) {
        boolean interrupted = false;
        while (true) {
            try {
                latch.await();
                break;
            } catch (InterruptedException failure) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static long saturatingAdd(long left, long right) {
        long result = left + right;
        if (((left ^ result) & (right ^ result)) < 0) {
            return Long.MAX_VALUE;
        }
        return result;
    }
}
