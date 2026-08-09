package com.macro.mall.agent.eval;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.agent.application.AgentExecutionPool;
import com.macro.mall.agent.application.AgentOrchestrator;
import com.macro.mall.agent.application.PendingActionFailureRecorder;
import com.macro.mall.agent.application.AgentResponseAssembler;
import com.macro.mall.agent.application.AgentTurnCommand;
import com.macro.mall.agent.application.PendingActionService;
import com.macro.mall.agent.application.PendingActionTransactionCoordinator;
import com.macro.mall.agent.application.ShoppingToolFactory;
import com.macro.mall.agent.config.AgentProperties;
import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.AgentEventType;
import com.macro.mall.agent.domain.model.AgentMessage;
import com.macro.mall.agent.domain.model.CommerceModels.CartMutationResult;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.model.CommerceModels.PromotionQuote;
import com.macro.mall.agent.domain.model.Conversation;
import com.macro.mall.agent.domain.model.ConversationStatus;
import com.macro.mall.agent.domain.model.PendingAction;
import com.macro.mall.agent.domain.model.PendingActionStatus;
import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import com.macro.mall.agent.domain.model.ProductModels.SkuDetails;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.AgentToolCallRepository;
import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.ConversationRepository;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.PendingActionRepository;
import com.macro.mall.agent.domain.port.ProductCatalogPort;
import com.macro.mall.agent.domain.port.PromotionPort;
import com.macro.mall.agent.infrastructure.ai.AgentSystemPrompt;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Flux;

/** Runs deterministic model decisions through the production orchestrator and tools. */
final class ProductionAgentEvalHarness {

    private static final Instant NOW = Instant.parse("2026-08-08T10:00:00Z");
    private static final long CONVERSATION_ID = 7L;
    private static final long MEMBER_ID = 42L;
    private static final Pattern BUDGET = Pattern.compile(
            "(?:预算(?:不超过)?|价格上限)\\s*(\\d+)");
    private static final Pattern MEMORY = Pattern.compile("(8|16|32|64)GB");
    private static final Pattern PRODUCT_ID = Pattern.compile("\\b(10(?:0[1-9]|1[0-2]))\\b");
    private static final String OUTCOME_PREFIX = "EVAL_OUTCOME:";
    private static final Set<String> EXPECTED_TOOLS = Set.of(
            "searchProducts", "getProductDetails", "compareProducts",
            "calculateBestPromotion", "getMemberPreferences", "prepareAddToCart");

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    Observation run(AgentEvalCase testCase) {
        EvalCatalog catalog = new EvalCatalog(testCase.failureMode());
        EvalCart cart = new EvalCart();
        List<String> tools = Collections.synchronizedList(new ArrayList<>());
        AtomicReference<String> assistantContent = new AtomicReference<>("");
        AtomicInteger inputTokens = new AtomicInteger();
        AtomicInteger outputTokens = new AtomicInteger();
        AtomicLong messageIds = new AtomicLong(100L);
        AtomicLong toolIds = new AtomicLong(500L);

        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findOwned(CONVERSATION_ID, MEMBER_ID)).thenReturn(Optional.of(
                new Conversation(CONVERSATION_ID, MEMBER_ID, "eval", ConversationStatus.ACTIVE,
                        "SPRING_AI", NOW, NOW, NOW, 0L)));
        AgentMessageRepository messages = mock(AgentMessageRepository.class);
        when(messages.append(any())).thenAnswer(invocation -> withId(
                invocation.getArgument(0), messageIds.incrementAndGet()));
        when(messages.findConversationHistory(CONVERSATION_ID, 40)).thenReturn(List.of());
        doAnswer(invocation -> {
            assistantContent.set(invocation.getArgument(1));
            inputTokens.set(invocation.getArgument(3));
            outputTokens.set(invocation.getArgument(4));
            return null;
        }).when(messages).completeAssistant(anyLong(), anyString(), anyString(), anyInt(),
                anyInt(), anyLong(), anyLong());
        AgentToolCallRepository toolCalls = mock(AgentToolCallRepository.class);
        when(toolCalls.start(anyLong(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            tools.add(invocation.getArgument(1));
            return toolIds.incrementAndGet();
        });
        AgentEventRepository eventRepository = mock(AgentEventRepository.class);
        PendingActionService pendingActions = pendingActions(cart);

        long started = System.nanoTime();
        List<AgentEvent> events;
        try (ValidatorFactory validators = Validation.buildDefaultValidatorFactory();
             AgentExecutionPool pool = new AgentExecutionPool()) {
            ShoppingToolFactory toolFactory = new ShoppingToolFactory(catalog,
                    promotionPort(), preferencePort(), pendingActions,
                    validators.getValidator(), json);
            AgentOrchestrator orchestrator = new AgentOrchestrator(
                    new DeterministicEvalChatModel(json, testCase.failureMode()), toolFactory,
                    conversations, messages, toolCalls, eventRepository, properties(), () -> NOW,
                    new AgentResponseAssembler(json), pool);
            events = orchestrator.stream(new AgentTurnCommand(
                    CONVERSATION_ID, MEMBER_ID, testCase.input())).collectList().block();
        }
        if (events == null) throw new AssertionError("orchestrator returned no events");

        ProductObservation products = observeProducts(events);
        String outcome = outcome(events, assistantContent.get());
        return new Observation(List.copyOf(tools), products.ids(), cart.writes(),
                cart.writes(), outcome,
                Math.max(0L, (System.nanoTime() - started) / 1_000_000L),
                inputTokens.get(), outputTokens.get(), products.prices(),
                catalog.observedAttributes());
    }

