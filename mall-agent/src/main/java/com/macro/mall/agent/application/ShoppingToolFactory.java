package com.macro.mall.agent.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.domain.model.CommerceModels.CartActionPayload;
import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.CheckoutPort;
import com.macro.mall.agent.domain.port.CurrentTimePort;
import com.macro.mall.agent.domain.port.HumanServicePort;
import com.macro.mall.agent.domain.port.OrderQueryPort;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.agent.domain.port.PromotionPort;
import jakarta.validation.Validator;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;

@Component
public class ShoppingToolFactory {

    private final ProductCatalogPort catalog;
    private final PromotionPort promotions;
    private final MemberPreferencePort preferences;
    private final PendingActionService pendingActions;
    private final CheckoutPort checkout;
    private final OrderQueryPort orders;
    private final HumanServicePort humanService;
    private final CurrentTimePort currentTime;
    private final boolean extendedTools;
    private final Validator validator;
    private final ObjectMapper strictJson;

    public ShoppingToolFactory(ProductCatalogPort catalog, PromotionPort promotions,
                               MemberPreferencePort preferences, PendingActionService pendingActions,
                               Validator validator, ObjectMapper objectMapper) {
        this(catalog, promotions, preferences, pendingActions, null, null, null, null,
                validator, objectMapper, false);
    }

    @Autowired
    public ShoppingToolFactory(ProductCatalogPort catalog, PromotionPort promotions,
                               MemberPreferencePort preferences, PendingActionService pendingActions,
                               CheckoutPort checkout, OrderQueryPort orders,
                               HumanServicePort humanService, CurrentTimePort currentTime, Validator validator,
                               ObjectMapper objectMapper) {
        this(catalog, promotions, preferences, pendingActions, checkout, orders, humanService, currentTime,
                validator, objectMapper, true);
    }

    public ShoppingToolFactory(ProductCatalogPort catalog, PromotionPort promotions,
                               MemberPreferencePort preferences, PendingActionService pendingActions,
                               CheckoutPort checkout, OrderQueryPort orders,
                               HumanServicePort humanService, Validator validator,
                               ObjectMapper objectMapper) {
        this(catalog, promotions, preferences, pendingActions, checkout, orders, humanService, null,
                validator, objectMapper, true);
    }

