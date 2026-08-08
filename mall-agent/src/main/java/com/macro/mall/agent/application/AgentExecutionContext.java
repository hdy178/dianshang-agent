package com.macro.mall.agent.application;

/** Server-authenticated identifiers captured by callbacks created for one turn only. */
public final class AgentExecutionContext {

    private final long memberId;
    private final long conversationId;
    private final long messageId;
    private final String traceId;
    private final Runnable sideEffectGuard;

    public AgentExecutionContext(long memberId, long conversationId, long messageId,
                                 String traceId) {
        this(memberId, conversationId, messageId, traceId, () -> {
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("Agent execution no longer permits side effects");
            }
        });
    }

    AgentExecutionContext(long memberId, long conversationId, long messageId,
                          String traceId, Runnable sideEffectGuard) {
        if (memberId < 1 || conversationId < 1 || messageId < 1) {
            throw new IllegalArgumentException("Invalid agent execution context");
        }
        if (traceId == null || traceId.isBlank() || traceId.length() > 80) {
            throw new IllegalArgumentException("Invalid trace id");
        }
        if (sideEffectGuard == null) {
            throw new IllegalArgumentException("Invalid side effect guard");
        }
        this.memberId = memberId;
        this.conversationId = conversationId;
        this.messageId = messageId;
        this.traceId = traceId;
        this.sideEffectGuard = sideEffectGuard;
    }

    public long memberId() {
        return memberId;
    }

    public long conversationId() {
        return conversationId;
    }

    public long messageId() {
        return messageId;
    }

    public String traceId() {
        return traceId;
    }

    public void requireSideEffectAllowed() {
        sideEffectGuard.run();
    }
}