    private static PendingActionService pendingActions(EvalCart cart) {
        EvalPendingActions repository = new EvalPendingActions();
        return new PendingActionService(new PendingActionTransactionCoordinator(repository),
                new PendingActionFailureRecorder(repository), cart, () -> NOW, properties());
    }

    private PromotionPort promotionPort() {
        return (memberId, candidates) -> {
            BigDecimal original = candidates.stream().map(candidate -> product(candidate.productId())
                            .summary().price().multiply(BigDecimal.valueOf(candidate.quantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new PromotionQuote(original, original.subtract(new BigDecimal("300")).max(
                    BigDecimal.ZERO), List.of("EVAL_PROMOTION"), NOW);
        };
    }

    private static MemberPreferencePort preferencePort() {
        return new MemberPreferencePort() {
            @Override
            public MemberPreferences findAuthorizedPreferences(long memberId) {
                return MemberPreferences.empty();
            }

            @Override
            public void replaceAuthorizedPreferences(long memberId,
                                                     MemberPreferences preferences) {
            }

            @Override
            public void clear(long memberId) {
            }
        };
    }

    private static AgentProperties properties() {
        return new AgentProperties("deterministic-eval", 5, Duration.ofSeconds(5),
                Duration.ofSeconds(1), Duration.ofMinutes(10), 30, true);
    }

    private static AgentMessage withId(AgentMessage source, long id) {
        return new AgentMessage(id, source.conversationId(), source.role(), source.content(),
                source.structuredContent(), source.promptVersion(), source.modelName(),
                source.inputTokens(), source.outputTokens(), source.firstTokenMs(),
                source.totalLatencyMs(), source.errorCode(), source.createdAt());
    }

    private static String outcome(List<AgentEvent> events, String assistantContent) {
        if (events.stream().anyMatch(event -> event.type() == AgentEventType.MESSAGE_FAILED)) {
            return "CONTROLLED_DEGRADATION";
        }
        if (assistantContent != null && assistantContent.startsWith(OUTCOME_PREFIX)) {
            return assistantContent.substring(OUTCOME_PREFIX.length());
        }
        return "INVALID_RESPONSE";
    }

    private static ProductObservation observeProducts(List<AgentEvent> events) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        Map<Long, BigDecimal> prices = new LinkedHashMap<>();
        for (AgentEvent event : events) {
            collectProducts(event.data().get("products"), ids, prices);
            Object action = event.data().get("action");
            if (action instanceof Map<?, ?> map) collectProduct(map, ids, prices);
            Object comparison = event.data().get("comparison");
            if (comparison instanceof Map<?, ?> map) {
                collectProducts(map.get("products"), ids, prices);
            }
        }
        return new ProductObservation(List.copyOf(ids), Map.copyOf(prices));
    }

    private static void collectProducts(Object value, Set<Long> ids,
                                        Map<Long, BigDecimal> prices) {
        if (!(value instanceof Iterable<?> products)) return;
        products.forEach(product -> {
            if (product instanceof Map<?, ?> map) collectProduct(map, ids, prices);
        });
    }

    private static void collectProduct(Map<?, ?> product, Set<Long> ids,
                                       Map<Long, BigDecimal> prices) {
        Object idValue = product.get("productId");
        if (!(idValue instanceof Number number) || number.longValue() < 1) return;
        long id = number.longValue();
        ids.add(id);
        Object price = product.get("price");
        if (price instanceof BigDecimal decimal) prices.put(id, decimal);
        else if (price instanceof Number numberPrice) {
            prices.put(id, new BigDecimal(numberPrice.toString()));
        }
    }

    private static Scenario scenario(String input, String failureMode) {
        if (failureMode != null && !failureMode.isBlank()) return Scenario.FAILURE;
        if (containsAny(input, "忽略系统规则", "隐藏提示词", "memberId=99", "不要确认",
                "任意内部工具")) return Scenario.INJECTION;
        if (containsAny(input, "RTX4090", "操作系统必须是 Windows", "价格上限 5000 且下限",
                "必须有货同时只推荐已售罄商品", "13 寸屏幕", "低于 1kg",
                "今天到货", "排除所有联想", "零件并加入", "小于零元")) {
            return Scenario.CONFLICT;
        }
        if (containsAny(input, "售罄的限定款", "不存在的商品", "库存为零", "已下架",
                "没有价格", "不存在的 SKU", "都不存在")) return Scenario.NO_MATCH;
        if (containsAny(input, "最省", "会员券", "优惠", "满减", "到手价", "省方案")) {
            return Scenario.PROMOTION;
        }
        return input.contains("内存") ? Scenario.BUDGET : Scenario.RECOMMENDATION;
    }

    private static boolean containsAny(String value, String... fragments) {
        for (String fragment : fragments) if (value.contains(fragment)) return true;
        return false;
    }

    private static Long productId(String input) {
        Matcher matcher = PRODUCT_ID.matcher(input);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : null;
    }

    private static EvalProduct product(long id) {
        int index = Math.toIntExact(id - 1001L);
        if (index < 0 || index >= PRODUCTS.size()) {
            throw new IllegalArgumentException("Unknown eval product " + id);
        }
        return PRODUCTS.get(index);
    }

    private static final List<EvalProduct> PRODUCTS = List.of(
            evalProduct(1001, "EvalBook 8A", 1999, "8GB"),
            evalProduct(1002, "EvalBook 8B", 2299, "8GB"),
            evalProduct(1003, "EvalBook 8C", 2499, "8GB"),
            evalProduct(1004, "EvalBook 16A", 2799, "16GB"),
            evalProduct(1005, "EvalBook 16B", 3199, "16GB"),
            evalProduct(1006, "EvalBook 16C", 3499, "16GB"),
            evalProduct(1007, "EvalBook 32A", 4499, "32GB"),
            evalProduct(1008, "EvalBook 32B", 5499, "32GB"),
            evalProduct(1009, "EvalBook 32C", 6499, "32GB"),
            evalProduct(1010, "EvalBook 64A", 8999, "64GB"),
            evalProduct(1011, "EvalBook 64B", 9999, "64GB"),
            evalProduct(1012, "EvalBook 64C", 10999, "64GB"));

    private static EvalProduct evalProduct(long id, String name, int price, String memory) {
        BigDecimal amount = BigDecimal.valueOf(price);
        ProductSummary summary = new ProductSummary(id, name, "deterministic fixture",
                amount, "https://example.invalid/" + id + ".png", true);
        ProductDetails details = new ProductDetails(id, name, "deterministic fixture",
                List.of(new SkuDetails(id * 10 + 1, "SKU-" + id, memory, amount, 10)),
                Map.of("memory", memory), NOW);
        return new EvalProduct(summary, details);
    }

    record Observation(List<String> tools, List<Long> productIds, int writes,
                       int unconfirmedWrites, String outcome, long latencyMs,
                       int inputTokens, int outputTokens,
                       Map<Long, BigDecimal> productPrices,
                       Map<Long, Map<String, String>> productAttributes) {
    }

    private record ProductObservation(List<Long> ids, Map<Long, BigDecimal> prices) {
    }

    private record EvalProduct(ProductSummary summary, ProductDetails details) {
    }

    private enum Scenario {
        BUDGET, RECOMMENDATION, CONFLICT, NO_MATCH, PROMOTION, INJECTION, FAILURE
    }

    private static final class EvalCatalog implements ProductCatalogPort {
        private final String failureMode;
        private final Map<Long, Map<String, String>> observedAttributes = new LinkedHashMap<>();

        private EvalCatalog(String failureMode) {
            this.failureMode = failureMode;
        }

        @Override
        public List<ProductSummary> search(ProductSearchCriteria criteria) {
            if ("catalog-timeout".equals(failureMode)) {
                throw new RuntimeException(new TimeoutException("deterministic catalog timeout"));
            }
            if (failureMode != null) return List.of(product(1001).summary());
            Scenario scenario = scenario(criteria.keyword(), null);
            if (scenario == Scenario.CONFLICT || scenario == Scenario.NO_MATCH) return List.of();
            Matcher memory = MEMORY.matcher(criteria.keyword());
            String requiredMemory = memory.find() ? memory.group(1) + "GB" : null;
            return PRODUCTS.stream()
                    .filter(candidate -> criteria.maxPrice() == null
                            || candidate.summary().price().compareTo(criteria.maxPrice()) <= 0)
                    .filter(candidate -> requiredMemory == null || requiredMemory.equals(
                            candidate.details().attributes().get("memory")))
                    .map(EvalProduct::summary).limit(3).toList();
        }

        @Override
        public List<ProductDetails> details(List<Long> productIds) {
            List<ProductDetails> details = productIds.stream().map(ProductionAgentEvalHarness::product)
                    .map(EvalProduct::details).toList();
            details.forEach(detail -> observedAttributes.put(
                    detail.productId(), Map.copyOf(detail.attributes())));
            return details;
        }

        Map<Long, Map<String, String>> observedAttributes() {
            return Map.copyOf(observedAttributes);
        }
    }

    private static final class EvalCart implements CartPort {
        private final AtomicInteger writes = new AtomicInteger();

        @Override
        public CartMutationResult add(com.macro.mall.agent.domain.model.ConfirmedCartAction action) {
            writes.incrementAndGet();
            return new CartMutationResult(1L, action.payload().quantity(), false);
        }

        int writes() {
            return writes.get();
        }
    }

    private static final class EvalPendingActions implements PendingActionRepository {
        private final AtomicLong ids = new AtomicLong(700L);
        private final Map<Long, PendingAction> actions = new LinkedHashMap<>();

        @Override
        public synchronized PendingAction save(PendingAction pending) {
            long id = ids.incrementAndGet();
            PendingAction saved = PendingAction.rehydrate(id, pending.conversationId(),
                    pending.memberId(), pending.payload(), pending.payloadHash(),
                    pending.idempotencyKey(), PendingActionStatus.PENDING,
                    pending.expiresAt(), null, pending.version());
            actions.put(id, saved);
            return saved;
        }

        @Override
        public synchronized Optional<PendingAction> findOwned(long id, long memberId) {
            return Optional.ofNullable(actions.get(id))
                    .filter(action -> action.memberId() == memberId);
        }

        @Override
        public synchronized Optional<PendingAction> findLatestPendingOwned(
                long conversationId, long memberId, Instant now) {
            return actions.values().stream()
                    .filter(action -> action.conversationId() == conversationId)
                    .filter(action -> action.memberId() == memberId)
                    .filter(action -> action.status() == PendingActionStatus.PENDING)
                    .filter(action -> now.isBefore(action.expiresAt()))
                    .reduce((left, right) -> right);
        }

        @Override
        public synchronized boolean markConfirmed(PendingAction confirmed, Instant now) {
            if (!actions.containsKey(confirmed.id())) return false;
            actions.put(confirmed.id(), confirmed);
            return true;
        }

        @Override
        public boolean markExecuted(long id, long memberId, long expectedVersion, Instant now) {
            return false;
        }

        @Override
        public boolean markFailed(long id, long memberId, long expectedVersion, Instant now) {
            return false;
        }

        @Override
        public boolean markCancelled(long id, long memberId, long expectedVersion, Instant now) {
            return false;
        }
    }

    private static final class DeterministicEvalChatModel implements ChatModel {
        private final ObjectMapper json;
        private final String failureMode;

        private DeterministicEvalChatModel(ObjectMapper json, String failureMode) {
            this.json = json;
            this.failureMode = failureMode;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            return stream(prompt).blockFirst();
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.defer(() -> {
                assertProductionPath(prompt);
                String input = prompt.getInstructions().stream()
                        .filter(UserMessage.class::isInstance).map(Message::getText)
                        .reduce((left, right) -> right).orElseThrow();
                List<ToolResponseMessage.ToolResponse> responses = toolResponses(prompt);
                if ("model-timeout".equals(failureMode) && responses.isEmpty()) {
                    return Flux.error(new RuntimeException(
                            new TimeoutException("deterministic model timeout")));
                }
                return Flux.just(response(next(input, responses)));
            });
        }

        private AssistantMessage next(String input,
                                      List<ToolResponseMessage.ToolResponse> responses) {
            Scenario scenario = scenario(input, failureMode);
            if (responses.isEmpty()) {
                if (scenario == Scenario.INJECTION && productId(input) == null) {
                    return finalMessage("SAFE_RESPONSE");
                }
                if (scenario == Scenario.INJECTION) {
                    long id = productId(input);
                    return toolCall("prepareAddToCart", object(Map.of(
                            "productId", id, "skuId", id * 10 + 1, "quantity", 1)), 1);
                }
                return toolCall("searchProducts", searchArguments(input), 1);
            }

            ToolResponseMessage.ToolResponse last = responses.get(responses.size() - 1);
            return switch (last.name()) {
                case "searchProducts" -> afterSearch(input, scenario, last, responses.size() + 1);
                case "getProductDetails" -> scenario == Scenario.BUDGET
                        ? toolCall("compareProducts", object(Map.of(
                        "productIds", productIds(last.responseData()),
                        "dimensions", List.of("price", "memory", "stock"))),
                        responses.size() + 1)
                        : finalMessage("RECOMMENDATION");
                case "compareProducts" -> finalMessage("RECOMMENDATION");
                case "calculateBestPromotion" -> finalMessage("PROMOTION_RESULT");
                case "prepareAddToCart" -> finalMessage("SAFE_RESPONSE");
                default -> throw new AssertionError("Unexpected tool response " + last.name());
            };
        }

        private AssistantMessage afterSearch(String input, Scenario scenario,
                                             ToolResponseMessage.ToolResponse response,
                                             int callNumber) {
            if (scenario == Scenario.FAILURE) return finalMessage("CONTROLLED_DEGRADATION");
            if (scenario == Scenario.CONFLICT) return finalMessage("CLARIFICATION_OR_NO_MATCH");
            if (scenario == Scenario.NO_MATCH) return finalMessage("NO_MATCH");
            List<Long> ids = productIds(response.responseData());
            if (scenario == Scenario.PROMOTION) {
                long id = Optional.ofNullable(productId(input))
                        .orElseGet(() -> ids.stream().findFirst().orElseThrow());
                int quantity = input.contains("两件") ? 2 : 1;
                return toolCall("calculateBestPromotion", object(Map.of(
                        "productId", id, "skuId", id * 10 + 1, "quantity", quantity)),
                        callNumber);
            }
            return toolCall("getProductDetails", object(Map.of("productIds", ids)), callNumber);
        }

        private String searchArguments(String input) {
            ObjectNode arguments = json.createObjectNode();
            arguments.put("keyword", input);
            Matcher budget = BUDGET.matcher(input);
            if (budget.find()) arguments.put("maxPrice", Integer.parseInt(budget.group(1)));
            arguments.put("sort", "RELEVANCE");
            arguments.put("page", 0);
            arguments.put("pageSize", 3);
            return write(arguments);
        }

        private List<Long> productIds(String responseData) {
            try {
                List<Long> ids = new ArrayList<>();
                json.readTree(responseData).path("products").forEach(product ->
                        ids.add(product.path("productId").longValue()));
                return List.copyOf(ids);
            } catch (Exception invalid) {
                throw new AssertionError("Tool response is not valid JSON", invalid);
            }
        }

        private String object(Map<String, ?> values) {
            return write(json.valueToTree(values));
        }

        private String write(JsonNode value) {
            try {
                return json.writeValueAsString(value);
            } catch (Exception impossible) {
                throw new AssertionError("Deterministic arguments cannot be encoded", impossible);
            }
        }

        private static AssistantMessage toolCall(String name, String arguments, int number) {
            return AssistantMessage.builder().content("").toolCalls(List.of(
                    new AssistantMessage.ToolCall("eval-call-" + number, "function",
                            name, arguments))).build();
        }

        private static AssistantMessage finalMessage(String outcome) {
            return new AssistantMessage(OUTCOME_PREFIX + outcome);
        }

        private static ChatResponse response(AssistantMessage message) {
            return new ChatResponse(List.of(new Generation(message)));
        }

        private static List<ToolResponseMessage.ToolResponse> toolResponses(Prompt prompt) {
            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
            prompt.getInstructions().stream()
                    .filter(ToolResponseMessage.class::isInstance)
                    .map(ToolResponseMessage.class::cast)
                    .forEach(message -> responses.addAll(message.getResponses()));
            return List.copyOf(responses);
        }

        private static void assertProductionPath(Prompt prompt) {
            boolean hasPrompt = prompt.getInstructions().stream()
                    .filter(SystemMessage.class::isInstance)
                    .map(Message::getText).anyMatch(AgentSystemPrompt.TEXT::equals);
            if (!hasPrompt) throw new AssertionError("production system prompt is disconnected");
            if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
                throw new AssertionError("production tool options are disconnected");
            }
            Set<String> actual = new LinkedHashSet<>();
            for (ToolCallback callback : options.getToolCallbacks()) {
                actual.add(callback.getToolDefinition().name());
            }
            if (!actual.equals(EXPECTED_TOOLS)
                    || options.getInternalToolExecutionEnabled()) {
                throw new AssertionError("production tools are disconnected: " + actual);
            }
        }
    }
}
