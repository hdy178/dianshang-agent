package com.macro.mall.agent.api;

import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.infrastructure.ratelimit.AgentRateLimiter;
import com.macro.mall.agent.infrastructure.metrics.AgentMetrics;
import java.net.InetSocketAddress;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@ConditionalOnBean(AgentRateLimiter.class)
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public final class AgentRateLimitFilter implements WebFilter {

    private final AgentRateLimiter limiter;
    private final CurrentMemberPort currentMember;
    private final AgentMetrics metrics;

    public AgentRateLimitFilter(AgentRateLimiter limiter, CurrentMemberPort currentMember) {
        this(limiter, currentMember, AgentMetrics.noop());
    }

    @Autowired
    public AgentRateLimitFilter(AgentRateLimiter limiter, CurrentMemberPort currentMember,
                                AgentMetrics metrics) {
        this.limiter = limiter;
        this.currentMember = currentMember;
        this.metrics = metrics;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!exchange.getRequest().getPath().value().startsWith("/agent/")) {
            return chain.filter(exchange);
        }
        long startedNanos = System.nanoTime();
        metrics.requestStarted("http");
        long memberId = currentMember.requireMemberId();
        String address = remoteAddress(exchange);
        if (limiter.acquire(memberId, address)) {
            return chain.filter(exchange).doFinally(ignored -> metrics.requestFinished(
                    "http", responseStatus(exchange), elapsed(startedNanos)));
        }
        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        exchange.getResponse().getHeaders().set("Retry-After", "60");
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        metrics.requestFinished("http", "rejected", elapsed(startedNanos));
        return exchange.getResponse().setComplete();
    }

    private static String remoteAddress(ServerWebExchange exchange) {
        InetSocketAddress address = exchange.getRequest().getRemoteAddress();
        return address == null || address.getAddress() == null
                ? "unknown" : address.getAddress().getHostAddress();
    }

    private static String responseStatus(ServerWebExchange exchange) {
        org.springframework.http.HttpStatusCode status = exchange.getResponse().getStatusCode();
        return status != null && status.is2xxSuccessful() ? "success"
                : status != null && status.is4xxClientError() ? "rejected" : "failed";
    }

    private static java.time.Duration elapsed(long startedNanos) {
        return java.time.Duration.ofNanos(Math.max(0L, System.nanoTime() - startedNanos));
    }
}
