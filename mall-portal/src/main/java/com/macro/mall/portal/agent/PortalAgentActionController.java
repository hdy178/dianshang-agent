package com.macro.mall.portal.agent;

import com.macro.mall.common.api.CommonResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/enterprise/agent/actions")
public class PortalAgentActionController {
    private final PortalAgentPendingActionService actions;

    public PortalAgentActionController(PortalAgentPendingActionService actions) {
        this.actions = actions;
    }

    @GetMapping("/pending")
    public CommonResult<?> pending(@RequestParam long conversationId) {
        return CommonResult.success(actions.pending(conversationId));
    }

    @PostMapping("/{actionId}/confirm")
    public CommonResult<?> confirm(@PathVariable long actionId) {
        return CommonResult.success(actions.confirm(actionId));
    }

    @PostMapping("/{actionId}/cancel")
    public CommonResult<?> cancel(@PathVariable long actionId) {
        actions.cancel(actionId);
        return CommonResult.success(null);
    }
}
