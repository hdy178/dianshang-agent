package com.macro.mall.agent.api;

import com.macro.mall.agent.api.dto.AgentApiModels.FeedbackRequest;
import com.macro.mall.agent.api.dto.AgentApiModels.FeedbackResponse;
import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.application.AgentFeedbackService;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/agent/messages")
@Validated
public class AgentFeedbackController {

    private final CurrentMemberPort currentMember;
    private final AgentFeedbackService feedback;

    public AgentFeedbackController(CurrentMemberPort currentMember,
                                   AgentFeedbackService feedback) {
        this.currentMember = currentMember;
        this.feedback = feedback;
    }

    @PostMapping("/{messageId}/feedback")
    public CommonResult<FeedbackResponse> submit(@PathVariable @Positive long messageId,
                                                 @Valid @RequestBody FeedbackRequest request) {
        long id = feedback.submit(messageId, memberId(), request.rating(), request.issueTag(),
                request.comment(), request.evaluationId());
        return CommonResult.success(new FeedbackResponse(id, messageId));
    }

    private long memberId() {
        long value = currentMember.requireMemberId();
        if (value < 1) throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        return value;
    }
}
