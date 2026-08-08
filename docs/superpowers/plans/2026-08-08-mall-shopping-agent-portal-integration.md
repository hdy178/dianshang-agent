# Mall Portal Agent Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Host `mall-agent` inside `mall-portal`, adapt existing catalog, promotion, member, and cart services, preserve JWT ownership, and provide a Docker-free `local` profile.

**Architecture:** `mall-portal` depends on `mall-agent` and implements its ports. Production adapters delegate to existing mall services; local adapters provide deterministic H2/in-memory behavior while the same Agent API and UI contract remain active. The security context is the only source of member identity.

**Tech Stack:** Spring Boot 3.5.14, Spring Security, MyBatis services already present in mall, H2 local profile, MockMvc/WebTestClient, Mockito.

## Global Constraints

- Do not make `mall-agent` depend on `mall-portal`.
- Reuse `PmsPortalProductService`, `OmsPromotionService`, `OmsCartItemService`, and `UmsMemberService`.
- Never accept `memberId` from the request body or an LLM tool argument.
- Production uses the existing JWT filter and `MemberDetails` principal.
- Local synthetic authentication exists only under the `local` profile and must display a local-mode marker.
- `OmsCartItemService.add(...)` runs only after a pending action has been confirmed.
- Preserve existing mall endpoints and behavior.
- The root POM sets `skipTests=true`; every Maven test command must pass `-DskipTests=false` explicitly.

---

### Task 1: Wire the Agent module and authenticated member port

**Files:**
- Modify: `mall-portal/pom.xml`
- Modify: `mall-portal/src/main/resources/application.yml`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalCurrentMemberAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/AgentPortalConfiguration.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalCurrentMemberAdapterTest.java`

**Interfaces:**
- Consumes: `CurrentMemberPort` from the backend plan and `UmsMemberService.getCurrentMember()`.
- Produces: one `CurrentMemberPort` bean used by every Agent controller.

- [ ] **Step 1: Write the failing identity test**

```java
@ExtendWith(MockitoExtension.class)
class PortalCurrentMemberAdapterTest {
    @Mock UmsMemberService members;

    @Test
    void readsMemberFromSecurityBackedService() {
        UmsMember member = new UmsMember();
        member.setId(42L);
        when(members.getCurrentMember()).thenReturn(member);

        assertThat(new PortalCurrentMemberAdapter(members).requireMemberId()).isEqualTo(42L);
    }

    @Test
    void rejectsMissingMember() {
        when(members.getCurrentMember()).thenReturn(null);
        assertThatThrownBy(() -> new PortalCurrentMemberAdapter(members).requireMemberId())
                .isInstanceOf(InsufficientAuthenticationException.class);
    }
}
```

- [ ] **Step 2: Verify the test fails**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalCurrentMemberAdapterTest test`

Expected: FAIL because the dependency and adapter are absent.

- [ ] **Step 3: Add the Maven dependency and adapter**

```xml
<dependency>
    <groupId>com.macro.mall</groupId>
    <artifactId>mall-agent</artifactId>
</dependency>
```

```java
@Component
@Profile("!local")
public class PortalCurrentMemberAdapter implements CurrentMemberPort {
    private final UmsMemberService members;

    public PortalCurrentMemberAdapter(UmsMemberService members) { this.members = members; }

    @Override
    public long requireMemberId() {
        UmsMember member = members.getCurrentMember();
        if (member == null || member.getId() == null) {
            throw new InsufficientAuthenticationException("Authenticated member required");
        }
        return member.getId();
    }
}
```

Import the module-owned defaults from the host application:

```yaml
spring:
  config:
    import: optional:classpath:application-agent.yml
```

- [ ] **Step 4: Run the focused test and application context smoke test**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalCurrentMemberAdapterTest,MallPortalApplicationTests test`

Expected: PASS without contacting Qwen because the test profile disables the real ChatModel.

- [ ] **Step 5: Commit**

```bash
git add mall-portal/pom.xml mall-portal/src/main/java/com/macro/mall/portal/agent mall-portal/src/test/java/com/macro/mall/portal/agent
git commit -m "feat(portal): host shopping agent module"
```

---

### Task 2: Adapt product catalog and promotion services

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalProductCatalogAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalPromotionAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalProductMapper.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalProductCatalogAdapterTest.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalPromotionAdapterTest.java`

**Interfaces:**
- Consumes: `PmsPortalProductService.search/detail` and `OmsPromotionService.calcCartPromotion`.
- Produces: `ProductCatalogPort` and `PromotionPort` production beans.

