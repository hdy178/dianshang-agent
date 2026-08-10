package com.macro.mall.portal.agent.local;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import java.util.Map;
import java.util.List;

class LocalDeterministicChatModelTest {

    private final LocalDeterministicChatModel model = new LocalDeterministicChatModel();

    @Test
    void startsACommercePlanFromOneCompleteRequest() {
        ChatResponse answer = model.call(new Prompt(java.util.List.of(
                new UserMessage("预算7000元，电脑，适合Java开发和出差"))));

        assertThat(answer.getResult().getOutput().getToolCalls()).singleElement()
                .extracting(AssistantMessage.ToolCall::name).isEqualTo("searchProducts");
        assertThat(answer.getResult().getOutput().getToolCalls().get(0).arguments())
                .contains("笔记本").contains("7000");
    }

    @Test
    void keepsTheGreetingForAnEmptyPrompt() {
        assertThat(model.call(new Prompt(java.util.List.of())).getResult().getOutput().getText())
                .isEqualTo(LocalDeterministicChatModel.RESPONSE);
    }

}