    private ShoppingToolFactory(ProductCatalogPort catalog, PromotionPort promotions,
                                MemberPreferencePort preferences, PendingActionService pendingActions,
                                CheckoutPort checkout, OrderQueryPort orders,
                                HumanServicePort humanService, CurrentTimePort currentTime, Validator validator,
                                ObjectMapper objectMapper, boolean extendedTools) {
        this.catalog = catalog;
        this.promotions = promotions;
        this.preferences = preferences;
        this.pendingActions = pendingActions;
        this.checkout = checkout;
        this.orders = orders;
        this.humanService = humanService;
        this.currentTime = currentTime;
        this.extendedTools = extendedTools;
        this.validator = validator;
        this.strictJson = objectMapper.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    public ToolCallback[] create(AgentExecutionContext context) {
        ShoppingTools tools = new ShoppingTools(context, catalog, promotions, preferences,
                pendingActions, checkout, orders, humanService, currentTime);
        Map<String, Class<?>> inputs = new java.util.LinkedHashMap<>();
        inputs.put("searchProducts", SearchProductsInput.class);
        inputs.put("getProductDetails", ProductIdsInput.class);
        inputs.put("compareProducts", CompareProductsInput.class);
        inputs.put("calculateBestPromotion", PromotionInput.class);
        inputs.put("getMemberPreferences", EmptyInput.class);
        inputs.put("prepareAddToCart", PrepareCartInput.class);
        if (currentTime != null) {
            inputs.put("getCurrentTime", CurrentTimeInput.class);
        }
        if (extendedTools) {
            inputs.put("queryCart", EmptyInput.class);
            inputs.put("prepareCheckout", PrepareCheckoutInput.class);
            inputs.put("queryOrders", QueryOrdersInput.class);
            inputs.put("prepareOrder", PrepareOrderInput.class);
            inputs.put("requestHumanService", HumanServiceInput.class);
        }
        return Arrays.stream(ToolCallbacks.from(tools))
                .filter(callback -> inputs.containsKey(callback.getToolDefinition().name()))
                .map(callback -> new ValidatingToolCallback(callback,
                        inputs.get(callback.getToolDefinition().name()), validator, strictJson))
                .toArray(ToolCallback[]::new);
    }

    private static final class ShoppingTools {

        private final AgentExecutionContext context;
        private final ProductCatalogPort catalog;
        private final PromotionPort promotions;
        private final MemberPreferencePort preferences;
        private final PendingActionService pendingActions;
        private final CheckoutPort checkout;
        private final OrderQueryPort orders;
        private final HumanServicePort humanService;
        private final CurrentTimePort currentTime;

        private ShoppingTools(AgentExecutionContext context, ProductCatalogPort catalog,
                              PromotionPort promotions, MemberPreferencePort preferences,
                              PendingActionService pendingActions, CheckoutPort checkout,
                              OrderQueryPort orders, HumanServicePort humanService, CurrentTimePort currentTime) {
            this.context = context;
            this.catalog = catalog;
            this.promotions = promotions;
            this.preferences = preferences;
            this.pendingActions = pendingActions;
            this.checkout = checkout;
            this.orders = orders;
            this.humanService = humanService;
            this.currentTime = currentTime;
        }

        @Tool(description = "Search listed products with validated constraints. Page is zero-based; start at page 0")
        SearchProductsResult searchProducts(@Size(max = 200) String keyword,
                                            @Positive Long brandId,
                                            @Positive Long categoryId,
                                            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2)
                                            BigDecimal minPrice,
                                            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2)
                                            BigDecimal maxPrice,
                                            ProductSort sort,
                                            @Min(0) @Max(10_000) int page,
                                            @Min(1) @Max(20) int pageSize) {
            ProductSort safeSort = sort == null ? ProductSort.RELEVANCE : sort;
            ProductSearchCriteria criteria = new ProductSearchCriteria(keyword, brandId, categoryId,
                    minPrice, maxPrice, safeSort, page, pageSize);
            return new SearchProductsResult(List.copyOf(catalog.search(criteria)));
        }

        @Tool(description = "Read verified details for one to eight listed products")
        ProductDetailsResult getProductDetails(
                @NotNull @Size(min = 1, max = 8)
                List<@NotNull @Positive Long> productIds) {
            return new ProductDetailsResult(List.copyOf(catalog.details(productIds)));
        }

        @Tool(description = "Compare two to four products using only verified catalog fields")
        ComparisonResult compareProducts(
                @NotNull @Size(min = 2, max = 4)
                List<@NotNull @Positive Long> productIds,
                @Size(max = 10) List<@Size(min = 1, max = 64) String> dimensions) {
            List<ProductDetails> details = List.copyOf(catalog.details(productIds));
            Set<Long> found = new LinkedHashSet<>();
            details.forEach(detail -> found.add(detail.productId()));
            List<Long> missing = productIds.stream().filter(id -> !found.contains(id)).toList();
            Instant observedAt = details.stream().map(ProductDetails::observedAt)
                    .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(Instant.EPOCH);
            return new ComparisonResult(details,
                    dimensions == null ? List.of() : List.copyOf(dimensions), missing, observedAt);
        }

        @Tool(description = "Calculate promotions with the commerce rules engine")
        PromotionQuote calculateBestPromotion(@Positive long productId, @Positive long skuId,
                                              @Min(1) @Max(5) int quantity) {
            return promotions.quote(context.memberId(),
                    List.of(new CartCandidate(productId, skuId, quantity)));
        }

        @Tool(description = "Read the authenticated member's consented shopping preferences")
        MemberPreferences getMemberPreferences() {
            return preferences.findAuthorizedPreferences(context.memberId());
        }