- [ ] **Step 1: Write the failing sort and price-filter test**

```java
@Test
void mapsAgentSortAndAppliesPriceBounds() {
    PmsProduct low = product(1L, "开发本 A", "4999");
    PmsProduct high = product(2L, "开发本 B", "8999");
    when(products.search("开发本", null, 7L, 0, 20, 3)).thenReturn(List.of(low, high));

    List<ProductSummary> result = adapter.search(new ProductSearchCriteria(
            "开发本", null, 7L, new BigDecimal("5000"), new BigDecimal("7000"),
            ProductSort.PRICE_ASC, 0, 20));

    assertThat(result).isEmpty();
    verify(products).search("开发本", null, 7L, 0, 20, 3);
}
```

- [ ] **Step 2: Write the failing promotion delegation test**

```java
@Test
void delegatesFinalPromotionMathToMallService() {
    when(promotions.calcCartPromotion(anyList())).thenReturn(List.of(promotionItem("6299")));

    PromotionQuote quote = adapter.quote(42L, List.of(new CartCandidate(10L, 11L, 1)));

    assertThat(quote.payableAmount()).isEqualByComparingTo("6299");
    verify(promotions).calcCartPromotion(argThat(items ->
            items.size() == 1 && items.getFirst().getMemberId().equals(42L)));
}
```

- [ ] **Step 3: Verify both tests fail**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalProductCatalogAdapterTest,PortalPromotionAdapterTest test`

Expected: FAIL because the adapters are missing.

- [ ] **Step 4: Implement the catalog adapter**

```java
@Component
@Profile("!local")
public class PortalProductCatalogAdapter implements ProductCatalogPort {
    private static final Map<ProductSort, Integer> SORTS = Map.of(
            ProductSort.RELEVANCE, 0, ProductSort.NEWEST, 1, ProductSort.SALES, 2,
            ProductSort.PRICE_ASC, 3, ProductSort.PRICE_DESC, 4);

    @Override
    public List<ProductSummary> search(ProductSearchCriteria criteria) {
        return products.search(criteria.keyword(), criteria.brandId(), criteria.categoryId(),
                        criteria.page(), criteria.size(), SORTS.get(criteria.sort())).stream()
                .filter(product -> withinPrice(product.getPrice(), criteria.minPrice(), criteria.maxPrice()))
                .map(PortalProductMapper::summary)
                .toList();
    }

    @Override
    public List<ProductDetails> details(List<Long> ids) {
        return ids.stream().distinct().limit(8)
                .map(products::detail)
                .filter(Objects::nonNull)
                .map(PortalProductMapper::details)
                .toList();
    }
}
```

- [ ] **Step 5: Implement promotion mapping without model-side arithmetic**

Build `OmsCartItem` candidates with the authenticated `memberId`, delegate to `calcCartPromotion`, and map mall's returned real price, promotion message and SKU information to `PromotionQuote`.

```java
List<OmsCartItem> items = candidates.stream().map(candidate -> {
    OmsCartItem item = new OmsCartItem();
    item.setMemberId(memberId);
    item.setProductId(candidate.productId());
    item.setProductSkuId(candidate.skuId());
    item.setQuantity(candidate.quantity());
    return item;
}).toList();
return PortalPromotionMapper.toQuote(promotions.calcCartPromotion(items));
```

- [ ] **Step 6: Run adapter tests**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalProductCatalogAdapterTest,PortalPromotionAdapterTest test`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add mall-portal/src/main/java/com/macro/mall/portal/agent mall-portal/src/test/java/com/macro/mall/portal/agent
git commit -m "feat(portal): adapt catalog and promotions"
```

---

### Task 3: Adapt member preferences and idempotent cart execution

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalMemberPreferenceAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/RedisPreferenceCacheAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalCartAdapter.java`
- Create: `mall-agent/src/main/resources/db/agent/V2__create_cart_execution_receipts.sql`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalCartAdapterTest.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalMemberPreferenceAdapterTest.java`

**Interfaces:**
- Consumes: `OmsCartItemService.add`, `UmsMemberService`, Agent JDBC storage.
- Produces: `CartPort`, `MemberPreferencePort`, and `PreferenceCachePort` production beans.

- [ ] **Step 1: Write the failing cart ownership test**

```java
@Test
void cartItemAlwaysUsesAuthenticatedMember() {
    CartActionPayload payload = new CartActionPayload(10L, 11L, 2);
    when(cartItems.add(any())).thenReturn(1);

    adapter.add(42L, payload, "idem-1");

    verify(cartItems).add(argThat(item ->
            item.getMemberId().equals(42L)
                    && item.getProductId().equals(10L)
                    && item.getProductSkuId().equals(11L)
                    && item.getQuantity() == 2));
}
```

- [ ] **Step 2: Write the failing replay test**

```java
@Test
void duplicateIdempotencyKeyDoesNotAddAgain() {
    adapter.add(42L, payload(), "idem-1");
    CartMutationResult replay = adapter.add(42L, payload(), "idem-1");

    assertThat(replay.replayed()).isTrue();
    verify(cartItems, times(1)).add(any());
}
```

- [ ] **Step 3: Verify tests fail**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalCartAdapterTest,PortalMemberPreferenceAdapterTest test`

