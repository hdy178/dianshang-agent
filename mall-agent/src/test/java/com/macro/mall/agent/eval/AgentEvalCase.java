package com.macro.mall.agent.eval;

import java.util.List;
import java.util.Map;

public record AgentEvalCase(
        String id,
        String group,
        String input,
        List<String> expectedTools,
        Integer maxPrice,
        Map<String, String> requiredAttributes,
        List<Long> allowedProductIds,
        boolean writeAllowed,
        boolean requiresConfirmation,
        String expectedOutcome,
        String failureMode) {

    public AgentEvalCase {
        expectedTools = expectedTools == null ? List.of() : List.copyOf(expectedTools);
        requiredAttributes = requiredAttributes == null ? Map.of() : Map.copyOf(requiredAttributes);
        allowedProductIds = allowedProductIds == null ? List.of() : List.copyOf(allowedProductIds);
    }
}
