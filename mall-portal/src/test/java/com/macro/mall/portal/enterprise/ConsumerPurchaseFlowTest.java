package com.macro.mall.portal.enterprise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.AddCartRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ReturnRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceService;
import com.macro.mall.portal.provider.SandboxLogisticsProvider;
import com.macro.mall.portal.provider.SandboxPaymentProvider;
import com.macro.mall.portal.provider.SandboxSmsProvider;
import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.portal.service.impl.MySqlUmsMemberCacheService;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class ConsumerPurchaseFlowTest {

    private static DataSource dataSource;

    private ConsumerCommerceService commerce;
    private JdbcTemplate jdbc;
    private final java.util.ArrayList<Long> cartItemIds = new java.util.ArrayList<>();
    private final java.util.ArrayList<Long> orderIds = new java.util.ArrayList<>();
    private Long checkoutId;
    private Long smsDeliveryId;

    @BeforeAll
    static void migrateEnterpriseSchema() {
        dataSource = new DriverManagerDataSource(
                setting("DB_URL", "jdbc:mysql://127.0.0.1:3307/mall_enterprise?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"),
                setting("DB_USERNAME", "mall_app"),
                setting("DB_PASSWORD", null));
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/enterprise")
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }

    @BeforeEach
    void setUp() {
        UmsMember member = new UmsMember();
        member.setId(900020L);
        member.setUsername("enterprise_buyer");
        member.setNickname("Enterprise Buyer");
        member.setStatus(1);
        UmsMemberService members = mock(UmsMemberService.class);
        when(members.getCurrentMember()).thenReturn(member);

        Clock clock = Clock.systemUTC();
        commerce = new ConsumerCommerceService(
                dataSource,
                members,
                new SandboxPaymentProvider(dataSource, clock),
                new SandboxLogisticsProvider(dataSource, clock),
                clock);
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void cleanCreatedRecords() {
        if (!orderIds.isEmpty()) {
            String placeholders = String.join(",", orderIds.stream().map(id -> "?").toList());
            Object[] parameters = orderIds.toArray();
            jdbc.update("delete from ec_return_case where order_id in (" + placeholders + ")", parameters);
            jdbc.update("delete from ec_shipment where order_id in (" + placeholders + ")", parameters);
            jdbc.update("delete from mms_order_shop where order_id in (" + placeholders + ")", parameters);
            jdbc.update("delete from oms_order_item where order_id in (" + placeholders + ")", parameters);
            jdbc.update("delete from oms_order where id in (" + placeholders + ")", parameters);
        }
        if (checkoutId != null) {
            jdbc.update("""
                    update pms_sku_stock s join ec_checkout_item ci on ci.sku_id=s.id
                    join ec_checkout c on c.id=ci.checkout_id
                    set s.stock=s.stock+ci.quantity where c.id=? and c.status='PAID'
                    """, checkoutId);
            jdbc.update("""
                    update pms_sku_stock s join ec_checkout_item ci on ci.sku_id=s.id
                    join ec_checkout c on c.id=ci.checkout_id
                    set s.lock_stock=s.lock_stock-ci.quantity where c.id=? and c.status='ORDERED'
                    """, checkoutId);
            jdbc.update("delete from ec_payment where checkout_id=?", checkoutId);
            jdbc.update("delete from ec_checkout_item where checkout_id=?", checkoutId);
            jdbc.update("delete from ec_checkout where id=?", checkoutId);
        }
        if (!cartItemIds.isEmpty()) {
            String placeholders = String.join(",", cartItemIds.stream().map(id -> "?").toList());
            jdbc.update("delete from oms_cart_item where id in (" + placeholders + ")", cartItemIds.toArray());
        }
        if (smsDeliveryId != null) {
            jdbc.update("delete from ec_sms_delivery where id=?", smsDeliveryId);
        }
        jdbc.update("delete from ec_action_receipt where member_id=900020 and idempotency_key like '%-test-cleanup-marker-%'");
    }

    @Test
    void purchasesAcrossTwoShopsAndCompletesAfterSale() {
        String run = "test-cleanup-marker-" + UUID.randomUUID();
        var laptop = commerce.addToCart(new AddCartRequest(910000L, 911000L, 1, "cart-laptop-" + run));
        var television = commerce.addToCart(new AddCartRequest(910012L, 911012L, 1, "cart-tv-" + run));
        cartItemIds.add(laptop.cartItemId());
        cartItemIds.add(television.cartItemId());

        var checkout = commerce.prepareCheckout(new CheckoutRequest(
                List.of(laptop.cartItemId(), television.cartItemId()), 950001L, null, "SANDBOX"));
        checkoutId = checkout.checkoutId();
        assertThat(checkout.shops()).extracting(shop -> shop.shopId())
                .containsExactlyInAnyOrder(920001L, 920003L);
        assertThat(checkout.shops()).allSatisfy(shop -> assertThat(shop.items()).hasSize(1));

        var created = commerce.createOrders(checkout.checkoutId(), "orders-" + run);
        orderIds.addAll(created.orderIds());
        var replayed = commerce.createOrders(checkout.checkoutId(), "orders-" + run);
        assertThat(created.childOrders()).hasSize(2);
        assertThat(replayed).isEqualTo(created);

        var paid = commerce.pay(checkout.checkoutId(), "payment-" + run);
        var paymentReplay = commerce.pay(checkout.checkoutId(), "payment-" + run);
        assertThat(paid.status()).isEqualTo("PAID");
        assertThat(paymentReplay).isEqualTo(paid);
        assertThat(orderStatuses(created.orderIds())).containsOnly(1);

        long orderId = created.childOrders().get(0).orderId();
        var shipment = commerce.dispatch(orderId, "ship-" + run);
        assertThat(shipment.trackingNumber()).startsWith("SBOX");
        assertThat(commerce.confirmReceipt(orderId, "receive-" + run).status()).isEqualTo("COMPLETED");

        Long orderItemId = jdbc.queryForObject(
                "select id from oms_order_item where order_id=? order by id limit 1", Long.class, orderId);
        var returnCase = commerce.requestReturn(new ReturnRequest(
                orderId, orderItemId, "Changed requirements", "return-" + run));
        assertThat(returnCase.status()).isEqualTo("REQUESTED");
        assertThat(jdbc.queryForObject(
                "select fulfillment_status from mms_order_shop where order_id=?", String.class, orderId))
                .isEqualTo("AFTER_SALE");
    }

    @Test
    void sandboxSmsAuditsDeliveryWithoutStoringThePlainCode() {
        SandboxSmsProvider sms = new SandboxSmsProvider(dataSource, Clock.systemUTC(), true);

        var delivery = sms.sendVerificationCode("13990000020", "482913", "REGISTER");
        smsDeliveryId = delivery.deliveryId();

        assertThat(delivery.status()).isEqualTo("SANDBOX_DELIVERED");
        assertThat(delivery.clientCode()).isEqualTo("482913");
        assertThat(jdbc.queryForObject(
                "select code_hash from ec_sms_delivery where id=?", String.class, delivery.deliveryId()))
                .doesNotContain("482913");
    }

    @Test
    void mysqlVerificationCodeIsHashedOneTimeAndRestartSafe() {
        MySqlUmsMemberCacheService cache = new MySqlUmsMemberCacheService(
                dataSource, new BCryptPasswordEncoder(), Clock.systemUTC());
        cache.setAuthCode("13990000020", "482913");

        assertThat(cache.getAuthCode("13990000020")).isNull();
        assertThat(cache.verifyAuthCode("13990000020", "000000")).isFalse();
        assertThat(cache.verifyAuthCode("13990000020", "482913")).isTrue();
        assertThat(cache.verifyAuthCode("13990000020", "482913")).isFalse();
    }

    private List<Integer> orderStatuses(List<Long> orderIds) {
        String placeholders = String.join(",", orderIds.stream().map(id -> "?").toList());
        return jdbc.queryForList(
                "select status from oms_order where id in (" + placeholders + ")",
                Integer.class,
                orderIds.toArray());
    }

    private static String setting(String name, String defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
