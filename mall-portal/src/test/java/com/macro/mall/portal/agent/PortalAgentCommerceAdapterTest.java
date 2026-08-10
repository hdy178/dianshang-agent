package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.customer.service.CustomerServiceModels.ConversationView;
import com.macro.mall.portal.customer.service.CustomerServiceService;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.OrderCreation;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceService;
import com.macro.mall.portal.service.UmsMemberService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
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

class PortalAgentCommerceAdapterTest {
    private static DataSource dataSource;

    private JdbcTemplate jdbc;
    private ConsumerCommerceService commerce;
    private CustomerServiceService customerService;
    private PortalAgentPendingActionService actions;
    private PortalCheckoutAdapter checkout;
    private PortalHumanServiceAdapter human;
    private PortalOrderQueryAdapter orders;
    private long checkoutId;

    @BeforeAll
    static void migrate() {
        dataSource = new DriverManagerDataSource(
                setting("DB_URL", "jdbc:mysql://127.0.0.1:3307/mall_enterprise?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"),
                setting("DB_USERNAME", "mall_app"), setting("DB_PASSWORD", null));
        Flyway.configure().dataSource(dataSource).locations("classpath:db/enterprise")
                .baselineOnMigrate(true).load().migrate();
    }

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        UmsMember member = new UmsMember();
        member.setId(900020L);
        member.setStatus(1);
        UmsMemberService members = mock(UmsMemberService.class);
        when(members.getCurrentMember()).thenReturn(member);
        commerce = mock(ConsumerCommerceService.class);
        customerService = mock(CustomerServiceService.class);
        Clock clock = Clock.systemUTC();
        actions = new PortalAgentPendingActionService(dataSource, members, commerce,
                customerService, new ObjectMapper().findAndRegisterModules(), clock);
        checkout = new PortalCheckoutAdapter(dataSource, members, commerce, actions, clock);
        human = new PortalHumanServiceAdapter(members, actions);
        orders = new PortalOrderQueryAdapter(dataSource, members);
        checkoutId = 880_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 10_000_000L);
        jdbc.update("""
                insert into ec_checkout(
                    id,checkout_no,member_id,address_id,payment_method,status,total_amount,payable_amount)
                values(?,?,900020,950001,'SANDBOX','PREPARED',1999,1999)
                """, checkoutId, "AGENT-TEST-" + checkoutId);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from ec_agent_pending_action where member_id=900020 and conversation_id=700001");
        jdbc.update("delete from ec_checkout where id=?", checkoutId);
    }

    @Test
    void orderAndHandoffExecuteOnlyAfterConfirmationAndReplaySafely() {
        when(commerce.createOrders(checkoutId, "agent-order-test-0001"))
                .thenReturn(new OrderCreation(checkoutId, "AGENT-TEST-" + checkoutId, List.of()));
        when(customerService.createConversation(any())).thenReturn(new ConversationView(
                991234L, 920001L, 900020L, "Aurora Digital", "PRODUCT", 910000L,
                "AGENT", "QUEUED", 50, "handoff", "invoice", LocalDateTime.now(),
                null, null, LocalDateTime.now()));

        var orderPending = checkout.prepareOrder(
                700001L, 900020L, "checkout-" + checkoutId, "agent-order-test-0001");
        var handoffPending = human.prepareHandoff(700001L, 900020L,
                new com.macro.mall.agent.domain.port.HumanServicePort.HandoffRequest(
                        "PRODUCT", 910000L, "Need invoice support"),
                "agent-handoff-test-0001");

        verify(commerce, never()).createOrders(anyLong(), anyString());
        verify(customerService, never()).createConversation(any());

        var orderResult = actions.confirm(orderPending.pendingActionId());
        var orderReplay = actions.confirm(orderPending.pendingActionId());
        var handoffResult = actions.confirm(handoffPending.pendingActionId());

        verify(commerce).createOrders(checkoutId, "agent-order-test-0001");
        verify(customerService).createConversation(any());
        assertThat(orderResult.status()).isEqualTo("EXECUTED");
        assertThat(orderReplay.replayed()).isTrue();
        assertThat(handoffResult.resultType()).isEqualTo("CUSTOMER_SERVICE_CONVERSATION");
        assertThat(handoffResult.resultId()).isEqualTo(991234L);
    }

    @Test
    void ownedOrderQueryProjectsDatabaseProductImages() {
        var result = orders.findOwned(900020L, "ALL", 20);

        assertThat(result).isNotEmpty();
        assertThat(result).flatExtracting(
                com.macro.mall.agent.domain.port.OrderQueryPort.OrderSummary::items)
                .extracting(com.macro.mall.agent.domain.port.OrderQueryPort.OrderItem::productPic)
                .allSatisfy(image -> assertThat(image).startsWith("/local/products/"));
        assertThat(result).allSatisfy(order ->
                assertThat(order.payableAmount()).isGreaterThanOrEqualTo(BigDecimal.ZERO));
    }

    private static String setting(String name, String defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
