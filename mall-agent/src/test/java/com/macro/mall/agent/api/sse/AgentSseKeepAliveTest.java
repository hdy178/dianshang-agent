package com.macro.mall.agent.api.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

class AgentSseKeepAliveTest {

    private final AgentSseKeepAlive keepAlive = new AgentSseKeepAlive();

    @Test
    void emitsHeartbeatCommentsWhileTheSourceIsIdle() {
        StepVerifier.withVirtualTime(() -> keepAlive.wrap(Flux.never()).take(2))
                .thenAwait(Duration.ofSeconds(30))
                .assertNext(event -> assertThat(event.comment()).isEqualTo("keepalive"))
                .assertNext(event -> assertThat(event.comment()).isEqualTo("keepalive"))
                .verifyComplete();
    }

    @Test
    void passesThroughNormalEventsWithoutAddingExtraHeartbeatsAfterCompletion() {
        ServerSentEvent<String> started = ServerSentEvent.<String>builder()
                .id("0")
                .event("message.started")
                .data(null)
                .build();

        StepVerifier.withVirtualTime(() -> keepAlive.wrap(Flux.just(started)))
                .assertNext(event -> {
                    assertThat(event.event()).isEqualTo("message.started");
                    assertThat(event.comment()).isNull();
                })
                .verifyComplete();
    }
}
