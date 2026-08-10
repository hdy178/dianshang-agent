package com.macro.mall.portal.agent.local;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.MemberDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Profile;
import com.macro.mall.security.component.AuthenticatedSecurityFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

@Profile("local")
public final class LocalMemberAuthenticationFilter extends OncePerRequestFilter
        implements AuthenticatedSecurityFilter {

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        UmsMember member = new UmsMember();
        member.setId(1L);
        member.setUsername("local-member");
        member.setPassword(null);
        member.setStatus(1);
        MemberDetails principal = new MemberDetails(member);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
