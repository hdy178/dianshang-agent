package com.macro.mall.agent.api;

import com.macro.mall.agent.api.dto.AgentApiModels.ActionConfirmationResponse;
import com.macro.mall.agent.api.dto.AgentApiModels.PendingActionResponse;
import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.PendingActionService;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.common.api.CommonResult;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/agent/actions")
@Validated
public class AgentActionController {

    private final CurrentMemberPort currentMember;
    private final PendingActionService actions;

    public AgentActionController(CurrentMemberPort currentMember, PendingActionService actions) {
        this.currentMember = currentMember;
        this.actions = actions;
    }

    @PostMapping("/{actionId}/confirm")
    public CommonResult<ActionConfirmationResponse> confirm(
            @PathVariable @Positive long actionId) {
        return CommonResult.success(ActionConfirmationResponse.from(
                actions.confirm(actionId, memberId())));
    }

    @GetMapping("/pending")
    public CommonResult<PendingActionResponse> pending(
            @RequestParam @Positive long conversationId) {
        PendingActionResponse response = actions.pending(conversationId, memberId())
                .map(PendingActionResponse::from)
                .orElse(null);
        return CommonResult.success(response);
    }

    @PostMapping("/{actionId}/cancel")
    public CommonResult<Void> cancel(@PathVariable @Positive long actionId) {
        actions.cancel(actionId, memberId());
        return CommonResult.success(null);
    }

    private long memberId() {
        long value = currentMember.requireMemberId();
        if (value < 1) throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        return value;
    }
}
