package com.macro.mall.portal.enterprise;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EnterpriseMigrationTest {

    private static String url;
    private static String username;
    private static String password;

    @BeforeAll
    static void migrateEnterpriseSchema() {
        url = setting("DB_URL", "jdbc:mysql://127.0.0.1:3307/mall_enterprise?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true");
        username = setting("DB_USERNAME", "mall_app");
        password = setting("DB_PASSWORD", null);
        assertThat(password)
                .as("DB_PASSWORD must be provided by the ignored enterprise runtime contract")
                .isNotBlank();

        Flyway.configure()
                .dataSource(url, username, password)
                .locations("classpath:db/enterprise")
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }

    @Test
    void createsMarketplaceAndCustomerServiceOwnershipTables() throws SQLException {
        assertThat(tableCount("mms_shop")).isEqualTo(1);
        assertThat(tableCount("mms_shop_staff")).isEqualTo(1);
        assertThat(tableCount("mms_product_ownership")).isEqualTo(1);
        assertThat(tableCount("mms_statement")).isEqualTo(1);
        assertThat(tableCount("cs_conversation")).isEqualTo(1);
        assertThat(tableCount("cs_message")).isEqualTo(1);
        assertThat(tableCount("cs_assignment")).isEqualTo(1);
        assertThat(tableCount("ec_member_read_history")).isEqualTo(1);
        assertThat(tableCount("ec_member_product_collection")).isEqualTo(1);
        assertThat(tableCount("ec_member_brand_attention")).isEqualTo(1);
        assertThat(tableCount("mms_shop_audit")).isEqualTo(1);
        assertThat(tableCount("mms_shop_qualification")).isEqualTo(1);
        assertThat(tableCount("mms_product_audit")).isEqualTo(1);
        assertThat(tableCount("mms_home_resource")).isEqualTo(1);
        assertThat(tableCount("mms_product_recommend_score")).isEqualTo(1);
    }

    @Test
    void seedsDesktopCatalogWithStableOwnershipAndImages() throws SQLException {
        assertThat(queryLong("SELECT COUNT(*) FROM pms_product_source")).isEqualTo(36);
        assertThat(queryLong("SELECT COUNT(*) FROM pms_product WHERE id BETWEEN 910000 AND 910035 AND publish_status=1"))
                .isEqualTo(36);
        assertThat(queryLong("SELECT COUNT(*) FROM pms_product WHERE (id < 910000 OR id > 910035) AND publish_status=1"))
                .isZero();
        assertThat(queryLong("SELECT COUNT(*) FROM mms_product_ownership WHERE product_id BETWEEN 910000 AND 910035"))
                .isEqualTo(36);
        assertThat(queryLong("SELECT COUNT(*) FROM pms_product WHERE id BETWEEN 910000 AND 910035 AND pic LIKE '/local/catalog/amazon-2023/%.jpg'"))
                .isEqualTo(36);
        assertThat(queryLong("SELECT COUNT(*) FROM sms_home_new_product WHERE product_id BETWEEN 910000 AND 910035 AND recommend_status=1"))
                .isGreaterThanOrEqualTo(8);
        assertThat(queryLong("SELECT COUNT(*) FROM sms_home_recommend_product WHERE product_id BETWEEN 910000 AND 910035 AND recommend_status=1"))
                .isGreaterThanOrEqualTo(8);
    }

    private static long tableCount(String tableName) throws SQLException {
        return queryLong(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",
                tableName);
    }

    private static long queryLong(String sql, Object... arguments) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, username, password);
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < arguments.length; index++) {
                statement.setObject(index + 1, arguments[index]);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                return resultSet.getLong(1);
            }
        }
    }

    private static String setting(String name, String defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
