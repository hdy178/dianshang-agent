package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import org.springframework.stereotype.Service;

@Service
public class AgentPreferenceService {

    private final MemberPreferencePort preferences;

    public AgentPreferenceService(MemberPreferencePort preferences) {
        this.preferences = preferences;
    }

    public MemberPreferences setConsent(long memberId, boolean enabled,
                                        MemberPreferences requested) {
        requireMember(memberId);
        if (!enabled) {
            preferences.clear(memberId);
            return MemberPreferences.empty();
        }
        MemberPreferences safe = requested == null ? MemberPreferences.empty() : requested;
        preferences.replaceAuthorizedPreferences(memberId, safe);
        return safe;
    }

    public void clear(long memberId) {
        requireMember(memberId);
        preferences.clear(memberId);
    }

    private static void requireMember(long memberId) {
        if (memberId < 1) {
            throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        }
    }
}
