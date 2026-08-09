package com.macro.mall.agent.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.macro.mall.agent.domain.port.ConversationTurnLeasePort;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class JdbcConversationTurnLeaseAdapterTest {

    @Test
    void serializesTheSameConversationAcrossIndependentAdapterInstances() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:turn-lease-" + System.nanoTime()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcClient jdbc = JdbcClient.create(dataSource);
        jdbc.sql("CREATE TABLE ai_conversation_turn_lease (conversation_id BIGINT PRIMARY KEY, "
                + "owner_token VARCHAR(36) NOT NULL, expires_at TIMESTAMP(6) NOT NULL)").update();
        JdbcConversationTurnLeaseAdapter firstNode =
                new JdbcConversationTurnLeaseAdapter(jdbc);
        JdbcConversationTurnLeaseAdapter secondNode =
                new JdbcConversationTurnLeaseAdapter(jdbc);

        ConversationTurnLeasePort.Lease first = firstNode.acquire(7L,
                Duration.ofSeconds(1), Duration.ofSeconds(2));
        var executor = Executors.newSingleThreadExecutor();
        try {
            var second = executor.submit(() -> secondNode.acquire(7L,
                    Duration.ofSeconds(1), Duration.ofSeconds(2)));
            Thread.sleep(100L);
            assertThat(second.isDone()).isFalse();

            first.close();
            try (ConversationTurnLeasePort.Lease acquired =
                         second.get(1, TimeUnit.SECONDS)) {
                assertThat(acquired).isNotNull();
            }
        } finally {
            first.close();
            executor.shutdownNow();
        }
    }

    @Test
    void reclaimsExpiredLeaseWithoutAllowingStaleOwnerToReleaseSuccessor() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:expired-turn-lease-" + System.nanoTime()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcClient jdbc = JdbcClient.create(dataSource);
        jdbc.sql("CREATE TABLE ai_conversation_turn_lease (conversation_id BIGINT PRIMARY KEY, "
                + "owner_token VARCHAR(36) NOT NULL, expires_at TIMESTAMP(6) NOT NULL)").update();
        JdbcConversationTurnLeaseAdapter firstNode =
                new JdbcConversationTurnLeaseAdapter(jdbc);
        JdbcConversationTurnLeaseAdapter secondNode =
                new JdbcConversationTurnLeaseAdapter(jdbc);

        ConversationTurnLeasePort.Lease stale = firstNode.acquire(7L,
                Duration.ofMillis(100), Duration.ofMillis(25));
        Thread.sleep(75L);
        ConversationTurnLeasePort.Lease successor = secondNode.acquire(7L,
                Duration.ofSeconds(1), Duration.ofSeconds(1));

        stale.close();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_conversation_turn_lease "
                        + "WHERE conversation_id=7").query(Long.class).single())
                .isOne();
        successor.close();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM ai_conversation_turn_lease "
                        + "WHERE conversation_id=7").query(Long.class).single())
                .isZero();
    }
}