Expected: FAIL because adapters and execution receipt storage are missing.

- [ ] **Step 4: Add the execution receipt table**

```sql
CREATE TABLE ai_cart_execution (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  idempotency_key VARCHAR(80) NOT NULL,
  payload_hash VARCHAR(64) NOT NULL,
  cart_item_id BIGINT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_cart_execution (member_id, idempotency_key)
);
```

- [ ] **Step 5: Implement cart execution in one transaction**

```java
@Transactional
@Override
public CartMutationResult add(long memberId, CartActionPayload payload, String idempotencyKey) {
    String payloadHash = PayloadHasher.sha256(payload);
    ReceiptClaim claim = receipts.reserveOrLock(memberId, idempotencyKey, payloadHash);
    claim.requirePayloadHash(payloadHash);
    if (!claim.owner()) {
        return receipts.awaitCompleted(claim.receiptId()).toReplayResult();
    }

    OmsCartItem item = mapper.toCartItem(memberId, payload);
    int affected = cartItems.add(item);
    if (affected != 1) throw AgentApplicationException.upstream("CART_ADD_FAILED");
    receipts.complete(claim.receiptId(), item.getId());
    return new CartMutationResult(item.getId(), payload.quantity(), false);
}
```

`reserveOrLock` must atomically insert the receipt for `(memberId, idempotencyKey,
payloadHash)` before any cart mutation. The unique key serializes contenders: the winner owns the
receipt and may call `cartItems.add`; a loser locks/reads that same receipt, rejects a mismatched
payload hash, and waits for its `cart_item_id` to be completed before returning a replay result.
Never call `cartItems.add` before receipt reservation, and never let a losing contender call it.

- [ ] **Step 6: Implement consent-scoped preference storage**

```java
@Repository
@Profile("!local")
public class PortalMemberPreferenceAdapter implements MemberPreferencePort {
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "brandIds", "categoryIds", "typicalBudget", "attributes");
    private final PreferenceCachePort preferenceCache;

    @Override
    public MemberPreferences findAuthorizedPreferences(long memberId) {
        Optional<MemberPreferences> cached = preferenceCache.get(memberId);
        if (cached.isPresent()) return cached.get();
        Map<String, String> values = jdbc.sql("""
                SELECT preference_key, value_json FROM ai_user_memory
                WHERE member_id = :memberId AND deleted_at IS NULL
                  AND (expires_at IS NULL OR expires_at > :now)
                """).param("memberId", memberId).param("now", clock.instant())
                .query((rs, row) -> Map.entry(rs.getString(1), rs.getString(2)))
                .list().stream()
                .filter(entry -> ALLOWED_KEYS.contains(entry.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        MemberPreferences result = codec.toPreferences(values);
        preferenceCache.put(memberId, result, Duration.ofMinutes(15));
        return result;
    }

    @Override
    @Transactional
    public void clear(long memberId) {
        jdbc.sql("UPDATE ai_user_memory SET deleted_at = :now WHERE member_id = :memberId AND deleted_at IS NULL")
                .param("now", clock.instant()).param("memberId", memberId).update();
        preferenceCache.evict(memberId);
    }
}
```

`replaceAuthorizedPreferences` rejects every key outside `ALLOWED_KEYS`, soft-deletes the current set, inserts the four allowed structured keys with consent version `v1`, and evicts the member cache. `RedisPreferenceCacheAdapter` stores only the structured `MemberPreferences` JSON at `agent:preference:{memberId}` with the supplied TTL; Redis connectivity failures are treated as cache misses and increment `agent.preference.cache.errors` without failing the request.

