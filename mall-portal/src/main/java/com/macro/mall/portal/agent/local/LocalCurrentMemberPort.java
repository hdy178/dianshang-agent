package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.portal.domain.MemberDetails;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class LocalCurrentMemberPort implements CurrentMemberPort {

    @Override
    public long requireMemberId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof MemberDetails details)
                || details.getUmsMember() == null || details.getUmsMember().getId() == null
                || details.getUmsMember().getId() < 1 || !details.isEnabled()) {
            throw new InsufficientAuthenticationException("Local member required");
        }
        return details.getUmsMember().getId();
    }
}
