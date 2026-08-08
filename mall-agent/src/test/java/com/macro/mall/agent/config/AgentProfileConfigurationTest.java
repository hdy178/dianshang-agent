package com.macro.mall.agent.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AgentProfileConfigurationTest {

    @Test
    void agentMockDisablesRealModelDocumentButKeepsSharedFlywayNamespace() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=agent,agent-mock")
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("spring.flyway.locations"))
                            .isEqualTo("classpath:db/agent");
                    assertThat(context.getEnvironment().getProperty("spring.flyway.table"))
                            .isEqualTo("flyway_agent_schema_history");
                    assertThat(context.getEnvironment().getProperty(
                            "spring.flyway.baseline-on-migrate", Boolean.class)).isTrue();
                    assertThat(context.getEnvironment().getProperty(
                            "spring.flyway.baseline-version")).isEqualTo("0");
                    assertThat(context.getEnvironment().getProperty("spring.ai.openai.api-key"))
                            .isNull();
                });
    }
}
