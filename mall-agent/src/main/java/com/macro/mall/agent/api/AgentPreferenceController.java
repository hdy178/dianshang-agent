package com.macro.mall.agent.api;

import static com.macro.mall.agent.api.dto.AgentApiModels.PreferenceConsentRequest;
import static com.macro.mall.agent.api.dto.AgentApiModels.PreferenceConsentResponse;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentPreferenceService;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/agent/preferences")
public class AgentPreferenceController {

    private final CurrentMemberPort currentMember;
    private final AgentPreferenceService preferences;

    public AgentPreferenceController(CurrentMemberPort currentMember,
                                     AgentPreferenceService preferences) {
        this.currentMember = currentMember;
        this.preferences = preferences;
    }

    @PutMapping("/consent")
    public CommonResult<PreferenceConsentResponse> consent(
            @Valid @RequestBody PreferenceConsentRequest request) {
        MemberPreferences requested = request.toPreferences();
        MemberPreferences saved = preferences.setConsent(memberId(), request.enabled(), requested);
        return CommonResult.success(PreferenceConsentResponse.of(request.enabled(), saved));
    }

    @DeleteMapping
    public CommonResult<Void> clear() {
        preferences.clear(memberId());
        return CommonResult.success(null);
    }

    private long memberId() {
        long value = currentMember.requireMemberId();
        if (value < 1) throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        return value;
    }
}
