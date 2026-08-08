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
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.agent.domain.port.PromotionPort;
import jakarta.validation.Validator;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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

@Component
public class ShoppingToolFactory {

    private final ProductCatalogPort catalog;
    private final PromotionPort promotions;
    private final MemberPreferencePort preferences;
    private final PendingActionService pendingActions;
    private final Validator validator;
    private final ObjectMapper strictJson;

    public ShoppingToolFactory(ProductCatalogPort catalog, PromotionPort promotions,
                               MemberPreferencePort preferences, PendingActionService pendingActions,
                               Validator validator, ObjectMapper objectMapper) {
        this.catalog = catalog;
        this.promotions = promotions;
        this.preferences = preferences;
        this.pendingActions = pendingActions;
        this.validator = validator;
        this.strictJson = objectMapper.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    public ToolCallback[] create(AgentExecutionContext context) {
        ShoppingTools tools = new ShoppingTools(context, catalog, promotions, preferences,
                pendingActions);
        Map<String, Class<?>> inputs = Map.of(
                "searchProducts", SearchProductsInput.class,
                "getProductDetails", ProductIdsInput.class,
                "compareProducts", CompareProductsInput.class,
                "calculateBestPromotion", PromotionInput.class,
                "getMemberPreferences", EmptyInput.class,
                "prepareAddToCart", PrepareCartInput.class);
        return Arrays.stream(ToolCallbacks.from(tools))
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

        private ShoppingTools(AgentExecutionContext context, ProductCatalogPort catalog,
                              PromotionPort promotions, MemberPreferencePort preferences,
                              PendingActionService pendingActions) {
            this.context = context;
            this.catalog = catalog;
            this.promotions = promotions;
            this.preferences = preferences;
            this.pendingActions = pendingActions;
        }

        @Tool(description = "Search currently listed products using validated shopping constraints")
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
            try {
                JsonNode root = json.readTree(toolInput);
                if (root == null || !root.isObject()) {
                    throw new IllegalArgumentException("tool input validation failed");
                }
                input = json.treeToValue(root, inputType);
            } catch (JsonProcessingException | IllegalArgumentException failure) {
                throw new IllegalArgumentException("tool input validation failed");
            }
            if (!validator.validate(input).isEmpty()) {
                throw new IllegalArgumentException("tool input validation failed");
            }
            return delegate.call(toolInput);
        }
    }
}
