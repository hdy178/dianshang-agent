package com.macro.mall.agent.application;

import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

public final class AgentEvents {

    public static AgentEvent started(long conversationId, long messageId, long sequence,
                                     String traceId, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.MESSAGE_STARTED,
                traceId, Map.of("status", "STARTED"), null, now);
    }

    public static AgentEvent delta(long conversationId, long messageId, long sequence,
                                   String traceId, String text, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.TEXT_DELTA,
                traceId, Map.of("delta", text), null, now);
    }

    public static AgentEvent toolStarted(long conversationId, long messageId, long sequence,
                                         String traceId, String toolName, long toolCallId,
                                         Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.TOOL_STARTED,
                traceId, Map.of("toolName", toolName, "toolCallId", toolCallId,
                        "toolStatus", "STARTED"), null, now);
    }

    public static AgentEvent toolCompleted(long conversationId, long messageId, long sequence,
                                           String traceId, String toolName, long toolCallId,
                                           long durationMs, int resultCount, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.TOOL_COMPLETED,
                traceId, Map.of("toolName", toolName, "toolCallId", toolCallId,
                        "toolStatus", "COMPLETED", "durationMs", durationMs,
                        "resultCount", resultCount), null, now);
    }

    public static AgentEvent toolFailed(long conversationId, long messageId, long sequence,
                                        String traceId, String toolName, long toolCallId,
                                        long durationMs, String code, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.TOOL_FAILED,
                traceId, Map.of("toolName", toolName, "toolCallId", toolCallId,
                        "toolStatus", "FAILED", "durationMs", durationMs,
                        "errorCode", code), code, now);
    }

    public static AgentEvent artifact(long conversationId, long messageId, long sequence,
                                      String traceId, Map<String, Object> data, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.ARTIFACT_UPDATED,
                traceId, data, null, now);
    }

    public static AgentEvent actionRequired(long conversationId, long messageId, long sequence,
                                            String traceId, Map<String, Object> data, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.ACTION_REQUIRED,
                traceId, data, null, now);
    }

    public static AgentEvent completed(long conversationId, long messageId, long sequence,
                                       String traceId, long latencyMs, int inputTokens,
                                       int outputTokens, Instant now) {
        int safeInput = Math.max(0, inputTokens);
        int safeOutput = Math.max(0, outputTokens);
        int total = safeTokenSum(safeInput, safeOutput);
        return event(conversationId, messageId, sequence, AgentEventType.MESSAGE_COMPLETED,
                traceId, Map.of("status", "COMPLETED", "latencyMs", Math.max(0L, latencyMs),
                        "usage", Map.of("inputCount", safeInput,
                                "outputCount", safeOutput,
                                "totalCount", total)), null, now);
    }

    public static AgentEvent failed(long conversationId, long messageId, long sequence,
                                    String traceId, String code, Instant now) {
        return event(conversationId, messageId, sequence, AgentEventType.MESSAGE_FAILED,
                traceId, Map.of("status", "FAILED", "errorCode", code), code, now);
    }

    private static AgentEvent event(long conversationId, long messageId, long sequence,
                                    AgentEventType type, String traceId, Map<String, Object> data,
                                    String code, Instant now) {
        return new AgentEvent(conversationId, messageId, sequence, type, traceId, data, code,
                now.truncatedTo(ChronoUnit.MICROS));
    }

    private static int safeTokenSum(int inputTokens, int outputTokens) {
        long total = (long) inputTokens + outputTokens;
        return total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;
    }

    private AgentEvents() {
    }
}
