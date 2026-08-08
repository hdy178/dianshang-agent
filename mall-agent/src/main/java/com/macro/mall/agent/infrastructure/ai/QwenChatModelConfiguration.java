package com.macro.mall.agent.infrastructure.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Profile("!agent-mock")
public class QwenChatModelConfiguration {

    public QwenChatModelConfiguration(Environment environment) {
        String apiKey = environment.getProperty("DASHSCOPE_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("DASHSCOPE_API_KEY is required");
        }
    }

    @Bean
    ChatClient shoppingChatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }
}
