package com.macro.mall.agent.application;

import static com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.model.PayloadHasher;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PendingActionTransactionTest.TestConfiguration.class)
class PendingActionTransactionTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private PendingActionFailureRecorder failureRecorder;
    @Autowired
    private PendingActionTransactionCoordinator coordinator;
    @Autowired
    private AuditPendingActionRepository repository;

    @BeforeEach
    void resetAuditTable() {
        jdbc.execute("DROP TABLE IF EXISTS action_failure_audit");
        jdbc.execute("CREATE TABLE action_failure_audit (source VARCHAR(20) NOT NULL)");
        repository.failure = null;
    }

    @Test
    void failureAuditRequiresNewTransactionAndSurvivesOuterRollback() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO action_failure_audit(source) VALUES ('outer')");
            failureRecorder.record(9L, 42L, 1L, NOW);
            throw new IllegalStateException("roll back outer transaction");
        })).isInstanceOf(IllegalStateException.class);

        List<String> committed = jdbc.queryForList(
                "SELECT source FROM action_failure_audit ORDER BY source", String.class);
        assertThat(committed).containsExactly("failure");
    }

    @Test
    void confirmationCommitsBeforeCartBoundaryAndFinalizationUsesAnotherTransaction() {
        PendingAction pending = PendingAction.rehydrate(9L, 7L, 42L,
                new CartActionPayload(100L, 101L, 1),
                PayloadHasher.sha256(new CartActionPayload(100L, 101L, 1)),
                "idem-boundary", PendingActionStatus.PENDING, NOW.plusSeconds(60), null, 0L);
        repository.action = pending;

        PendingAction confirmed = coordinator.claim(9L, 42L, NOW).confirmed();
        boolean cartSawTransaction = TransactionSynchronizationManager.isActualTransactionActive();
        coordinator.markExecuted(confirmed, NOW.plusSeconds(1));

        assertThat(repository.claimSawTransaction).isTrue();
        assertThat(cartSawTransaction).isFalse();
        assertThat(repository.finalizationSawTransaction).isTrue();
    }

    @Test
    void failureAuditInfrastructureErrorIsSanitizedAndRemainsStable() {
        repository.failure = new IllegalStateException("password=do-not-leak");

        assertThatThrownBy(() -> failureRecorder.record(9L, 42L, 1L, NOW))
                .isInstanceOfSatisfying(AgentApplicationException.class, exception -> {
                    assertThat(exception.code()).isEqualTo("ACTION_FAILURE_AUDIT_FAILED");
                    assertThat(exception.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("password", "do-not-leak");
                    assertThat(exception.getCause()).isNull();
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TestConfiguration {

        @Bean
        DataSource dataSource() {
            return new EmbeddedDatabaseBuilder()
                    .setType(EmbeddedDatabaseType.H2)
                    .generateUniqueName(true)
                    .build();
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        AuditPendingActionRepository pendingActionRepository(JdbcTemplate jdbc) {
            return new AuditPendingActionRepository(jdbc);
        }

        @Bean
        PendingActionFailureRecorder pendingActionFailureRecorder(PendingActionRepository repository) {
            return new PendingActionFailureRecorder(repository);
        }

        @Bean
        PendingActionTransactionCoordinator pendingActionTransactionCoordinator(
                PendingActionRepository repository) {
            return new PendingActionTransactionCoordinator(repository);
        }
    }

    private static final class AuditPendingActionRepository implements PendingActionRepository {

        private final JdbcTemplate jdbc;
        private PendingAction action;
        private boolean claimSawTransaction;
        private boolean finalizationSawTransaction;
        private RuntimeException failure;

        private AuditPendingActionRepository(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        public boolean markFailed(long id, long memberId, long expectedVersion, Instant now) {
            if (failure != null) {
                throw failure;
            }
            return jdbc.update("INSERT INTO action_failure_audit(source) VALUES ('failure')") == 1;
        }

        @Override
        public PendingAction save(PendingAction action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PendingAction> findOwned(long id, long memberId) {
            claimSawTransaction = TransactionSynchronizationManager.isActualTransactionActive();
            return Optional.ofNullable(action);
        }

        @Override
        public Optional<PendingAction> findLatestPendingOwned(long conversationId, long memberId,
                                                              Instant now) {
            return Optional.empty();
        }

        @Override
        public boolean markConfirmed(PendingAction confirmed, Instant now) {
            claimSawTransaction &= TransactionSynchronizationManager.isActualTransactionActive();
            return true;
        }

        @Override
        public boolean markExecuted(long id, long memberId, long expectedVersion, Instant now) {
            finalizationSawTransaction = TransactionSynchronizationManager.isActualTransactionActive();
            return true;
        }

        @Override
        public boolean markCancelled(long id, long memberId, long expectedVersion, Instant now) {
            throw new UnsupportedOperationException();
        }
    }
}
