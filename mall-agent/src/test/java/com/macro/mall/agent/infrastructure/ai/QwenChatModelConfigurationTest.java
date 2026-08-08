package com.macro.mall.agent.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.macro.mall.agent.config.AgentCoreConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class QwenChatModelConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(AgentCoreConfiguration.class,
                    QwenChatModelConfiguration.class, StubChatModelConfiguration.class)
            .withPropertyValues(
                    "spring.config.import=classpath:application-agent.yml",
                    "spring.profiles.active=agent-real");

    @Test
    void missingDashscopeKeyFailsFastWithoutDisclosingAnyValue() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasMessageContaining("DASHSCOPE_API_KEY")
                    .hasMessageNotContaining("sk-")
                    .hasMessageNotContaining("Bearer");
        });
    }

    @Test
    void explicitTestKeyCreatesExactlyOneShoppingChatClient() {
        runner.withPropertyValues("DASHSCOPE_API_KEY=fake-test-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ChatClient.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class StubChatModelConfiguration {

        @Bean
        ChatModel chatModel() {
            return mock(ChatModel.class);
        }
    }
}
