package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import reactor.core.publisher.Flux;

class StrictShoppingFixtureChatModelTest {

    private static final List<String> AVAILABLE_TOOLS = List.of(
            "searchProducts", "getProductDetails", "compareProducts",
            "calculateBestPromotion", "getMemberPreferences", "prepareAddToCart",
            "getCurrentTime", "queryCart", "prepareCheckout", "prepareOrder", "queryOrders",
            "requestHumanService");

    @Test
    void rejectsASecondSubscriptionToTheSamePublisherAsASecondModelCall() {
        StrictShoppingFixtureChatModel model = StrictShoppingFixtureChatModel.fromClasspath(
                new ObjectMapper(), "agent/qwen-shopping-flow.json");
        ToolCallback[] callbacks = AVAILABLE_TOOLS.stream()
                .map(StrictShoppingFixtureChatModelTest::callback)
                .toArray(ToolCallback[]::new);
        Prompt prompt = new Prompt(List.of(new UserMessage(
                "预算7000，32G内存，适合Java开发和出差")),
                OpenAiChatOptions.builder().toolCallbacks(callbacks).build());

        Flux<ChatResponse> publisher = model.stream(prompt);

        assertThat(publisher.blockFirst()).isNotNull();
        assertThat(model.callCount()).isEqualTo(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        publisher.subscribe(ignored -> { }, failure::set);

        assertThat(failure.get()).isInstanceOf(AssertionError.class)
                .hasMessageContaining("tool-result progression differs");
        assertThat(model.callCount()).isEqualTo(2);
    }

    private static ToolCallback callback(String name) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name(name).description("strict fixture test")
                        .inputSchema("{\"type\":\"object\"}").build();
            }

            @Override
            public String call(String toolInput) {
                throw new AssertionError("fixture test must not execute tools");
            }
        };
    }
}
