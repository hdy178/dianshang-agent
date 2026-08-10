package com.macro.mall.portal.merchant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberService;
import javax.sql.DataSource;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MerchantControllerTest {

    private static DataSource dataSource;

    private UmsMemberService memberService;
    private MockMvc mvc;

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
        memberService = mock(UmsMemberService.class);
        authenticateAs(900001L);
        MerchantAuthorization authorization = new MerchantAuthorization(memberService, dataSource);
        MerchantService service = new MerchantService(dataSource, authorization);
        mvc = MockMvcBuilders.standaloneSetup(new MerchantController(service)).build();
    }

    @Test
    void deniesOrdersFromAnotherShop() throws Exception {
        mvc.perform(get("/merchant/shops/{shopId}/orders", 920002L))
                .andExpect(status().isForbidden());
    }

    @Test
    void listsAuthenticatedOwnersOrdersAndProducts() throws Exception {
        mvc.perform(get("/merchant/shops/{shopId}/orders", 920001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].orderSn").value("ENT202608010001"));

        mvc.perform(get("/merchant/shops/{shopId}/products", 920001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].imageUrl").isNotEmpty())
                .andExpect(jsonPath("$.data[0].listingStatus").value("PUBLISHED"));
    }

    @Test
    void scopesPublicationAndIdempotentInventoryWritesToShop() throws Exception {
        mvc.perform(put("/merchant/shops/{shopId}/products/{productId}/publication", 920002L, 910000L)
                        .contentType("application/json")
                        .content("{\"listingStatus\":\"SUSPENDED\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(put("/merchant/shops/{shopId}/products/{productId}/publication", 920001L, 910000L)
                        .contentType("application/json")
                        .content("{\"listingStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.listingStatus").value("PUBLISHED"));

        String adjustment = "{\"quantityDelta\":3,\"reason\":\"cycle-count\",\"idempotencyKey\":\"merchant-controller-test-stock-1\"}";
        mvc.perform(put("/merchant/shops/{shopId}/inventory/{skuId}", 920001L, 911000L)
                        .contentType("application/json")
                        .content(adjustment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.idempotencyKey").value("merchant-controller-test-stock-1"));
        mvc.perform(put("/merchant/shops/{shopId}/inventory/{skuId}", 920001L, 911000L)
                        .contentType("application/json")
                        .content(adjustment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.idempotencyKey").value("merchant-controller-test-stock-1"));
    }

    @Test
    void createsApplicationsAndProductsAndReadsStaffAndStatements() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        mvc.perform(post("/merchant/applications")
                        .contentType("application/json")
                        .content("""
                                {"legalName":"Test Owner","companyName":"Test Merchant Co","registrationNo":"REG%s","contactPhone":"13990000001"}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"));

        mvc.perform(get("/merchant/shops/{shopId}/staff", 920001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
        mvc.perform(get("/merchant/shops/{shopId}/statements", 920001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].statementNo").value("STM-2026-08-001"));

        mvc.perform(post("/merchant/shops/{shopId}/products", 920001L)
                        .contentType("application/json")
                        .content("""
                                {
                                  "name":"Merchant API Test Product",
                                  "merchantSku":"API-%s",
                                  "imageUrl":"/local/products/1001.jpg",
                                  "subTitle":"Transactional product creation",
                                  "description":"Created by the merchant API integration test.",
                                  "price":1999.00,
                                  "originalPrice":2199.00,
                                  "stock":10,
                                  "lowStock":2,
                                  "brandId":900001,
                                  "categoryId":900001,
                                  "keywords":"merchant api test"
                                }
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.listingStatus").value("DRAFT"))
                .andExpect(jsonPath("$.data.stock").value(10))
                .andExpect(jsonPath("$.data.imageUrl").value("/local/products/1001.jpg"));
    }

    private void authenticateAs(long memberId) {
        UmsMember member = new UmsMember();
        member.setId(memberId);
        member.setStatus(1);
        when(memberService.getCurrentMember()).thenReturn(member);
    }

    private static String setting(String name, String defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