        @Tool(description = "Prepare an add-to-cart action requiring explicit user confirmation")
        PendingActionView prepareAddToCart(@Positive long productId, @Positive long skuId,
                                           @Min(1) @Max(5) int quantity) {
            CartActionPayload payload = new CartActionPayload(productId, skuId, quantity);
            String idempotencyKey = "agent-%d-%d-%d-%d".formatted(
                    context.messageId(), productId, skuId, quantity);
            context.requireSideEffectAllowed();
            PendingAction action = pendingActions.prepare(context.conversationId(),
                    context.memberId(), payload, idempotencyKey);
            if (action.id() == null) {
                throw new IllegalStateException("Pending action id was not assigned");
            }
            return new PendingActionView(action.id(), productId, skuId, quantity,
                    action.status().name(), action.expiresAt(),
                    "Confirm this action in the dedicated confirmation panel");
        }

        @Tool(description = "Read the current server time in a valid IANA timezone; never infer time yourself")
        CurrentTimePort.CurrentTime getCurrentTime(@Size(max = 64) String zoneId) {
            return currentTime.now(zoneId);
        }

        @Tool(description = "Read the authenticated member's current shopping cart")
        CheckoutPort.CartSnapshot queryCart() {
            return checkout.queryCart(context.memberId());
        }

        @Tool(description = "Prepare a read-only checkout preview for selected cart items and address")
        CheckoutPort.CheckoutPreview prepareCheckout(
                @NotNull @Size(min = 1, max = 100) List<@NotNull @Positive Long> cartItemIds,
                @Positive long addressId,
                @Positive Long couponId,
                @NotNull @Pattern(regexp = "SANDBOX|ALIPAY|WECHAT") String paymentMethod) {
            return checkout.preview(context.memberId(), new CheckoutPort.PreviewRequest(
                    List.copyOf(cartItemIds), addressId, couponId, paymentMethod));
        }

        @Tool(description = "Read up to fifty orders owned by the authenticated member")
        OrderQueryResult queryOrders(
                @NotNull @Pattern(regexp = "ALL|PENDING_PAYMENT|PAID|SHIPPED|COMPLETED|CANCELLED|AFTER_SALE")
                String status,
                @Min(1) @Max(50) int limit) {
            return new OrderQueryResult(List.copyOf(
                    orders.findOwned(context.memberId(), status, limit)));
        }

        @Tool(description = "Prepare order creation from a checkout preview; explicit confirmation is required")
        CheckoutPort.PendingWrite prepareOrder(
                @NotNull @Size(min = 8, max = 100) String previewToken) {
            context.requireSideEffectAllowed();
            return checkout.prepareOrder(context.conversationId(), context.memberId(), previewToken,
                    "agent-order-%d-%s".formatted(context.messageId(), previewToken));
        }

