package com.macro.mall.portal.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Flux;

/** Strict, fixture-driven Spring AI model used only by the full local HTTP/SSE test. */
final class StrictShoppingFixtureChatModel implements ChatModel {

    private static final Set<String> FORBIDDEN_ARGUMENT_FIELDS = Set.of(
            "memberid", "userid", "authorization", "apikey", "password", "secret",
            "reasoning", "chainofthought", "pendingactionid", "price", "payableamount");

    private final ObjectMapper json;
    private final JsonNode fixture;
    private final AtomicInteger calls = new AtomicInteger();
    private final List<JsonNode> observedToolResults = Collections.synchronizedList(
            new ArrayList<>());

    private StrictShoppingFixtureChatModel(ObjectMapper json, JsonNode fixture) {
        this.json = json;
        this.fixture = fixture;
        validateFixture();
    }

    static StrictShoppingFixtureChatModel fromClasspath(ObjectMapper json, String resource) {
        if (json == null || resource == null || resource.isBlank()) {
            throw new IllegalArgumentException("fixture resource is required");
        }
        ClassLoader loader = StrictShoppingFixtureChatModel.class.getClassLoader();
        try (InputStream input = loader.getResourceAsStream(resource)) {
            if (input == null) throw new IllegalArgumentException("fixture not found: " + resource);
            JsonNode root = json.readTree(input);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("fixture root must be an object");
            }
            return new StrictShoppingFixtureChatModel(json, root);
        } catch (IOException failure) {
            throw new IllegalArgumentException("fixture cannot be read", failure);
        }
    }

    int callCount() {
        return calls.get();
    }

    List<JsonNode> observedToolResults() {
        synchronized (observedToolResults) {
            return observedToolResults.stream()
                    .map(node -> (JsonNode) node.deepCopy()).toList();
        }
    }

    List<JsonNode> expectedToolArguments() {
        List<JsonNode> arguments = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            arguments.add(fixture.path("turns").get(index).path("arguments").deepCopy());
        }
        return List.copyOf(arguments);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        return stream(prompt).blockFirst();
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return Flux.defer(() -> {
            int turn = calls.getAndIncrement();
            JsonNode turns = fixture.path("turns");
            if (turn >= turns.size()) {
                throw new AssertionError("unexpected extra model call " + (turn + 1));
            }
            assertRequiredInput(prompt);
            assertAvailableTools(prompt);
            assertToolProgression(prompt, turn);

            JsonNode expected = turns.get(turn);
            if (expected.has("tool")) {
                String name = expected.path("tool").asText();
                String arguments;
                try {
                    arguments = json.writeValueAsString(expected.path("arguments"));
                } catch (IOException impossible) {
                    throw new AssertionError("fixture arguments cannot be encoded", impossible);
                }
                AssistantMessage toolRequest = AssistantMessage.builder().content("")
                        .toolCalls(List.of(new AssistantMessage.ToolCall(
                                "fixture-call-" + (turn + 1), "function", name, arguments)))
                        .build();
                return Flux.just(new ChatResponse(List.of(new Generation(toolRequest))));
            }
            String content = expected.path("assistant").path("content").asText();
            if (content.isBlank()) throw new AssertionError("final assistant content is missing");
            return Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage(content)))));
        });
    }

    private void assertRequiredInput(Prompt prompt) {
        String userText = prompt.getInstructions().stream()
                .filter(UserMessage.class::isInstance)
                .map(Message::getText)
                .reduce((left, right) -> left + "\n" + right).orElse("");
        for (JsonNode fragment : fixture.path("inputContains")) {
            if (!userText.contains(fragment.asText())) {
                throw new AssertionError("required input fragment missing: " + fragment.asText());
            }
        }
    }

    private void assertAvailableTools(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
            throw new AssertionError("tool-calling options are required");
        }
        Set<String> actual = new LinkedHashSet<>();
        for (ToolCallback callback : options.getToolCallbacks()) {
            actual.add(callback.getToolDefinition().name());
        }
        Set<String> expected = new LinkedHashSet<>();
        fixture.path("availableTools").forEach(node -> expected.add(node.asText()));
        if (!actual.equals(expected)) {
            throw new AssertionError("available tools differ: expected=" + expected + ", actual=" + actual);
        }
    }

    private void assertToolProgression(Prompt prompt, int turn) {
        List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
        prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .forEach(message -> responses.addAll(message.getResponses()));
        if (responses.size() != turn) {
            throw new AssertionError("tool-result progression differs at model call " + (turn + 1)
                    + ": expected=" + turn + ", actual=" + responses.size());
        }
        for (int index = 0; index < responses.size(); index++) {
            JsonNode expectedTurn = fixture.path("turns").get(index);
            ToolResponseMessage.ToolResponse response = responses.get(index);
            String expectedName = expectedTurn.path("tool").asText();
            if (!expectedName.equals(response.name())) {
                throw new AssertionError("tool-result order differs at index " + index);
            }
            JsonNode result;
            try {
                result = json.readTree(response.responseData());
            } catch (IOException invalid) {
                throw new AssertionError("tool result is not JSON for " + expectedName, invalid);
            }
            synchronized (observedToolResults) {
                if (observedToolResults.size() <= index) {
                    observedToolResults.add(result.deepCopy());
                }
            }
            assertExpectedResult(expectedName, result);
        }
    }

    private static void assertExpectedResult(String toolName, JsonNode result) {
        if (result == null || !result.isObject()) {
            throw new AssertionError("tool result must be an object: " + toolName);
        }
        switch (toolName) {
            case "searchProducts" -> assertProductIds(result.path("products"), List.of(1001L));
            case "getProductDetails" -> assertProductIds(result.path("products"),
                    List.of(1001L, 1002L, 1003L));
            case "calculateBestPromotion" -> {
                requireDecimal(result, "originalAmount", "6899");
                requireDecimal(result, "payableAmount", "6599");
            }
            case "compareProducts" -> {
                assertProductIds(result.path("products"), List.of(1001L, 1002L, 1003L));
                if (!result.path("missingProductIds").isArray()
                        || !result.path("missingProductIds").isEmpty()
                        || result.path("observedAt").asText().isBlank()) {
                    throw new AssertionError("comparison result is incomplete");
                }
            }
            case "prepareAddToCart" -> {
                if (result.path("pendingActionId").longValue() < 1
                        || result.path("productId").longValue() != 1001L
                        || result.path("skuId").longValue() != 10011L
                        || result.path("quantity").intValue() != 1
                        || !"PENDING".equals(result.path("status").asText())) {
                    throw new AssertionError("prepared action result differs");
                }
            }
            default -> throw new AssertionError("unexpected tool result: " + toolName);
        }
        assertNoSensitiveFields(result);
    }

    private static void assertProductIds(JsonNode products, List<Long> expected) {
        if (!products.isArray()) throw new AssertionError("products result must be an array");
        List<Long> ids = new ArrayList<>();
        products.forEach(product -> ids.add(product.path("productId").longValue()));
        if (!ids.equals(expected)) {
            throw new AssertionError("product ids differ: expected=" + expected + ", actual=" + ids);
        }
    }

    private static void requireDecimal(JsonNode root, String field, String expected) {
        if (!root.path(field).isNumber()
                || root.path(field).decimalValue().compareTo(new java.math.BigDecimal(expected)) != 0) {
            throw new AssertionError(field + " differs");
        }
    }

    private void validateFixture() {
        if (!fixture.path("inputContains").isArray()
                || fixture.path("inputContains").isEmpty()
                || !fixture.path("availableTools").isArray()
                || fixture.path("availableTools").size() != 6
                || !fixture.path("turns").isArray()
                || fixture.path("turns").size() != 6) {
            throw new IllegalArgumentException("fixture shape is invalid");
        }
        for (int index = 0; index < 5; index++) {
            JsonNode turn = fixture.path("turns").get(index);
            if (turn.path("tool").asText().isBlank() || !turn.path("arguments").isObject()) {
                throw new IllegalArgumentException("fixture tool turn is invalid: " + index);
            }
            assertNoForbiddenArguments(turn.path("arguments"));
        }
        if (fixture.path("turns").get(5).path("assistant").path("content").asText().isBlank()) {
            throw new IllegalArgumentException("fixture final turn is invalid");
        }
    }

    private static void assertNoForbiddenArguments(JsonNode arguments) {
        arguments.fieldNames().forEachRemaining(name -> {
            String normalized = name.replaceAll("[^A-Za-z0-9]", "")
                    .toLowerCase(Locale.ROOT);
            if (FORBIDDEN_ARGUMENT_FIELDS.contains(normalized)) {
                throw new IllegalArgumentException("fixture contains forbidden argument: " + name);
            }
        });
        arguments.elements().forEachRemaining(StrictShoppingFixtureChatModel::assertNoForbiddenArguments);
    }

    private static void assertNoSensitiveFields(JsonNode node) {
        node.fieldNames().forEachRemaining(name -> {
            String normalized = name.replaceAll("[^A-Za-z0-9]", "")
                    .toLowerCase(Locale.ROOT);
            if (normalized.contains("memberid") || normalized.contains("userid")
                    || normalized.contains("authorization") || normalized.contains("apikey")
                    || normalized.contains("reasoning") || normalized.contains("chainofthought")
                    || normalized.contains("prompt") || normalized.contains("password")
                    || normalized.contains("secret")) {
                throw new AssertionError("sensitive tool-result field: " + name);
            }
        });
        node.elements().forEachRemaining(StrictShoppingFixtureChatModel::assertNoSensitiveFields);
    }
}
