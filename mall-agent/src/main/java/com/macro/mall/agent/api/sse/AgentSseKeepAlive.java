package com.macro.mall.agent.api.sse;

import java.time.Duration;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
public final class AgentSseKeepAlive {

    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    public <T> Flux<ServerSentEvent<T>> wrap(Flux<ServerSentEvent<T>> source) {
        return source.publish(shared -> {
            Flux<ServerSentEvent<T>> heartbeats = Flux.interval(HEARTBEAT_INTERVAL)
                    .map(ignored -> ServerSentEvent.<T>builder().comment("keepalive").build())
                    .takeUntilOther(shared.ignoreElements().then());
            return Flux.merge(shared, heartbeats);
        });
    }
}