        @Tool(description = "Prepare a handoff to the responsible shop's human service team; explicit confirmation is required")
        CheckoutPort.PendingWrite requestHumanService(
                @NotNull @Pattern(regexp = "SHOP|PRODUCT|ORDER|AFTER_SALE") String sourceType,
                @Positive long sourceId,
                @NotNull @Size(min = 3, max = 500) String reason) {
            context.requireSideEffectAllowed();
            HumanServicePort.HandoffRequest request =
                    new HumanServicePort.HandoffRequest(sourceType, sourceId, reason);
            String key = "agent-handoff-%d-%s-%d".formatted(
                    context.messageId(), sourceType, sourceId);
            return humanService.prepareHandoff(
                    context.conversationId(), context.memberId(), request, key);
        }
    }

    public record SearchProductsInput(
            @Size(max = 200) String keyword,
            @Positive Long brandId,
            @Positive Long categoryId,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal minPrice,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal maxPrice,
            ProductSort sort,
            @Min(0) @Max(10_000) int page,
            @Min(1) @Max(20) int pageSize) {

        public SearchProductsInput {
            if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
                throw new IllegalArgumentException("price validation failed");
            }
        }
    }

    public record ProductIdsInput(
            @NotNull @Size(min = 1, max = 8) List<@NotNull @Positive Long> productIds) {
    }

    public record CompareProductsInput(
            @NotNull @Size(min = 2, max = 4) List<@NotNull @Positive Long> productIds,
            @Size(max = 10) List<@Size(min = 1, max = 64) String> dimensions) {
    }

    public record PromotionInput(@Positive long productId, @Positive long skuId,
                                 @Min(1) @Max(5) int quantity) {
    }

    public record PrepareCartInput(@Positive long productId, @Positive long skuId,
                                   @Min(1) @Max(5) int quantity) {
    }

    public record CurrentTimeInput(@Size(max = 64) String zoneId) {
    }

    public record PrepareCheckoutInput(
            @NotNull @Size(min = 1, max = 100) List<@NotNull @Positive Long> cartItemIds,
            @Positive long addressId,
            @Positive Long couponId,
            @NotNull @Pattern(regexp = "SANDBOX|ALIPAY|WECHAT") String paymentMethod) {
    }

    public record QueryOrdersInput(
            @NotNull @Pattern(regexp = "ALL|PENDING_PAYMENT|PAID|SHIPPED|COMPLETED|CANCELLED|AFTER_SALE")
            String status,
            @Min(1) @Max(50) int limit) {
    }

    public record PrepareOrderInput(
            @NotNull @Size(min = 8, max = 100) String previewToken) {
    }

    public record HumanServiceInput(
            @NotNull @Pattern(regexp = "SHOP|PRODUCT|ORDER|AFTER_SALE") String sourceType,
            @Positive long sourceId,
            @NotNull @Size(min = 3, max = 500) String reason) {
    }

    public record EmptyInput() {
    }

    public record SearchProductsResult(List<ProductSummary> products) {
    }

    public record ProductDetailsResult(List<ProductDetails> products) {
    }

    public record ComparisonResult(List<ProductDetails> products, List<String> dimensions,
                                   List<Long> missingProductIds, Instant observedAt) {
    }

    public record PendingActionView(long pendingActionId, long productId, long skuId, int quantity,
                                    String status, Instant expiresAt, String confirmationMessage) {
    }

    public record OrderQueryResult(List<OrderQueryPort.OrderSummary> orders) {
    }

    private static final class ValidatingToolCallback implements ToolCallback {

        private final ToolCallback delegate;
        private final Class<?> inputType;
        private final Validator validator;
        private final ObjectMapper json;

        private ValidatingToolCallback(ToolCallback delegate, Class<?> inputType,
                                       Validator validator, ObjectMapper json) {
            this.delegate = delegate;
            this.inputType = inputType;
            this.validator = validator;
            this.json = json;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public org.springframework.ai.tool.metadata.ToolMetadata getToolMetadata() {
            return delegate.getToolMetadata();
        }

        @Override
        public String call(String toolInput) {
            Object input;
            String normalizedToolInput;
            try {
                JsonNode root = json.readTree(toolInput);
                if (root == null || !root.isObject()) {
                    throw new IllegalArgumentException("tool input validation failed");
                }
                normalizeOptionalSearchFilters(root);
                input = json.treeToValue(root, inputType);
                normalizedToolInput = json.writeValueAsString(root);
            } catch (JsonProcessingException | IllegalArgumentException failure) {
                throw new IllegalArgumentException("tool input validation failed");
            }
            if (!validator.validate(input).isEmpty()) {
                throw new IllegalArgumentException("tool input validation failed");
            }
            return delegate.call(normalizedToolInput);
        }

        private void normalizeOptionalSearchFilters(JsonNode root) {
            if (!"searchProducts".equals(delegate.getToolDefinition().name())) {
                return;
            }
            for (String field : List.of("brandId", "categoryId")) {
                JsonNode value = root.get(field);
                if (value != null && value.isNumber() && value.decimalValue().signum() == 0) {
                    ((com.fasterxml.jackson.databind.node.ObjectNode) root).remove(field);
                }
            }
        }
    }
}
