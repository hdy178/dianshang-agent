package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.model.ProductModels.SkuDetails;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.CheckoutPort;
import com.macro.mall.agent.domain.port.CurrentTimePort;
import com.macro.mall.agent.domain.port.HumanServicePort;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.OrderQueryPort;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.agent.domain.port.PromotionPort;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.tool.ToolCallback;

class ShoppingToolFactoryTest {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final ProductCatalogPort catalog = org.mockito.Mockito.mock(ProductCatalogPort.class);
    private final PromotionPort promotions = org.mockito.Mockito.mock(PromotionPort.class);
    private final MemberPreferencePort preferences = org.mockito.Mockito.mock(MemberPreferencePort.class);
    private final PendingActionService pendingActions = org.mockito.Mockito.mock(PendingActionService.class);
    private final CartPort cart = org.mockito.Mockito.mock(CartPort.class);
    private final CheckoutPort checkout = org.mockito.Mockito.mock(CheckoutPort.class);
    private final OrderQueryPort orders = org.mockito.Mockito.mock(OrderQueryPort.class);
    private final HumanServicePort humanService = org.mockito.Mockito.mock(HumanServicePort.class);
    private final CurrentTimePort currentTime = org.mockito.Mockito.mock(CurrentTimePort.class);
    private Validator validator;
    private ShoppingToolFactory factory;

