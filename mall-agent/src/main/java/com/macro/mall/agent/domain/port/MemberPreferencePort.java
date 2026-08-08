package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;

public interface MemberPreferencePort {

    MemberPreferences findAuthorizedPreferences(long memberId);

    void replaceAuthorizedPreferences(long memberId, MemberPreferences preferences);

    void clear(long memberId);
}
