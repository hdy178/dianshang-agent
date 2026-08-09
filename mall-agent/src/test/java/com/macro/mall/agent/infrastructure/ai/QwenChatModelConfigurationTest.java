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
        runner.withPropertyValues("DASHSCOPE_API_KEY=").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseMessage(
                    "DASHSCOPE_API_KEY is required");
            assertThat(rootCause(context.getStartupFailure()).getMessage())
                    .doesNotContain("sk-", "Bearer");
        });
    }

    @Test
    void explicitTestKeyCreatesExactlyOneShoppingChatClient() {
        runner.withPropertyValues("DASHSCOPE_API_KEY=fake-test-key") // gitleaks:allow -- test-only key
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ChatClient.class);
                });
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    @Configuration(proxyBeanMethods = false)
    static class StubChatModelConfiguration {

        @Bean
        ChatModel chatModel() {
            return mock(ChatModel.class);
        }
    }
}
