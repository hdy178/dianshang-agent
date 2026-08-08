package com.macro.mall.agent.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class AgentMigrationIntegrationTest {

    @Test
    void agentMigrationBaselinesNonEmptyMallSchemaAtZeroAndStillExecutesV1() throws Exception {
        String url = "jdbc:h2:mem:agent-migration-" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE legacy_order (id BIGINT PRIMARY KEY)");
            statement.execute("INSERT INTO legacy_order (id) VALUES (41)");
        }

        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/agent")
                .table("flyway_agent_schema_history")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();

        flyway.migrate();

        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            assertThat(count(statement, "SELECT COUNT(*) FROM legacy_order WHERE id = 41"))
                    .isOne();
            assertThat(count(statement, "SELECT COUNT(*) FROM ai_conversation")).isZero();
            assertThat(count(statement, "SELECT COUNT(*) FROM flyway_agent_schema_history "
                    + "WHERE version = '1' AND success = TRUE")).isOne();
        }
    }

    private static long count(Statement statement, String sql) throws Exception {
        try (ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
