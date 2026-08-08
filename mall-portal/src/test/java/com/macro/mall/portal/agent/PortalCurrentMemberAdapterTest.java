package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.InsufficientAuthenticationException;

@ExtendWith(MockitoExtension.class)
class PortalCurrentMemberAdapterTest {

    private static final String AUTHENTICATION_REQUIRED = "Authenticated member required";

    @Mock
    private UmsMemberService members;

    @Test
    void readsMemberFromSecurityBackedService() {
        UmsMember member = member(42L);
        when(members.getCurrentMember()).thenReturn(member);

        assertThat(new PortalCurrentMemberAdapter(members).requireMemberId()).isEqualTo(42L);
    }

    @Test
    void rejectsMissingMemberWithoutLeakingIdentityData() {
        when(members.getCurrentMember()).thenReturn(null);

        assertAuthenticationRequired();
    }

    @Test
    void rejectsMemberWithoutAnId() {
        when(members.getCurrentMember()).thenReturn(member(null));

        assertAuthenticationRequired();
    }

    @Test
    void rejectsZeroMemberId() {
        when(members.getCurrentMember()).thenReturn(member(0L));

        assertAuthenticationRequired();
    }

    @Test
    void rejectsNegativeMemberId() {
        when(members.getCurrentMember()).thenReturn(member(-42L));

        assertAuthenticationRequired();
    }

    private void assertAuthenticationRequired() {
        assertThatThrownBy(() -> new PortalCurrentMemberAdapter(members).requireMemberId())
                .isInstanceOf(InsufficientAuthenticationException.class)
                .hasMessage(AUTHENTICATION_REQUIRED)
                .hasMessageNotContaining("token")
                .hasMessageNotContaining("memberId")
                .hasMessageNotContaining("42");
    }

    private static UmsMember member(Long id) {
        UmsMember member = new UmsMember();
        member.setId(id);
        return member;
    }
}
