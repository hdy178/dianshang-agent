package com.macro.mall.agent.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.infrastructure.ratelimit.AgentRateLimiter;
import java.net.InetSocketAddress;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class AgentRateLimitFilterTest {

    @Test
    void rejectsRequestsWithTooManyRequestsAndRetryHeader() {
        AgentRateLimiter limiter = mock(AgentRateLimiter.class);
        CurrentMemberPort member = mock(CurrentMemberPort.class);
        when(member.requireMemberId()).thenReturn(42L);
        when(limiter.acquire(42L, "127.0.0.1")).thenReturn(false);
        AgentRateLimitFilter filter = new AgentRateLimitFilter(limiter, member);
        MockServerWebExchange exchange = exchange("/agent/conversations");
        WebFilterChain chain = mock(WebFilterChain.class);

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("60");
        verify(chain, org.mockito.Mockito.never()).filter(exchange);
    }

    @Test
    void leavesNonAgentRequestsAndAllowedAgentRequestsUntouched() {
        AgentRateLimiter limiter = mock(AgentRateLimiter.class);
        CurrentMemberPort member = mock(CurrentMemberPort.class);
        when(member.requireMemberId()).thenReturn(42L);
        when(limiter.acquire(42L, "127.0.0.1")).thenReturn(true);
        AgentRateLimitFilter filter = new AgentRateLimitFilter(limiter, member);
        WebFilterChain chain = exchange -> Mono.empty();

        MockServerWebExchange agentExchange = exchange("/agent/conversations");
        StepVerifier.create(filter.filter(agentExchange, chain)).verifyComplete();
        assertThat(agentExchange.getResponse().getStatusCode()).isNull();

        MockServerWebExchange otherExchange = exchange("/product/list");
        StepVerifier.create(filter.filter(otherExchange, chain)).verifyComplete();
        assertThat(otherExchange.getResponse().getStatusCode()).isNull();
    }

    private static MockServerWebExchange exchange(String path) {
        MockServerHttpRequest request = MockServerHttpRequest.get(path)
                .remoteAddress(new InetSocketAddress("127.0.0.1", 8080)).build();
        return MockServerWebExchange.from(request);
    }
}
