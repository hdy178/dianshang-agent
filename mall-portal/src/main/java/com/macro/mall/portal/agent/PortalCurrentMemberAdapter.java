package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberService;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalCurrentMemberAdapter implements CurrentMemberPort {

    private static final String AUTHENTICATION_REQUIRED = "Authenticated member required";

    private final UmsMemberService members;

    public PortalCurrentMemberAdapter(UmsMemberService members) {
        this.members = members;
    }

    @Override
    public long requireMemberId() {
        UmsMember member = members.getCurrentMember();
        if (member == null || member.getId() == null || member.getId() < 1) {
            throw new InsufficientAuthenticationException(AUTHENTICATION_REQUIRED);
        }
        return member.getId();
    }
}
