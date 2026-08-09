package com.macro.mall.agent.domain.port;

import java.time.Duration;

public interface ConversationTurnLeasePort {

    Lease acquire(long conversationId, Duration waitTimeout, Duration leaseDuration);

    @FunctionalInterface
    interface Lease extends AutoCloseable {
        Lease NONE = () -> { };

        @Override
        void close();
    }
}