- [ ] **Step 7: Run adapter and transaction tests**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=PortalCartAdapterTest,PortalMemberPreferenceAdapterTest test`

Expected: PASS; cart service is called once for repeated and concurrent idempotency keys.

- [ ] **Step 8: Commit**

```bash
git add mall-agent/src/main/resources/db/agent mall-portal/src/main/java/com/macro/mall/portal/agent mall-portal/src/test
git commit -m "feat(portal): secure cart and preference adapters"
```

---

### Task 4: Add the Docker-free local profile

**Files:**
- Create: `mall-portal/src/main/resources/application-local.yml`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/local/LocalAgentPortsConfiguration.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/local/LocalMemberAuthenticationFilter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/local/LocalCatalogData.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/config/SpringTaskConfig.java`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/agent/local/LocalAgentProfileTest.java`

**Interfaces:**
- Produces: a self-contained local runtime with H2, in-memory Agent ports and an explicitly synthetic member principal.
- Consumes: the same `mall-agent` API/controller beans used in production.

- [ ] **Step 1: Write the failing local context test**

```java
@SpringBootTest(properties = {
        "spring.profiles.active=local,agent-mock",
        "mall.agent.mock-enabled=true"
})
class LocalAgentProfileTest {
    @Autowired ApplicationContext context;
    @Autowired LocalMemberAuthenticationFilter filter;
    @Autowired CurrentMemberPort currentMember;

    @Test
    void startsWithoutExternalInfrastructure() {
        assertThat(context.getBean(ProductCatalogPort.class))
                .isInstanceOf(LocalProductCatalogAdapter.class);
    }

    @Test
    void localFilterInstallsSyntheticMemberOnlyForTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/agent/conversations");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicLong observedMember = new AtomicLong();

        filter.doFilter(request, response,
                (req, res) -> observedMember.set(currentMember.requireMemberId()));

        assertThat(observedMember.get()).isEqualTo(1L);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
```

- [ ] **Step 2: Verify the local context fails**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=LocalAgentProfileTest test`

Expected: FAIL because local beans and H2 configuration do not exist.

- [ ] **Step 3: Configure H2 and disable external listeners**

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:mall_agent;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1
    username: sa
    password: ""
  rabbitmq:
    listener:
      simple:
        auto-startup: false
  data:
    mongodb:
      repositories:
        type: none
  ai:
    model:
      chat: none
mall:
  agent:
    mock-enabled: true
    model: qwen-plus
    max-tool-calls: 5
    turn-timeout: 45s
    tool-timeout: 3s
    pending-action-ttl: 10m
    conversation-retention-days: 90
```

Add `@Profile("!local")` to `SpringTaskConfig` so background order cancellation does not query local demo storage.

- [ ] **Step 4: Install an explicit local principal**

```java
@Component
@Profile("local")
@Order(SecurityProperties.DEFAULT_FILTER_ORDER - 10)
final class LocalMemberAuthenticationFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        UmsMember member = new UmsMember();
        member.setId(1L);
        member.setUsername("local-member");
        member.setStatus(1);
        MemberDetails principal = new MemberDetails(member);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, "N/A", principal.getAuthorities()));
        try { chain.doFilter(request, response); }
        finally { SecurityContextHolder.clearContext(); }
    }
}
```

Register the filter only under `local`; production must continue to use the existing JWT filter.

Provide the local identity port from the same trusted principal:

```java
@Bean
CurrentMemberPort localCurrentMemberPort() {
    return () -> {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof MemberDetails details)) {
            throw new InsufficientAuthenticationException("Local member required");
        }
        return details.getUmsMember().getId();
    };
}
```

`LocalAgentPortsConfiguration` also supplies a thread-safe `PreferenceCachePort` backed by `ConcurrentHashMap<Long, CacheEntry>`; `get` removes expired entries, `put` stores `clock.instant().plus(ttl)`, and `evict` removes the member key. This keeps the same cache contract without requiring Redis.

- [ ] **Step 5: Create deterministic local product, promotion and cart adapters**

Use this exact catalog so tests and screenshots remain stable:

```java
static final List<LocalProduct> PRODUCTS = List.of(
    product(1001, "ThinkBook 14+ 2026", "笔记本", 6899, "32G", "1T", 12),
    product(1002, "MateBook 14 Pro", "笔记本", 7199, "32G", "1T", 8),
    product(1003, "ROG 幻14 Air", "笔记本", 7499, "32G", "1T", 5),
    product(1004, "ThinkPad X1 Carbon", "笔记本", 9999, "32G", "1T", 3),
    product(2001, "Mall Phone Pro", "手机", 4299, "16G", "512G", 20),
    product(2002, "Mall Phone Air", "手机", 2999, "12G", "256G", 0),
    product(2003, "Mall Phone Max", "手机", 5299, "16G", "1T", 9),
    product(2004, "Mall Phone Mini", "手机", 2499, "8G", "256G", 14),
    product(3001, "Ergo Chair A", "办公椅", 1699, "mesh", "black", 18),
    product(3002, "Ergo Chair Pro", "办公椅", 2699, "mesh", "gray", 7),
    product(3003, "Ergo Chair Lite", "办公椅", 999, "fabric", "black", 0),
    product(3004, "Ergo Chair Executive", "办公椅", 3999, "leather", "brown", 4)
);
```

The local promotion adapter applies a documented `-300` member coupon only when payable amount is at least `6800`; otherwise it returns the original amount. The local cart adapter stores receipts and cart rows in H2, using the same unique idempotency key as production.

- [ ] **Step 6: Run the local context and API smoke test**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=LocalAgentProfileTest test`

