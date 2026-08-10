package com.macro.mall.portal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        classes = EnterpriseMySqlProfileTest.ProfileTestConfiguration.class,
        properties = "DB_PASSWORD=enterprise-profile-test-password")
@ActiveProfiles("enterprise-local")
class EnterpriseMySqlProfileTest {

    @Autowired
    private Environment environment;

    @Test
    void enterpriseProfileUsesMysqlAndExternalCredentials() {
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:mysql:");
        assertThat(environment.getProperty("spring.datasource.password"))
                .isEqualTo(environment.getProperty("DB_PASSWORD"));
    }

    @Test
    void keepsAgentAndEnterpriseMigrationHistoriesIsolated() {
        assertThat(environment.getProperty("spring.flyway.locations"))
                .isEqualTo("classpath:db/agent");
        assertThat(environment.getProperty("spring.flyway.table"))
                .isEqualTo("flyway_agent_schema_history");
    }

    @Test
    void usesThePortalPortExpectedByTheDesktopClients() {
        assertThat(environment.getProperty("server.port")).isEqualTo("8085");
    }

    @Test
    void disablesHealthChecksForInfrastructureNotUsedByTheLocalEnterpriseRuntime() {
        assertThat(environment.getProperty("management.health.rabbit.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("management.health.redis.enabled")).isEqualTo("false");
    }

    @Test
    void allowsACompleteMultiToolModelTurnWithoutRemovingPerCallTimeouts() {
        assertThat(environment.getProperty("mall.agent.turn-timeout")).isEqualTo("90s");
        assertThat(environment.getProperty("resilience4j.timelimiter.instances.qwen.timeout-duration"))
                .isEqualTo("20s");
    }

    @Configuration(proxyBeanMethods = false)
    static class ProfileTestConfiguration {
    }
}
