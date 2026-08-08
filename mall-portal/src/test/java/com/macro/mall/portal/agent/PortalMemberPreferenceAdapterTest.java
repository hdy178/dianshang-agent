package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.PreferenceCachePort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PortalMemberPreferenceAdapterTest {

    private JdbcTemplate jdbc;
    private PreferenceCachePort cache;
    private PortalMemberPreferenceAdapter adapter;
    private TransactionTemplate transactions;

    @BeforeEach
    void setUp() {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:pref-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE ai_user_memory (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                + "member_id BIGINT NOT NULL, preference_key VARCHAR(80) NOT NULL, "
                + "value_json CLOB NOT NULL, source_message_id BIGINT NULL, "
                + "consent_version VARCHAR(40) NOT NULL, expires_at TIMESTAMP NULL, "
                + "deleted_at TIMESTAMP NULL, created_at TIMESTAMP NOT NULL)");
        cache = mock(PreferenceCachePort.class);
        adapter = new PortalMemberPreferenceAdapter(source, cache,
                Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC));
        transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    @Test
    void replacePersistsOnlyCanonicalAllowedRowsAndRoundTrips() {
        MemberPreferences preferences = new MemberPreferences(Set.of(2L, 1L), Set.of(4L),
                new BigDecimal("99.90"), Map.of("color", "blue", "size", "L"));

        adapter.replaceAuthorizedPreferences(7L, preferences);

        MemberPreferences restored = adapter.findAuthorizedPreferences(7L);
        assertThat(restored.brandIds()).containsExactlyInAnyOrderElementsOf(preferences.brandIds());
        assertThat(restored.categoryIds()).containsExactlyInAnyOrderElementsOf(preferences.categoryIds());
        assertThat(restored.typicalBudget()).isEqualByComparingTo(preferences.typicalBudget());
        assertThat(restored.attributes()).isEqualTo(preferences.attributes());
        assertThat(jdbc.queryForList("SELECT preference_key FROM ai_user_memory "
                + "WHERE deleted_at IS NULL", String.class))
                .containsExactlyInAnyOrder("brandIds", "categoryIds", "typicalBudget", "attributes");
        assertThat(jdbc.queryForList("SELECT consent_version FROM ai_user_memory", String.class))
                .containsOnly("v1");
        verify(cache).evict(7L);
    }

    @Test
    void ignoresUnknownExpiredDeletedAndRejectsMalformedAllowedData() {
        insert(7L, "unknown", "{\"secret\":true}", null, null);
        insert(7L, "brandIds", "[1]", "2026-08-08T00:00:00Z", null);
        insert(7L, "categoryIds", "[2]", null, "2026-08-08T00:00:00Z");
        insert(7L, "attributes", "{malformed", null, null);

        assertThatThrownBy(() -> adapter.findAuthorizedPreferences(7L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PREFERENCE_DATA_INVALID");
    }

    @Test
    void rejectsUnknownAttributeAndInvalidBoundaryValues() {
        assertThatThrownBy(() -> adapter.replaceAuthorizedPreferences(7L,
                new MemberPreferences(Set.of(-1L), Set.of(), BigDecimal.ZERO,
                        Map.of("phone", "secret"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("INVALID_PREFERENCES");
    }

    @Test
    void clearSoftDeletesOnlyOwnerAndEvictsAfterSuccess() {
        insert(7L, "brandIds", "[1]", null, null);
        insert(8L, "brandIds", "[2]", null, null);

        adapter.clear(7L);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_user_memory "
                + "WHERE member_id=7 AND deleted_at IS NULL", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_user_memory "
                + "WHERE member_id=8 AND deleted_at IS NULL", Long.class)).isOne();
        verify(cache).evict(7L);
    }

    @Test
    void rollbackDoesNotEvictOrPublishUncommittedPreferences() {
        transactions.executeWithoutResult(status -> {
            adapter.replaceAuthorizedPreferences(7L, MemberPreferences.empty());
            status.setRollbackOnly();
        });

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_user_memory", Long.class)).isZero();
        org.mockito.Mockito.verify(cache, org.mockito.Mockito.never()).evict(7L);
    }

    @Test
    void cacheHitAvoidsDatabaseAndReturnsTypedValue() {
        MemberPreferences cached = new MemberPreferences(Set.of(9L), Set.of(), null, Map.of());
        when(cache.get(7L)).thenReturn(java.util.Optional.of(cached));

        assertThat(adapter.findAuthorizedPreferences(7L)).isSameAs(cached);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_user_memory", Long.class)).isZero();
    }

    @Test
    void storageRejectsFractionalIdsInsteadOfTruncatingThem() {
        insert(7L, "brandIds", "[1.5]", null, null);

        assertThatThrownBy(() -> adapter.findAuthorizedPreferences(7L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("PREFERENCE_DATA_INVALID");
    }

    private void insert(long member, String key, String json, String expires, String deleted) {
        jdbc.update("INSERT INTO ai_user_memory(member_id,preference_key,value_json,"
                        + "consent_version,expires_at,deleted_at,created_at) VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP)",
                member, key, json, "v1", expires == null ? null : java.sql.Timestamp.from(Instant.parse(expires)),
                deleted == null ? null : java.sql.Timestamp.from(Instant.parse(deleted)));
    }
}