    @BeforeEach
    void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
        factory = new ShoppingToolFactory(catalog, promotions, preferences, pendingActions,
                checkout, orders, humanService, currentTime, validator, json);
    }

    @Test
    void createsAllRequestScopedToolsWithoutIdentityFields() {
        ToolCallback[] callbacks = factory.create(new AgentExecutionContext(42L, 7L, 8L, "trace-1"));

        assertThat(callbacks).extracting(callback -> callback.getToolDefinition().name())
                .containsExactlyInAnyOrder("searchProducts", "getProductDetails", "compareProducts",
                        "calculateBestPromotion", "getMemberPreferences", "prepareAddToCart",
                        "getCurrentTime", "queryCart", "prepareCheckout", "queryOrders", "prepareOrder",
                        "requestHumanService");
        assertThat(callbacks).allSatisfy(callback -> {
            String schema = callback.getToolDefinition().inputSchema();
            assertThat(schema).doesNotContainIgnoringCase("memberId")
                    .doesNotContainIgnoringCase("member_id")
                    .doesNotContainIgnoringCase("userId");
        });
    }

    @Test
    void searchProductsUsesValidatedCriteriaAndCapsPageSize() throws Exception {
        when(catalog.search(any())).thenReturn(List.of(
                new ProductSummary(10L, "Phone", "Flagship", new BigDecimal("999.00"),
                        "https://img.example/10", true)));

        JsonNode result = call("searchProducts", """
                {"keyword":"phone","brandId":2,"categoryId":3,"minPrice":100,
                 "maxPrice":1200,"sort":"PRICE_ASC","page":0,"pageSize":20}
                """);

        ArgumentCaptor<ProductSearchCriteria> criteria = ArgumentCaptor.forClass(ProductSearchCriteria.class);
        verify(catalog).search(criteria.capture());
        assertThat(criteria.getValue().size()).isEqualTo(20);
        assertThat(result.path("products").get(0).path("productId").asLong()).isEqualTo(10L);
        assertThatThrownBy(() -> call("searchProducts", """
                {"keyword":"phone","sort":"RELEVANCE","page":0,"pageSize":21}
                """)).hasMessageContaining("validation");
    }

    @Test
    void searchProductsTreatsZeroOptionalFilterIdsAsUnspecified() throws Exception {
        when(catalog.search(any())).thenReturn(List.of());

        call("searchProducts", """
                {"keyword":"laptop","brandId":0,"categoryId":0,"minPrice":0,
                 "maxPrice":3000,"sort":"RELEVANCE","page":1,"pageSize":10}
                """);

        ArgumentCaptor<ProductSearchCriteria> criteria = ArgumentCaptor.forClass(ProductSearchCriteria.class);
        verify(catalog).search(criteria.capture());
        assertThat(criteria.getValue().brandId()).isNull();
        assertThat(criteria.getValue().categoryId()).isNull();
    }

    @Test
    void getProductDetailsSupportsOneToEightPositiveIds() throws Exception {
        when(catalog.details(List.of(10L, 11L))).thenReturn(List.of(details(10L), details(11L)));

        JsonNode result = call("getProductDetails", "{\"productIds\":[10,11]}");

        verify(catalog).details(List.of(10L, 11L));
        assertThat(result.path("products")).hasSize(2);
        assertThatThrownBy(() -> call("getProductDetails",
                "{\"productIds\":[1,2,3,4,5,6,7,8,9]}")).hasMessageContaining("validation");
        assertThatThrownBy(() -> call("getProductDetails", "{\"productIds\":[]}"))
                .hasMessageContaining("validation");
    }

    @Test
    void compareProductsBuildsComparisonOnlyFromCatalogDetails() throws Exception {
        when(catalog.details(List.of(10L, 11L))).thenReturn(List.of(details(10L), details(11L)));

        JsonNode result = call("compareProducts",
                "{\"productIds\":[10,11],\"dimensions\":[\"price\",\"memory\"]}");

        verify(catalog).details(List.of(10L, 11L));
        assertThat(result.path("products")).hasSize(2);
        assertThat(result.path("dimensions").get(0).asText()).isEqualTo("price");
        assertThatThrownBy(() -> call("compareProducts", "{\"productIds\":[10]}"))
                .hasMessageContaining("validation");
        assertThatThrownBy(() -> call("compareProducts", "{\"productIds\":[1,2,3,4,5]}"))
                .hasMessageContaining("validation");
    }

    @Test
    void calculatePromotionUsesAuthenticatedMemberCapturedByTurn() throws Exception {
        when(promotions.quote(anyLong(), any())).thenReturn(new PromotionQuote(
                new BigDecimal("1000"), new BigDecimal("880"), List.of("member-coupon"), NOW));

        JsonNode result = call("calculateBestPromotion",
                "{\"productId\":10,\"skuId\":101,\"quantity\":2}");

        verify(promotions).quote(org.mockito.ArgumentMatchers.eq(42L), any());
        assertThat(result.path("payableAmount").decimalValue()).isEqualByComparingTo("880");
        assertThatThrownBy(() -> call("calculateBestPromotion",
                "{\"productId\":10,\"skuId\":101,\"quantity\":6}"))
                .hasMessageContaining("validation");
    }

    @Test
    void memberPreferencesHaveNoModelControlledIdentityInput() throws Exception {
        when(preferences.findAuthorizedPreferences(42L)).thenReturn(new MemberPreferences(
                Set.of(2L), Set.of(3L), new BigDecimal("1500"), Map.of("memory", "16GB")));

        JsonNode result = call("getMemberPreferences", "{}");

        verify(preferences).findAuthorizedPreferences(42L);
        assertThat(result.path("brandIds").get(0).asLong()).isEqualTo(2L);
    }

    @Test
    void prepareAddToCartOnlyCreatesPendingActionAndNeverMutatesCart() throws Exception {
        CartActionPayload payload = new CartActionPayload(10L, 101L, 2);
        PendingAction saved = PendingAction.rehydrate(77L, 7L, 42L, payload, "hash",
                "agent-8-10-101-2", PendingActionStatus.PENDING, NOW.plusSeconds(600), null, 0L);
        when(pendingActions.prepare(anyLong(), anyLong(), any(), anyString())).thenReturn(saved);

        JsonNode result = call("prepareAddToCart",
                "{\"productId\":10,\"skuId\":101,\"quantity\":2}");

        verify(pendingActions).prepare(org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq(42L), org.mockito.ArgumentMatchers.eq(payload), anyString());
        verify(cart, never()).add(any());
        assertThat(result.path("pendingActionId").asLong()).isEqualTo(77L);
        assertThat(result.path("status").asText()).isEqualTo("PENDING");
        assertThatThrownBy(() -> call("prepareAddToCart",
                "{\"productId\":10,\"skuId\":101,\"quantity\":0}"))
                .hasMessageContaining("validation");
    }

    @Test
    void prepareAddToCartChecksExecutionGateImmediatelyBeforePersistence() {
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> call("prepareAddToCart",
                    "{\"productId\":10,\"skuId\":101,\"quantity\":2}"))
                    .hasMessageContaining("execution");
        } finally {
            Thread.interrupted();
        }

        verify(pendingActions, never()).prepare(anyLong(), anyLong(), any(), anyString());
    }

    @Test
    void currentTimeIsReadFromTheServerPort() throws Exception {
        when(currentTime.now("Asia/Shanghai")).thenReturn(new CurrentTimePort.CurrentTime(
                NOW, "Asia/Shanghai", "2026-08-08T18:00:00+08:00"));

        JsonNode result = call("getCurrentTime", "{\"zoneId\":\"Asia/Shanghai\"}");

        verify(currentTime).now("Asia/Shanghai");
        assertThat(result.path("localTime").asText()).isEqualTo("2026-08-08T18:00:00+08:00");
    }

    @Test
    void checkoutAndOrderQueriesAlwaysUseAuthenticatedMember() throws Exception {
        when(checkout.queryCart(42L)).thenReturn(
                new CheckoutPort.CartSnapshot(List.of(), BigDecimal.ZERO));
        when(checkout.preview(anyLong(), any())).thenReturn(new CheckoutPort.CheckoutPreview(
                "preview-1", 950001L, new BigDecimal("1999.00"), List.of(), NOW.plusSeconds(600)));
        when(orders.findOwned(42L, "ALL", 20)).thenReturn(List.of());

        call("queryCart", "{}");
        JsonNode preview = call("prepareCheckout", """
                {"cartItemIds":[1,2],"addressId":950001,"paymentMethod":"SANDBOX"}
                """);
        call("queryOrders", "{\"status\":\"ALL\",\"limit\":20}");

        verify(checkout).queryCart(42L);
        verify(checkout).preview(org.mockito.ArgumentMatchers.eq(42L), any());
        verify(orders).findOwned(42L, "ALL", 20);
        assertThat(preview.path("previewToken").asText()).isEqualTo("preview-1");
    }

    @Test
    void orderAndHumanWritesOnlyPrepareConfirmationActions() throws Exception {
        var orderPending = new CheckoutPort.PendingWrite(
                801L, "CREATE_ORDER", "PENDING", NOW.plusSeconds(600));
        var handoffPending = new CheckoutPort.PendingWrite(
                802L, "HUMAN_HANDOFF", "PENDING", NOW.plusSeconds(600));
        when(checkout.prepareOrder(7L, 42L, "preview-1", "agent-order-8-preview-1"))
                .thenReturn(orderPending);
        when(humanService.prepareHandoff(anyLong(), anyLong(), any(), anyString()))
                .thenReturn(handoffPending);

        JsonNode order = call("prepareOrder", "{\"previewToken\":\"preview-1\"}");
        JsonNode handoff = call("requestHumanService", """
                {"sourceType":"PRODUCT","sourceId":910000,"reason":"Need invoice support"}
                """);

        verify(checkout).prepareOrder(7L, 42L, "preview-1", "agent-order-8-preview-1");
        verify(humanService).prepareHandoff(
                org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(42L),
                any(), anyString());
        assertThat(order.path("pendingActionId").asLong()).isEqualTo(801L);
        assertThat(handoff.path("pendingActionId").asLong()).isEqualTo(802L);
    }

    @Test
    void checkoutToolsRejectModelControlledIdentityAndUnknownWriteFields() {
        assertThatThrownBy(() -> call("prepareCheckout", """
                {"memberId":99,"cartItemIds":[1],"addressId":950001,"paymentMethod":"SANDBOX"}
                """)).hasMessageContaining("validation");
        assertThatThrownBy(() -> call("prepareOrder", """
                {"previewToken":"preview-1","createImmediately":true}
                """)).hasMessageContaining("validation");
        verify(checkout, never()).prepareOrder(anyLong(), anyLong(), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"keyword\":\"ok\",\"page\":0,\"pageSize\":20,\"memberId\":99}",
            "{\"keyword\":\"ok\",\"page\":0,\"pageSize\":20,\"member_id\":99}",
            "{\"keyword\":\"ok\",\"page\":0,\"pageSize\":20,\"userId\":99}"
    })
    void rejectsUnknownIdentityFieldsEvenWhenModelSendsThem(String arguments) {
        assertThatThrownBy(() -> call("searchProducts", arguments))
                .hasMessageContaining("validation");
        verify(catalog, never()).search(any());
    }

    private JsonNode call(String name, String arguments) throws Exception {
        ToolCallback callback = Arrays.stream(factory.create(
                        new AgentExecutionContext(42L, 7L, 8L, "trace-1")))
                .filter(candidate -> candidate.getToolDefinition().name().equals(name))
                .findFirst()
                .orElseThrow();
        return json.readTree(callback.call(arguments));
    }

    private static ProductDetails details(long productId) {
        return new ProductDetails(productId, "Product " + productId, "verified",
                List.of(new SkuDetails(productId * 10, "SKU-" + productId, "16GB",
                        new BigDecimal("999"), 5)), Map.of("memory", "16GB"), NOW);
    }
}
