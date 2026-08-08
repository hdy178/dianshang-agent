package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.AgentFeedback;
import com.macro.mall.agent.domain.port.AgentFeedbackRepository;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class AgentFeedbackService {

    private static final Set<String> TAGS = Set.of("HELPFUL", "INCORRECT", "IRRELEVANT",
            "UNHELPFUL", "UNSAFE", "OTHER");

    private final AgentFeedbackRepository feedback;
    private final AgentClock clock;

    public AgentFeedbackService(AgentFeedbackRepository feedback, AgentClock clock) {
        this.feedback = feedback;
        this.clock = clock;
    }

    public long submit(long messageId, long memberId, int rating, String issueTag,
                       String comment, String evaluationId) {
        validate(messageId, memberId, rating, issueTag, comment, evaluationId);
        if (!feedback.messageIsOwned(messageId, memberId)) {
            throw AgentApplicationException.notFound("MESSAGE_NOT_FOUND");
        }
        try {
            return feedback.save(AgentFeedback.create(messageId, memberId, rating, issueTag,
                    comment, evaluationId, clock.now())).id();
        } catch (DataIntegrityViolationException duplicateOrOwnerRace) {
            if (!feedback.messageIsOwned(messageId, memberId)) {
                throw AgentApplicationException.notFound("MESSAGE_NOT_FOUND");
            }
            throw AgentApplicationException.conflict("FEEDBACK_ALREADY_EXISTS");
        }
    }

    private static void validate(long messageId, long memberId, int rating, String issueTag,
                                 String comment, String evaluationId) {
        if (messageId < 1 || (rating != -1 && rating != 1)
                || (issueTag != null && (!TAGS.contains(issueTag) || issueTag.length() > 64))
                || (comment != null && comment.length() > 500)
                || (evaluationId != null && (evaluationId.isBlank()
                || evaluationId.length() > 80))) {
            throw AgentApplicationException.badRequest("INVALID_FEEDBACK");
        }
        if (memberId < 1) {
            throw AgentApplicationException.unauthorized("AUTHENTICATION_REQUIRED");
        }
    }
}
