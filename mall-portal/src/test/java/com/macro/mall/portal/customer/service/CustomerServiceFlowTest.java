package com.macro.mall.portal.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.customer.service.CustomerServiceModels.ConversationRequest;
import com.macro.mall.portal.customer.service.CustomerServiceModels.MessageRequest;
import com.macro.mall.portal.customer.service.CustomerServiceModels.TransferRequest;
import com.macro.mall.portal.merchant.MerchantAuthorization;
import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.security.util.JwtTokenUtil;
import java.security.Principal;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

class CustomerServiceFlowTest {

    private static DataSource dataSource;

    private AtomicLong currentMember;
    private CustomerServiceRouter router;
    private CustomerServiceService service;

    @BeforeAll
    static void migrateEnterpriseSchema() {
        String url = setting("DB_URL", "jdbc:mysql://127.0.0.1:3307/mall_enterprise?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true");
        String username = setting("DB_USERNAME", "mall_app");
        String password = setting("DB_PASSWORD", null);
        dataSource = new DriverManagerDataSource(url, username, password);
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/enterprise")
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }

    @BeforeEach
    void setUp() {
        currentMember = new AtomicLong(900020L);
        UmsMemberService members = mock(UmsMemberService.class);
        when(members.getCurrentMember()).thenAnswer(invocation -> member(currentMember.get()));
        MerchantAuthorization authorization = new MerchantAuthorization(members, dataSource);
        router = new CustomerServiceRouter(dataSource);
        service = new CustomerServiceService(dataSource, members, authorization, router);
    }

    @Test
    void routesProductAndOrderQuestionsToOwningShop() {
        assertThat(router.route(new CustomerServiceRouter.ProductQuestion(910000L))).isEqualTo(920001L);
        assertThat(router.route(new CustomerServiceRouter.OrderQuestion(970002L))).isEqualTo(920002L);
    }

    @Test
    void deniesCrossShopAcceptanceAndSupportsSameShopTransferAndHistory() {
        var conversation = service.createConversation(new ConversationRequest(
                "PRODUCT", 910000L, "AGENT", "Enterprise laptop purchase",
                "Buyer needs invoice and bulk pricing.", "Please connect me to the shop."));
        assertThat(conversation.shopId()).isEqualTo(920001L);
        assertThat(conversation.status()).isEqualTo("QUEUED");

        currentMember.set(900013L);
        assertThatThrownBy(() -> service.accept(conversation.id()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("SHOP_ACCESS_DENIED");

        currentMember.set(900011L);
        var accepted = service.accept(conversation.id());
        assertThat(accepted.status()).isEqualTo("ACTIVE");
        service.sendMessage(conversation.id(), new MessageRequest(
                "TEXT", "We can provide a company invoice and a volume quotation.", null,
                "flow-test-staff-" + conversation.id()));

        var transferred = service.transfer(conversation.id(), new TransferRequest(940012L, "After-sales specialist"));
        assertThat(transferred.status()).isEqualTo("ASSIGNED");

        currentMember.set(900012L);
        assertThat(service.accept(conversation.id()).status()).isEqualTo("ACTIVE");
        assertThat(service.close(conversation.id(), "Resolved in test").status()).isEqualTo("CLOSED");

        currentMember.set(900020L);
        assertThat(service.messages(conversation.id()))
                .extracting(CustomerServiceModels.MessageView::content)
                .contains("Please connect me to the shop.", "We can provide a company invoice and a volume quotation.");
    }

    @Test
    void restrictsWebSocketSubscriptionsByConversationAndShopMembership() {
        CustomerServiceWebSocketConfiguration sockets = new CustomerServiceWebSocketConfiguration(
                mock(JwtTokenUtil.class), mock(UmsMemberService.class), dataSource);

        sockets.authorizeSubscription(principal("enterprise_buyer"), "/topic/customer-service/conversations/990001");
        sockets.authorizeSubscription(principal("aurora_cs_1"), "/topic/customer-service/conversations/990001");
        sockets.authorizeSubscription(principal("aurora_cs_1"), "/topic/customer-service/shops/920001");

        assertThatThrownBy(() -> sockets.authorizeSubscription(
                principal("home_cs_1"), "/topic/customer-service/conversations/990001"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUBSCRIPTION_DENIED");
        assertThatThrownBy(() -> sockets.authorizeSubscription(
                principal("aurora_cs_1"), "/topic/customer-service/shops/920002"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUBSCRIPTION_DENIED");
    }

    private static UmsMember member(long memberId) {
        UmsMember member = new UmsMember();
        member.setId(memberId);
        member.setStatus(1);
        return member;
    }

    private static Principal principal(String username) {
        return () -> username;
    }

    private static String setting(String name, String defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
