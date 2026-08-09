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

    @Configuration(proxyBeanMethods = false)
    static class ProfileTestConfiguration {
    }
}
