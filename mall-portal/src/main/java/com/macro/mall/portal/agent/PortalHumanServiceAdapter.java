package com.macro.mall.portal.agent;

import com.macro.mall.agent.domain.port.CheckoutPort.PendingWrite;
import com.macro.mall.agent.domain.port.HumanServicePort;
import com.macro.mall.portal.service.UmsMemberService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class PortalHumanServiceAdapter implements HumanServicePort {
    private final UmsMemberService members;
    private final PortalAgentPendingActionService actions;

    public PortalHumanServiceAdapter(UmsMemberService members,
                                     PortalAgentPendingActionService actions) {
        this.members = members;
        this.actions = actions;
    }

    @Override
    public PendingWrite prepareHandoff(long conversationId, long memberId,
                                       HandoffRequest request, String idempotencyKey) {
        requireOwner(memberId);
        if (request == null || !ListHolder.SOURCE_TYPES.contains(request.sourceType())
                || request.sourceId() < 1 || request.reason() == null
                || request.reason().isBlank() || request.reason().length() > 500) {
            throw new IllegalArgumentException("INVALID_HUMAN_HANDOFF");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceType", request.sourceType());
        payload.put("sourceId", request.sourceId());
        payload.put("reason", request.reason());
        return actions.prepare(conversationId, memberId, "HUMAN_HANDOFF",
                payload, idempotencyKey);
    }

    private void requireOwner(long memberId) {
        var current = members.getCurrentMember();
        if (current == null || current.getId() == null || current.getId() != memberId) {
            throw new AccessDeniedException("HUMAN_HANDOFF_OWNER_MISMATCH");
        }
    }

    private static final class ListHolder {
        private static final java.util.List<String> SOURCE_TYPES =
                java.util.List.of("SHOP", "PRODUCT", "ORDER", "AFTER_SALE");
    }
}
