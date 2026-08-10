# Agent Product Match and Checkout Recovery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the shopping agent reliably match real catalog products from mixed Chinese/English queries and keep the checkout flow moving toward order confirmation.

**Architecture:** Strengthen catalog search at the portal layer with normalized query expansion and fallback matching, then keep the agent prompt aligned so it stops looping on equivalent searches. Add focused tests around the product search adapter and the end-to-end agent flow that currently fails on mixed-language product names.

**Tech Stack:** Spring Boot, MyBatis, JUnit 5, Vue 3, Playwright, Maven.

## Global Constraints

- Preserve the existing mall enterprise catalog and agent workflow.
- Keep checkout writes explicitly user-confirmed.
- Keep product matching deterministic and database-backed; do not introduce external search services.
- Keep existing desktop storefront layout and agent panel integration intact.

---

### Task 1: Capture the search miss as a regression test

**Files:**
- Create: `mall-portal/src/test/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImplSearchTest.java`

**Interfaces:**
- Consumes: `PmsPortalProductServiceImpl.search(String, Long, Long, Integer, Integer, Integer)`
- Produces: a failing test that demonstrates a mixed English/Chinese query like `Logitech 无线触控键盘 K400购买` should still return the matching product when the catalog has it under a normalized name or keyword variant.

- [ ] **Step 1: Write the failing test**

```java
@Test
void searchFallsBackToNormalizedTokensForMixedLanguageQuery() {
    // arrange a product whose stored text matches the intended catalog item
    // act with a mixed query like "Logitech 无线触控键盘 K400购买"
    // assert the matching product is still returned
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -pl mall-portal -Dtest=PmsPortalProductServiceImplSearchTest test`
Expected: fail because current substring matching misses the mixed query.

- [ ] **Step 3: Commit**

```bash
git add mall-portal/src/test/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImplSearchTest.java
git commit -m "test: reproduce mixed-language catalog search miss"
```

### Task 2: Add normalized fallback search in the portal catalog service

**Files:**
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImpl.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalProductCatalogAdapter.java`
- Modify: `mall-portal/src/main/resources/db/enterprise/V110__add_catalog_search_terms.sql`
- Modify: `mall-portal/src/test/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImplSearchTest.java`

**Interfaces:**
- Consumes: existing `search` query filters and catalog rows
- Produces: normalized token matching for mixed Chinese/English product queries, with category and brand aliases remaining searchable

- [ ] **Step 1: Implement normalized query expansion**

```java
// Pseudocode for the new fallback:
// 1. Try existing substring search first.
// 2. Split the query into normalized tokens.
// 3. Remove obvious noise such as "购买".
// 4. Retry using any token that appears in name, keywords, brand, or category text.
// 5. Prefer exact / shorter matches before broad fallback.
```

- [ ] **Step 2: Extend search-term seeding**

```sql
-- Add mixed-language aliases and common JD-style search terms
UPDATE pms_product
SET keywords = CONCAT_WS(' ', keywords, 'K400 Logitech 键盘 无线触控键盘 Touch Keyboard')
WHERE name LIKE '%K400%' OR product_sn LIKE '%K400%';
```

- [ ] **Step 3: Rerun the regression test**

Run: `mvn -pl mall-portal -Dtest=PmsPortalProductServiceImplSearchTest test`
Expected: pass and return the matching product.

- [ ] **Step 4: Commit**

```bash
git add mall-portal/src/main/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImpl.java mall-portal/src/main/java/com/macro/mall/portal/agent/PortalProductCatalogAdapter.java mall-portal/src/main/resources/db/enterprise/V110__add_catalog_search_terms.sql mall-portal/src/test/java/com/macro/mall/portal/service/impl/PmsPortalProductServiceImplSearchTest.java
git commit -m "fix: normalize product search matching"
```

### Task 3: Tighten agent checkout wording and empty-match handling

**Files:**
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/AgentSystemPrompt.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentResponseAssembler.java`
- Modify: `mall-agent/src/test/java/com/macro/mall/agent/application/AgentResponseAssemblerTest.java`

**Interfaces:**
- Consumes: search results and empty-result events
- Produces: clearer agent behavior when the first search is weak, so it broadens once instead of looping on equivalent searches and can continue to checkout confirmation when products are found

- [ ] **Step 1: Add a failing test for empty-result handling**

```java
@Test
void assistantShouldAskToBroadenOnceInsteadOfRepeatingEquivalentSearches() {
    // assert the assembled guidance does not instruct repeated equivalent searches
}
```

- [ ] **Step 2: Update prompt / response assembly**

```java
// Replace repetitive retry wording with a single broaden-or-confirm guidance path.
```

- [ ] **Step 3: Run the agent unit tests**

Run: `mvn -pl mall-agent -Dtest=AgentResponseAssemblerTest test`
Expected: pass.

- [ ] **Step 4: Commit**

```bash
git add mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/AgentSystemPrompt.java mall-agent/src/main/java/com/macro/mall/agent/application/AgentResponseAssembler.java mall-agent/src/test/java/com/macro/mall/agent/application/AgentResponseAssemblerTest.java
git commit -m "fix: simplify agent search retry guidance"
```

### Task 4: Verify the storefront and agent flow end to end

**Files:**
- Modify: `mall-app-web/e2e/enterprise-marketplace.spec.ts`
- Modify: `mall-agent-web/e2e/shopping-agent.spec.ts`

**Interfaces:**
- Consumes: storefront search and agent chat UI
- Produces: verified user flow for search, product open, add-to-cart confirmation, and checkout handoff

- [ ] **Step 1: Run the targeted E2E cases**

Run: `pnpm --dir mall-app-web test:e2e --grep "enterprise marketplace"` and `pnpm --dir mall-agent-web test:e2e --grep "shopping agent"`

- [ ] **Step 2: Add assertions for the recovered product flow**

```ts
await expect(page.getByText('K400')).toBeVisible()
await expect(page.getByRole('button', { name: /加入购物车|立即购买/ })).toBeVisible()
```

- [ ] **Step 3: Final verification**

Run the relevant unit, integration, and E2E tests together and confirm the storefront still loads on `http://127.0.0.1:4173/`.

