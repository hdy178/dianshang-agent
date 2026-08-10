# Agent Commerce Continuity Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the embedded commerce agent reliably read time, discover shops/products, guide a user from cart to checkout, and hand off to the correct human service team.

**Architecture:** Add narrow domain ports for time and shop discovery, then expose validated Spring AI tools through `ShoppingToolFactory`. Keep read tools direct and deterministic; preserve the existing pending-action confirmation mechanism for every cart, order, or handoff mutation.

**Tech Stack:** Java 17, Spring AI, Spring Boot, MySQL, Vue 3, uni-app, Vitest, JUnit 5.

## Global Constraints

- Tool outputs contain `status`, `summary`, `nextActions`, and `artifacts`.
- Time is read from injected `AgentClock`, never inferred by the model.
- Writing actions remain confirmation-gated and idempotent.
- Agent data is restricted to the authenticated member and approved public shops/products.

---

### Task 1: Add time and shop-discovery domain ports

**Files:**
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/CurrentTimePort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/ShopDiscoveryPort.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalCurrentTimeAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalShopDiscoveryAdapter.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/agent/AgentPortalConfiguration.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/agent/PortalShopDiscoveryAdapterTest.java`

- [ ] Write tests for timezone-aware time and rejection of non-approved shops/products.
- [ ] Implement `CurrentTimePort.now(String zoneId)` using `AgentClock` and IANA zone validation.
- [ ] Implement `ShopDiscoveryPort.search(...)` and `detail(shopId)` against the discovery rules from the shop-distribution plan.
- [ ] Run adapter tests with a fixed clock.

### Task 2: Register consistent Agent tools

**Files:**
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/application/ShoppingToolFactory.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/AgentSystemPrompt.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/application/ShoppingToolFactoryTest.java`

- [ ] Write failing tests that assert registered tool names include `getCurrentTime`, `searchShops`, `getShopDetail`, `queryCart`, `prepareCheckout`, `queryOrders`, and `requestHumanService`.
- [ ] Add validated input records and tool callbacks for time and shop discovery.
- [ ] Wrap each tool response in the shared observation envelope with `status`, `summary`, `nextActions`, and `artifacts`.
- [ ] Update the system prompt with the mandatory flow `queryCart -> prepareCheckout -> prepareOrder -> confirmation` and a rule to call `getCurrentTime` for time questions.
- [ ] Run factory and prompt tests.

### Task 3: Add cart mutation and detailed-order tools

**Files:**
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/CartPort.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/OrderQueryPort.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalCartAdapter.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalOrderQueryAdapter.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/application/ShoppingToolFactory.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/application/ShoppingToolFactoryTest.java`

- [ ] Write failing tests for `updateCartQuantity`, `removeCartItem`, and `getOrderDetail` input validation plus confirmation behavior.
- [ ] Add pending-action payloads for quantity change and removal with idempotency keys derived from message ID and cart item ID.
- [ ] Add a member-owned order detail port that includes shop and order item details.
- [ ] Register tools only when their dependencies are configured, retaining test-mode compatibility.
- [ ] Run the focused test class.

### Task 4: Make Agent results navigate the embedded storefront

**Files:**
- Modify: `mall-agent-web/src/api/agent-client.ts`
- Modify: `mall-agent-web/src/components/conversation/MessageList.vue`
- Modify: `mall-agent-web/src/layouts/AgentWorkbench.vue`
- Modify: `mall-app-web/src/components/MallAgentDock.vue`
- Test: `mall-agent-web/src/components/conversation/MessageList.spec.ts`

- [ ] Write tests for tool-result cards rendering next actions and emitting `mall:agent:navigate` with product, shop, cart, order, or customer-service routes.
- [ ] Render structured result cards for current time, products, shops, cart, checkout preview, order list and handoff result.
- [ ] Extend `MallAgentDock` route allowlist for product, shop, checkout, order detail and customer-service pages; reject unknown paths.
- [ ] Run Agent web tests and build.

### Task 5: Unify cart-to-checkout continuity and end-to-end tests

**Files:**
- Modify: `mall-app-web/src/pages/cart/cart.vue`
- Modify: `mall-app-web/src/pages/order/createOrder.vue`
- Modify: `mall-app-web/e2e/enterprise-marketplace.spec.ts`
- Modify: `scripts/verify-enterprise-mall.ps1`

- [ ] Write an E2E flow: add a published item, modify quantity, enter checkout, select an address, submit an order, then query it through Agent.
- [ ] Replace the mobile floating cart action with a desktop summary bar that preserves selected cart IDs, item count and total during navigation.
- [ ] Ensure checkout returns a recoverable invalid-item state and allows user to remove only invalid entries.
- [ ] Add verification steps for `getCurrentTime`, shop search, checkout preview, confirmation-gated order creation, and order query.
- [ ] Run frontend build, backend compile, focused Agent tests, Playwright E2E, and `scripts/verify-enterprise-mall.ps1`.