Expected: PASS with no MySQL, Redis, MongoDB, RabbitMQ or Qwen network connection.

- [ ] **Step 7: Commit**

```bash
git add mall-portal/src/main/resources/application-local.yml mall-portal/src/main/java/com/macro/mall/portal/agent/local mall-portal/src/main/java/com/macro/mall/portal/config/SpringTaskConfig.java mall-portal/src/test
git commit -m "feat(portal): add Docker-free agent profile"
```

---

### Task 5: Verify the authenticated end-to-end backend flow

**Files:**
- Create: `mall-portal/src/test/java/com/macro/mall/portal/agent/AgentShoppingFlowIntegrationTest.java`
- Create: `mall-portal/src/test/resources/agent/qwen-shopping-flow.json`

**Interfaces:**
- Consumes: Agent REST/SSE API, local profile, MockChatModel, H2 repositories and local ports.
- Produces: an executable proof of the complete backend flow.

- [ ] **Step 1: Write the failing flow test**

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.profiles.active=local,agent-mock", "mall.agent.mock-enabled=true"})
class AgentShoppingFlowIntegrationTest {
    @Autowired WebTestClient client;

    @Test
    void recommendsComparesAndConfirmsCartAction() {
        long conversationId = createConversation("Java 开发本");
        List<AgentSseEvent> events = sendAndCollect(conversationId,
                "预算7000，32G内存，适合Java开发和出差");

        assertThat(events).extracting(AgentSseEvent::type)
                .contains(TOOL_STARTED, ARTIFACT_PRODUCT_CARDS, ARTIFACT_COMPARISON,
                        ACTION_REQUIRED, MESSAGE_COMPLETED);

        long actionId = requiredAction(events).actionId();
        client.post().uri("/agent/actions/{id}/confirm", actionId)
                .exchange().expectStatus().isOk();
        client.post().uri("/agent/actions/{id}/confirm", actionId)
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.data.replayed").isEqualTo(true);
    }
}
```

- [ ] **Step 2: Run and verify the fixture adapter is missing**

Run: `mvn -DskipTests=false -pl mall-portal -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=AgentShoppingFlowIntegrationTest test`

Expected: FAIL because the strict fixture-backed `MockChatModel` bean is not registered.

- [ ] **Step 3: Complete the MockChatModel fixture adapter**

Use this fixture contract:

```json
{
  "inputContains": ["预算7000", "32G", "Java开发"],
  "turns": [
    {"tool":"searchProducts","arguments":{"keyword":"开发本","minPrice":5000,"maxPrice":7000,"sort":"RELEVANCE","page":0,"size":20}},
    {"tool":"getProductDetails","arguments":{"productIds":[1001,1002,1003]}},
    {"tool":"calculateBestPromotion","arguments":{"items":[{"productId":1001,"skuId":11001,"quantity":1}]}},
    {"tool":"compareProducts","arguments":{"productIds":[1001,1002,1003],"dimensions":["memory","weight","battery","price"]}},
    {"tool":"prepareAddToCart","arguments":{"productId":1001,"skuId":11001,"quantity":1}},
    {"assistant":{"content":"已完成商品检索与优惠核算","artifacts":["product-cards","comparison"],"requiresAction":true}}
  ]
}
```

The model throws `AssertionError` when required input fragments, tool names or arguments differ, preventing a generic response from masking a contract regression.

- [ ] **Step 4: Run the complete backend suite**

Run: `mvn -DskipTests=false -pl mall-agent,mall-portal -am test`

Expected: PASS with no external service calls.

- [ ] **Step 5: Commit**

```bash
git add mall-portal/src/test
git commit -m "test(agent): cover shopping flow end to end"
```
