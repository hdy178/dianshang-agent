package com.macro.mall.agent.api.sse;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;

@Component
public class AgentSseMapper {

    public ServerSentEvent<AgentSseData> toServerSentEvent(AgentEvent source) {
        Map<String, Object> data = source.data();
        String artifactType = string(data, "artifactType");
        if (artifactType != null) {
            artifactWireName(artifactType);
        }
        String type = wireName(source);
        AgentSseData body = new AgentSseData(type, source.sequence(), source.traceId(),
                source.conversationId(), source.messageId(), source.occurredAt(),
                string(data, "status"), string(data, "delta"), string(data, "toolName"),
                number(data, "toolCallId"), string(data, "toolStatus"),
                number(data, "durationMs"), integer(data, "resultCount"),
                source.errorCode() == null ? string(data, "errorCode") : source.errorCode(),
                artifactType, string(data, "artifactId"),
                products(data.get("products")), comparison(data.get("comparison")),
                action(data.get("action")), number(data, "latencyMs"), usage(data.get("usage")));
        return ServerSentEvent.<AgentSseData>builder(body)
                .id(Long.toString(source.sequence()))
                .event(type)
                .build();
    }

    public ServerSentEvent<AgentSseData> toProtocolSafeServerSentEvent(AgentEvent source) {
        try {
            return toServerSentEvent(source);
        } catch (AgentApplicationException mappingFailure) {
            AgentEvent failed = new AgentEvent(source.conversationId(), source.messageId(),
                    source.sequence(), AgentEventType.MESSAGE_FAILED, source.traceId(),
                    Map.of("status", "FAILED", "errorCode", mappingFailure.code()),
                    mappingFailure.code(), source.occurredAt());
            return toServerSentEvent(failed);
        }
    }

    private static String wireName(AgentEvent event) {
        return switch (event.type()) {
            case MESSAGE_STARTED -> "message.started";
            case TEXT_DELTA -> "message.delta";
            case TOOL_STARTED -> "tool.started";
            case TOOL_COMPLETED -> "tool.completed";
            case TOOL_FAILED -> "tool.failed";
            case ACTION_REQUIRED -> "action.required";
            case MESSAGE_COMPLETED -> "message.completed";
            case MESSAGE_FAILED -> "message.failed";
            case ARTIFACT_UPDATED -> artifactWireName(string(event.data(), "artifactType"));
        };
    }

    private static String artifactWireName(String artifactType) {
        if ("product-cards".equals(artifactType)) return "artifact.product-cards";
        if ("comparison".equals(artifactType)) return "artifact.comparison";
        throw AgentApplicationException.badRequest("INVALID_ARTIFACT_TYPE");
    }

    private static String string(Map<String, Object> map, String key) {
        return map.get(key) instanceof String value ? value : null;
    }

    private static Long number(Map<String, Object> map, String key) {
        return map.get(key) instanceof Number value ? value.longValue() : null;
    }

    private static Integer integer(Map<String, Object> map, String key) {
        return map.get(key) instanceof Number value ? value.intValue() : null;
    }

    private static List<ProductData> products(Object value) {
        if (!(value instanceof Iterable<?> source)) return null;
        List<ProductData> result = new ArrayList<>();
        for (Object item : source) {
            if (item instanceof Map<?, ?> map) {
                result.add(new ProductData(longValue(map, "productId"), longValue(map, "skuId"),
                        stringValue(map, "name"), stringValue(map, "subtitle"),
                        stringValue(map, "imageUrl"), decimalValue(map, "price"),
                        integerValue(map, "stock"), booleanValue(map, "inStock")));
            }
        }
        return List.copyOf(result);
    }

    private static ComparisonData comparison(Object value) {
        if (!(value instanceof Map<?, ?> map)) return null;
        return new ComparisonData(longValue(map, "leftProductId"),
                longValue(map, "rightProductId"), longValue(map, "winnerProductId"),
                integerValue(map, "dimensionCount"), stringValue(map, "summary"));
    }

    private static ActionData action(Object value) {
        if (!(value instanceof Map<?, ?> map)) return null;
        return new ActionData(longValue(map, "pendingActionId"), longValue(map, "productId"),
                longValue(map, "skuId"), integerValue(map, "quantity"),
                stringValue(map, "actionType"), stringValue(map, "status"),
                stringValue(map, "expiresAt"), stringValue(map, "displayName"));
    }

    private static UsageData usage(Object value) {
        if (!(value instanceof Map<?, ?> map)) return null;
        return new UsageData(integerValue(map, "inputCount"), integerValue(map, "outputCount"),
                integerValue(map, "totalCount"), integerValue(map, "cachedCount"));
    }

    private static String stringValue(Map<?, ?> map, String key) {
        return map.get(key) instanceof String value ? value : null;
    }
    private static Long longValue(Map<?, ?> map, String key) {
        return map.get(key) instanceof Number value ? value.longValue() : null;
    }
    private static Integer integerValue(Map<?, ?> map, String key) {
        return map.get(key) instanceof Number value ? value.intValue() : null;
    }
    private static BigDecimal decimalValue(Map<?, ?> map, String key) {
        return map.get(key) instanceof Number value ? new BigDecimal(value.toString()) : null;
    }
    private static Boolean booleanValue(Map<?, ?> map, String key) {
        return map.get(key) instanceof Boolean value ? value : null;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AgentSseData(String type, long sequence, String traceId, long conversationId,
                               long messageId, Instant occurredAt, String status, String delta,
                               String toolName, Long toolCallId, String toolStatus,
                               Long durationMs, Integer resultCount, String errorCode,
                               String artifactType, String artifactId, List<ProductData> products,
                               ComparisonData comparison, ActionData action, Long latencyMs,
                               UsageData usage) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProductData(Long productId, Long skuId, String name, String subtitle,
                              String imageUrl, BigDecimal price, Integer stock, Boolean inStock) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ComparisonData(Long leftProductId, Long rightProductId, Long winnerProductId,
                                 Integer dimensionCount, String summary) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ActionData(Long pendingActionId, Long productId, Long skuId, Integer quantity,
                             String actionType, String status, String expiresAt,
                             String displayName) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UsageData(Integer inputCount, Integer outputCount, Integer totalCount,
                            Integer cachedCount) {
    }
}
