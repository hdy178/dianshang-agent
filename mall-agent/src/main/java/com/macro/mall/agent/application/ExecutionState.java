package com.macro.mall.agent.application;

import java.util.concurrent.atomic.AtomicBoolean;

/** Mutable state owned by one subscription to one agent turn. */
public final class ExecutionState {

    private final AgentTurnCommand command;
    private final long assistantMessageId;
    private final String traceId;
    private final int maxToolCalls;
    private final long startedNanos;
    private final AtomicBoolean terminated = new AtomicBoolean();
    private long sequence;
    private int executedToolCalls;

    private ExecutionState(AgentTurnCommand command, long assistantMessageId, String traceId,
                           int maxToolCalls) {
        this.command = command;
        this.assistantMessageId = assistantMessageId;
        this.traceId = traceId;
        this.maxToolCalls = maxToolCalls;
        this.startedNanos = System.nanoTime();
    }

    public static ExecutionState start(AgentTurnCommand command, long assistantMessageId,
                                       String traceId, int maxToolCalls) {
        if (maxToolCalls < 1 || maxToolCalls > 5) {
            throw new IllegalArgumentException("Invalid tool budget");
        }
        return new ExecutionState(command, assistantMessageId, traceId, maxToolCalls);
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

    public long elapsedMillis() {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }
}
