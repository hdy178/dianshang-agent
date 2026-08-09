package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.infrastructure.metrics.AgentMetrics;
import com.macro.mall.agent.infrastructure.ratelimit.AgentRateLimiter;
import com.macro.mall.security.component.AuthenticatedSecurityFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public final class AgentServletRateLimitFilter extends OncePerRequestFilter
        implements AuthenticatedSecurityFilter {

    private final AgentRateLimiter limiter;
    private final CurrentMemberPort currentMember;
    private final AgentMetrics metrics;

    public AgentServletRateLimitFilter(AgentRateLimiter limiter, CurrentMemberPort currentMember,
                                       ObjectProvider<AgentMetrics> metrics) {
        this.limiter = limiter;
        this.currentMember = currentMember;
        this.metrics = metrics.getIfAvailable(AgentMetrics::noop);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/agent/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }
        long startedNanos = System.nanoTime();
        metrics.requestStarted("http");
        if (!limiter.acquire(currentMember.requireMemberId(), remoteAddress(request))) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json");
            metrics.requestFinished("http", "rejected", elapsed(startedNanos));
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            metrics.requestFinished("http", status(response), elapsed(startedNanos));
        }
    }

    private static String remoteAddress(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null || address.isBlank() ? "unknown" : address.trim();
    }

    private static String status(HttpServletResponse response) {
        int status = response.getStatus();
        return status >= 200 && status < 300 ? "success"
                : status >= 400 && status < 500 ? "rejected" : "failed";
    }

    private static Duration elapsed(long startedNanos) {
        return Duration.ofNanos(Math.max(0L, System.nanoTime() - startedNanos));
    }
}
