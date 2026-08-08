package com.macro.mall.portal.agent.local;

import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

public final class LocalDeterministicChatModel implements ChatModel {

    static final String RESPONSE = "本地模拟导购助手已就绪，请告诉我您的预算和需求。";

    @Override
    public ChatResponse call(Prompt prompt) {
        return response();
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return Flux.just(response());
    }

    private static ChatResponse response() {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(RESPONSE))));
    }
}
