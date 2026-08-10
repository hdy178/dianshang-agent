package com.macro.mall.portal.agent.local;

import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import reactor.core.publisher.Flux;

public final class LocalDeterministicChatModel implements ChatModel {

    static final String RESPONSE = "本地模拟导购助手已就绪，请告诉我您的预算和需求。";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public ChatResponse call(Prompt prompt) {
        return response(prompt);
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return Flux.just(response(prompt));
    }

    private static String lastUserMessage(Prompt prompt) {
        if (prompt == null || prompt.getInstructions() == null) return "";
        return prompt.getInstructions().stream()
                .filter(UserMessage.class::isInstance)
                .map(Message::getText)
                .reduce((first, second) -> second)
                .orElse("");
    }

    private static ChatResponse response(String input) {
        String normalized = input == null ? "" : input.trim();
        String content = RESPONSE;
        if (!normalized.isBlank()) {
            if (normalized.contains("电脑") || normalized.contains("笔记本")) {
                content = "收到，您想选购电脑。我会重点比较性能、续航、屏幕和售后；请告诉我预算范围和主要用途。";
            } else if (normalized.matches(".*\\d+.*") && normalized.contains("元")) {
                content = "预算已记录为" + normalized
                        + "。请再告诉我主要用途（办公、编程、游戏或设计）以及是否偏好轻薄本，我就能开始筛选。";
            } else {
                content = "已记录您的需求：" + normalized
                        + "。请补充预算、使用场景或品牌偏好，我会据此继续筛选和比较。";
            }
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }

    /** Deterministic local planner: one complete request still exercises the commerce tools. */
    private static ChatResponse response(Prompt prompt) {
        String input = lastUserMessage(prompt);
        if (input.isBlank()) return response(input);
        int toolResults = prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance).map(ToolResponseMessage.class::cast)
                .mapToInt(message -> message.getResponses().size()).sum();
        int candidateCount = productIds(prompt, 3).size();
        if (toolResults >= (candidateCount >= 2 ? 4 : 3)) {
            return response(finalAnswer(input, prompt));
        }
        String name;
        String arguments;
        try {
            if (toolResults == 0) {
                name = "searchProducts";
                arguments = JSON.writeValueAsString(searchArguments(input));
            } else if (toolResults == 1) {
                name = "getProductDetails";
                arguments = JSON.writeValueAsString(Map.of("productIds", productIds(prompt, 3)));
            } else if (toolResults == 2 && candidateCount >= 2) {
                name = "compareProducts";
                arguments = JSON.writeValueAsString(Map.of("productIds", productIds(prompt, 3),
                        "dimensions", List.of("价格", "内存", "存储", "库存")));
            } else {
                name = "calculateBestPromotion";
                JsonNode details = toolJson(prompt, 1);
                JsonNode product = details.path("products").path(0);
                arguments = JSON.writeValueAsString(Map.of("productId", product.path("productId").asLong(),
                        "skuId", product.path("skus").path(0).path("skuId").asLong(), "quantity", 1));
            }
        } catch (Exception failure) {
            return response(input);
        }
        AssistantMessage toolRequest = AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("local-call-" + (toolResults + 1),
                        "function", name, arguments))).build();
        return new ChatResponse(List.of(new Generation(toolRequest)));
    }

    private static Map<String, Object> searchArguments(String input) {
        String keyword = input.contains("电脑") || input.contains("笔记本") ? "笔记本"
                : input.contains("手机") ? "手机" : input.contains("椅") ? "办公椅" : "";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d{3,6})\\s*元").matcher(input);
        java.math.BigDecimal max = matcher.find() ? new java.math.BigDecimal(matcher.group(1)) : null;
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("keyword", keyword); result.put("page", 0); result.put("pageSize", 3);
        if (max != null) result.put("maxPrice", max);
        return result;
    }

    private static List<Long> productIds(Prompt prompt, int limit) {
        JsonNode products = firstToolJson(prompt).path("products");
        List<Long> ids = new java.util.ArrayList<>();
        products.forEach(node -> { if (ids.size() < limit) ids.add(node.path("productId").asLong()); });
        return ids;
    }

    private static JsonNode firstToolJson(Prompt prompt) { return toolJson(prompt, 0); }
    private static JsonNode lastToolJson(Prompt prompt) {
        List<JsonNode> values = new java.util.ArrayList<>();
        prompt.getInstructions().stream().filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast).flatMap(message -> message.getResponses().stream())
                .forEach(response -> { try { values.add(JSON.readTree(response.responseData())); } catch (Exception ignored) { } });
        return values.isEmpty() ? JSON.createObjectNode() : values.get(values.size() - 1);
    }
    private static JsonNode toolJson(Prompt prompt, int index) {
        List<JsonNode> values = new java.util.ArrayList<>();
        prompt.getInstructions().stream().filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast).flatMap(message -> message.getResponses().stream())
                .forEach(response -> { try { values.add(JSON.readTree(response.responseData())); } catch (Exception ignored) { } });
        return values.size() > index ? values.get(index) : JSON.createObjectNode();
    }
    private static String finalAnswer(String input, Prompt prompt) {
        JsonNode products = toolJson(prompt, 0).path("products");
        String first = products.path(0).path("name").asText("暂无符合条件的商品");
        return "我按“" + input + "”从商城目录筛选了 " + products.size() + " 款商品，首选是「"
                + first + "」。已完成详情、参数对比和促销计算；商品卡片展示了可核验结果。如需加入购物车，请在下方确认。";
    }
}
