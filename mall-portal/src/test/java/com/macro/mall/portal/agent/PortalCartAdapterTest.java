package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.ConfirmedCartAction;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.model.OmsCartItem;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.CartProduct;
import com.macro.mall.portal.service.OmsCartItemService;
import com.macro.mall.portal.service.UmsMemberService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.dao.DataIntegrityViolationException;
import java.sql.SQLException;

class PortalCartAdapterTest {

    private OmsCartItemService carts;
    private UmsMemberService members;
    private PortalCartAdapter adapter;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:cart-" + System.nanoTime()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=3000");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE ai_cart_execution (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                + "member_id BIGINT NOT NULL, idempotency_key VARCHAR(80) NOT NULL, "
                + "payload_hash VARCHAR(64) NOT NULL, status VARCHAR(16) NOT NULL, "
                + "cart_item_id BIGINT NULL, result_quantity INT NULL, "
                + "created_at TIMESTAMP(6) NOT NULL, completed_at TIMESTAMP(6) NULL, "
                + "CONSTRAINT uk_ai_cart_execution UNIQUE(member_id,idempotency_key))");
        carts = mock(OmsCartItemService.class);
        members = mock(UmsMemberService.class);
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 1, 0,
                sku(11L, 10L, 10, 0)));
        adapter = new PortalCartAdapter(carts, members, dataSource,
                new DataSourceTransactionManager(dataSource));
    }

    @Test
    void sequentialReplayDoesNotMutateCartTwiceAndSupportsNullCartId() {
        authenticate(42L);
        when(carts.add(any())).thenReturn(1);

        CartMutationResult first = adapter.add(action(42L, 10L, 11L, 2, "idem-1"));
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 0, 0,
                sku(11L, 10L, 0, 0)));
        CartMutationResult replay = adapter.add(action(42L, 10L, 11L, 2, "idem-1"));

        assertThat(first).isEqualTo(new CartMutationResult(null, 2, false));
        assertThat(replay).isEqualTo(new CartMutationResult(null, 2, true));
        verify(carts, times(1)).add(any(OmsCartItem.class));
        verify(carts, times(1)).getCartProduct(10L);
        assertThat(jdbc.queryForObject("SELECT status FROM ai_cart_execution", String.class))
                .isEqualTo("COMPLETED");
    }

    @Test
    void rejectsPayloadMismatchWithoutSecondMutation() {
        authenticate(42L);
        when(carts.add(any())).thenReturn(1);
        adapter.add(action(42L, 10L, 11L, 1, "idem-1"));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 2, "idem-1")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_IDEMPOTENCY_CONFLICT");
        verify(carts, times(1)).add(any());
    }

    @Test
    void rejectsWrongAuthenticatedOwnerBeforeReservationOrCartMutation() {
        authenticate(9L);

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "idem-1")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_OWNER_MISMATCH");
        verify(carts, times(0)).add(any());
        verifyNoInteractions(carts);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void rejectsUnpublishedProductBeforeCartMutation() {
        authenticate(42L);
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 0, 0,
                sku(11L, 10L, 10, 0)));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "unpublished")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_PRODUCT_UNAVAILABLE");

        verify(carts, times(0)).add(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void rejectsDeletedProductBeforeCartMutation() {
        authenticate(42L);
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 1, 1,
                sku(11L, 10L, 10, 0)));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "deleted")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_PRODUCT_UNAVAILABLE");

        verify(carts, times(0)).add(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void rejectsSkuOwnedByAnotherProductBeforeCartMutation() {
        authenticate(42L);
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 1, 0,
                sku(11L, 99L, 10, 0)));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "wrong-sku-owner")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_SKU_UNAVAILABLE");

        verify(carts, times(0)).add(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void rejectsQuantityAboveStockRemainingAfterLocks() {
        authenticate(42L);
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 1, 0,
                sku(11L, 10L, 4, 3)));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 2, "insufficient-stock")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_STOCK_UNAVAILABLE");

        verify(carts, times(0)).add(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void includesExistingSkuQuantityWhenCheckingAvailableStock() {
        authenticate(42L);
        OmsCartItem existing = new OmsCartItem();
        existing.setProductId(10L);
        existing.setProductSkuId(11L);
        existing.setQuantity(5);
        when(carts.list(42L)).thenReturn(List.of(existing));
        when(carts.getCartProduct(10L)).thenReturn(product(10L, 1, 0,
                sku(11L, 10L, 6, 0)));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 2,
                "existing-quantity")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_STOCK_UNAVAILABLE");

        verify(carts, times(0)).add(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    @Test
    void rollbackOfWinnerAllowsRetry() {
        authenticate(42L);
        when(carts.add(any())).thenThrow(new IllegalStateException("db unavailable"))
                .thenReturn(1);

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "idem-1")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_ADD_FAILED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();

        assertThat(adapter.add(action(42L, 10L, 11L, 1, "idem-1")).replayed()).isFalse();
        verify(carts, times(2)).add(any());
    }

    @Test
    void concurrentTransactionsHaveOneWinnerAndOneReplay() throws Exception {
        authenticate(42L);
        CountDownLatch enteredCart = new CountDownLatch(1);
        CountDownLatch releaseCart = new CountDownLatch(1);
        when(carts.add(any())).thenAnswer(invocation -> {
            enteredCart.countDown();
            if (!releaseCart.await(2, TimeUnit.SECONDS)) throw new IllegalStateException("timeout");
            return 1;
        });
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> adapter.add(action(42L, 10L, 11L, 2, "idem-race")));
            assertThat(enteredCart.await(2, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> adapter.add(action(42L, 10L, 11L, 2, "idem-race")));
            releaseCart.countDown();

            assertThat(java.util.List.of(first.get(3, TimeUnit.SECONDS).replayed(),
                            second.get(3, TimeUnit.SECONDS).replayed()))
                    .containsExactlyInAnyOrder(false, true);
        } finally {
            executor.shutdownNow();
        }
        verify(carts, times(1)).add(any());
    }

    @Test
    void duplicateSignatureFromCartServiceIsNotMisclassifiedAsReceiptReplay() {
        authenticate(42L);
        when(carts.add(any())).thenThrow(duplicateFailure("23505", 0))
                .thenThrow(duplicateFailure("23000", 1062));

        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "cart-h2-duplicate")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_ADD_FAILED");
        assertThatThrownBy(() -> adapter.add(action(42L, 10L, 11L, 1, "cart-mysql-duplicate")))
                .isInstanceOf(AgentApplicationException.class)
                .hasMessage("CART_ADD_FAILED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class))
                .isZero();
    }

    private static DataIntegrityViolationException duplicateFailure(String state, int code) {
        return new DataIntegrityViolationException("legacy cart constraint",
                new SQLException("duplicate", state, code));
    }

    private static CartProduct product(long id, int publishStatus, int deleteStatus,
                                       PmsSkuStock... stocks) {
        CartProduct product = new CartProduct();
        product.setId(id);
        product.setPublishStatus(publishStatus);
        product.setDeleteStatus(deleteStatus);
        product.setSkuStockList(List.of(stocks));
        return product;
    }

    private static PmsSkuStock sku(long id, long productId, int stock, int lockStock) {
        PmsSkuStock sku = new PmsSkuStock();
        sku.setId(id);
        sku.setProductId(productId);
        sku.setStock(stock);
        sku.setLockStock(lockStock);
        return sku;
    }

    private void authenticate(long memberId) {
        UmsMember member = new UmsMember();
        member.setId(memberId);
        when(members.getCurrentMember()).thenReturn(member);
    }

    private static ConfirmedCartAction action(long memberId, long productId, long skuId,
                                              int quantity, String key) {
        Instant now = Instant.parse("2026-08-09T00:00:00Z");
        return PendingAction.create(1L, memberId,
                        new CartActionPayload(productId, skuId, quantity), now,
                        Duration.ofMinutes(10), key)
                .confirm(memberId, now).toConfirmedCartAction();
    }
}
