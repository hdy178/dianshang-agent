package com.macro.mall.portal.enterprise;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("enterprise-local")
public class EnterpriseFlywayConfiguration {

    @Bean
    FlywayMigrationStrategy enterpriseFlywayMigrationStrategy(DataSource dataSource) {
        return agentFlyway -> {
            agentFlyway.migrate();
            Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/enterprise")
                    .table("flyway_schema_history")
                    .baselineOnMigrate(true)
                    .load()
                    .migrate();
        };
    }
}
