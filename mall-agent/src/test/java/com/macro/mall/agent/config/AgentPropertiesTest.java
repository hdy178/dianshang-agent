package com.macro.mall.agent.config;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class AgentPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(AgentCoreConfiguration.class)
            .withPropertyValues(
                    "mall.agent.model=qwen-plus",
                    "mall.agent.max-tool-calls=5",
                    "mall.agent.turn-timeout=45s",
                    "mall.agent.tool-timeout=3s",
                    "mall.agent.pending-action-ttl=10m",
                    "mall.agent.conversation-retention-days=90");

    private final ApplicationContextRunner defaultModelContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(AgentCoreConfiguration.class)
            .withPropertyValues(
                    "mall.agent.max-tool-calls=5",
                    "mall.agent.turn-timeout=45s",
                    "mall.agent.tool-timeout=3s",
                    "mall.agent.pending-action-ttl=10m",
                    "mall.agent.conversation-retention-days=90");

    @Test
    void bindsEnterpriseDefaults() {
        contextRunner.run(context -> {
            AgentProperties properties = context.getBean(AgentProperties.class);
            assertThat(properties.model()).isEqualTo("qwen-plus");
            assertThat(properties.maxToolCalls()).isEqualTo(5);
            assertThat(properties.turnTimeout()).isEqualTo(Duration.ofSeconds(45));
            assertThat(properties.toolTimeout()).isEqualTo(Duration.ofSeconds(3));
            assertThat(properties.pendingActionTtl()).isEqualTo(Duration.ofMinutes(10));
            assertThat(properties.conversationRetentionDays()).isEqualTo(90);
            assertThat(properties.mockEnabled()).isFalse();
        });
    }

    @Test
    void usesQwenPlusWhenModelIsOmitted() {
        defaultModelContextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AgentProperties.class).model()).isEqualTo("qwen-plus");
        });
    }
}
