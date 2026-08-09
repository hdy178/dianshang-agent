# Enterprise Marketplace + Agent Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a MySQL-backed multi-vendor desktop marketplace with consumer commerce, merchant operations, per-shop human customer service, and an embedded shopping/service Agent.

**Architecture:** Extend the existing Spring Boot modular monolith and uni-app storefront rather than replacing the working mall modules. MySQL 8 is the only durable system of record; merchant and customer-service domains are added with explicit ownership boundaries, while the Agent calls validated commerce ports and confirmation-gated write actions.

**Tech Stack:** Java 17, Spring Boot 3.5, Spring Security, MyBatis/JDBC, Flyway, MySQL 8, Vue 3, uni-app, Pinia, Spring AI, WebSocket, Vitest and Playwright.

## Global Constraints

- Do not copy JD trademarks, logos, copyrighted media or private/internal services.
- Match publicly reproducible consumer, merchant and service workflows with original branding.
- Never commit API keys, database passwords, tokens or generated local credential files.
- Derive member, merchant and shop ownership from authenticated server context.
- Require explicit confirmation and idempotency receipts before Agent-triggered writes.
- Use MySQL 8 with `utf8mb4`; H2 is test-only after this plan.
- Keep current storefront ports `4173`, Agent UI `4174` and portal API `8085` available after verification.

---

### Task 1: MySQL Enterprise Runtime and Bootstrap

**Files:**
- Create: `scripts/mysql/Initialize-EnterpriseMall.ps1`
- Create: `scripts/mysql/Start-EnterpriseMySql.ps1`
- Create: `scripts/mysql/Test-EnterpriseDatabase.ps1`
- Create: `mall-portal/src/main/resources/application-enterprise-local.yml`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/EnterpriseMySqlProfileTest.java`
- Modify: `.env.example`
- Modify: `.gitignore`

**Interfaces:**
- Produces: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` runtime contract and an idempotent `mall_enterprise` schema bootstrap.
- Consumes: installed MySQL 8 binaries and `document/sql/mall.sql`.

- [ ] **Step 1: Write a failing profile test**

```java
@Test
void enterpriseProfileUsesMysqlAndExternalCredentials() {
    assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:mysql:");
    assertThat(environment.getProperty("spring.datasource.password"))
            .isEqualTo(environment.getProperty("DB_PASSWORD"));
}
```

- [ ] **Step 2: Run the test and verify RED**

Run: `mvn -pl mall-portal -Dtest=EnterpriseMySqlProfileTest test`

- [ ] **Step 3: Implement externalized profile and bootstrap**

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://127.0.0.1:3307/mall_enterprise?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false}
    username: ${DB_USERNAME:mall_app}
    password: ${DB_PASSWORD}
  flyway:
    baseline-on-migrate: true
    locations: classpath:db/agent,classpath:db/enterprise
```

The PowerShell bootstrap must first use supplied credentials. If the installed `MySQL80` service is
not accessible, initialize a dedicated workspace-local MySQL 8 data directory on `127.0.0.1:3307`,
create a least-privilege application user, store generated local credentials under ignored `.runtime/`,
import `mall.sql`, and never alter the system instance's root account.

- [ ] **Step 4: Verify schema, charset and restart persistence**

Run: `powershell -File scripts/mysql/Test-EnterpriseDatabase.ps1`
Expected: schema exists, core tables exist, `utf8mb4` is active and row counts survive restart.

- [ ] **Step 5: Commit Task 1 files**

```powershell
git add .env.example .gitignore scripts/mysql mall-portal/src/main/resources/application-enterprise-local.yml mall-portal/src/test/java/com/macro/mall/portal/EnterpriseMySqlProfileTest.java
git commit -m "feat(db): add persistent MySQL enterprise runtime"
```

### Task 2: Marketplace Ownership Schema and Seed Data

**Files:**
- Create: `mall-portal/src/main/resources/db/enterprise/V100__create_marketplace_tables.sql`
- Create: `mall-portal/src/main/resources/db/enterprise/V101__create_customer_service_tables.sql`
- Create: `mall-portal/src/main/resources/db/enterprise/R__seed_enterprise_catalog.sql`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/enterprise/EnterpriseMigrationTest.java`

**Interfaces:**
- Produces: `mms_shop`, `mms_shop_staff`, `mms_product_ownership`, `mms_statement`, `cs_conversation`, `cs_message`, `cs_assignment` and deterministic seed IDs.
- Consumes: baseline `pms_*`, `oms_*`, `ums_*` and Agent `ai_*` tables.

- [ ] **Step 1: Write migration assertions**

```java
assertThat(tableCount("mms_shop")).isEqualTo(1);
assertThat(tableCount("cs_conversation")).isEqualTo(1);
assertThat(queryLong("select count(*) from pms_product where publish_status=1"))
        .isGreaterThanOrEqualTo(30);
```

- [ ] **Step 2: Run and verify missing-table failures**

Run: `mvn -pl mall-portal -Dtest=EnterpriseMigrationTest test`

- [ ] **Step 3: Add immutable DDL migrations**

```sql
CREATE TABLE mms_shop (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  owner_member_id BIGINT NOT NULL,
  name VARCHAR(120) NOT NULL,
  status VARCHAR(24) NOT NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(6) NOT NULL,
  UNIQUE KEY uk_shop_name (name),
  KEY idx_shop_owner (owner_member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

- [ ] **Step 4: Seed platform shop, third-party shops, staff, 30+ products, SKUs, images, stock, coupons, addresses and sample orders**

Seed records use stable IDs and upsert semantics. Password fields contain BCrypt hashes.

- [ ] **Step 5: Run migration tests twice to prove idempotency**

Run: `mvn -pl mall-portal -Dtest=EnterpriseMigrationTest test` twice.

### Task 3: Merchant Application, Shop and Catalog APIs

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/merchant/MerchantModels.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/merchant/MerchantAuthorization.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/merchant/MerchantService.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/merchant/MerchantController.java`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/merchant/MerchantControllerTest.java`

**Interfaces:**
- Produces: `/merchant/applications`, `/merchant/shops`, `/merchant/products`, `/merchant/inventory`, `/merchant/orders`, `/merchant/statements`.
- Consumes: authenticated member ID and Task 2 ownership tables.

- [ ] **Step 1: Write denial-first controller tests**

```java
mvc.perform(get("/merchant/shops/{shopId}/orders", otherShopId))
        .andExpect(status().isForbidden());
```

- [ ] **Step 2: Verify RED**

Run: `mvn -pl mall-portal -Dtest=MerchantControllerTest test`

- [ ] **Step 3: Implement application, approval-state, shop staff and scoped CRUD services**

```java
public long requireShopRole(long memberId, long shopId, ShopRole required) {
    return staffRepository.findEnabled(memberId, shopId)
            .filter(staff -> staff.role().allows(required))
            .orElseThrow(() -> AgentApplicationException.forbidden("SHOP_ACCESS_DENIED"))
            .shopId();
}
```

- [ ] **Step 4: Add product publication, stock and merchant-order tests**

- [ ] **Step 5: Run module tests and commit**

### Task 4: Per-Shop Human Customer Service

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/customer/service/CustomerServiceModels.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/customer/service/CustomerServiceRouter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/customer/service/CustomerServiceService.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/customer/service/CustomerServiceController.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/customer/service/CustomerServiceWebSocketConfiguration.java`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/customer/service/CustomerServiceFlowTest.java`

**Interfaces:**
- Produces: `/customer-service/conversations`, `/customer-service/queue`, `/customer-service/messages` and `/ws/customer-service`.
- Consumes: product/order shop ownership, merchant staff roles and Agent handoff summaries.

- [ ] **Step 1: Write routing and cross-shop isolation tests**

```java
assertThat(router.route(new ProductQuestion(productId))).isEqualTo(productShopId);
assertThatThrownBy(() -> service.accept(agentFromOtherShop, conversationId))
        .hasMessageContaining("SHOP_ACCESS_DENIED");
```

- [ ] **Step 2: Verify RED**

- [ ] **Step 3: Implement queue, accept, transfer, close, offline escalation and audit persistence**

- [ ] **Step 4: Implement WebSocket delivery with REST history recovery**

- [ ] **Step 5: Run flow tests and commit**

### Task 5: Complete Consumer Transaction Workflow

**Files:**
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/service/impl/UmsMemberServiceImpl.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/service/impl/OmsCartItemServiceImpl.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/service/impl/OmsPortalOrderServiceImpl.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/provider/SandboxSmsProvider.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/provider/SandboxPaymentProvider.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/provider/SandboxLogisticsProvider.java`
- Create: `mall-portal/src/test/java/com/macro/mall/portal/enterprise/ConsumerPurchaseFlowTest.java`

**Interfaces:**
- Produces: registration, login, cart, cross-shop checkout, child orders, sandbox payment, delivery, receipt and return flow.
- Consumes: Task 2 shops/catalog and Task 3 ownership.

- [ ] **Step 1: Write a full member-to-order integration test**

```java
registerAndLogin();
addProductsFromTwoShops();
long checkoutId = confirmCheckout(addressId, couponId, "SANDBOX");
assertThat(createOrder(checkoutId).childOrders()).hasSize(2);
payAndConfirmReceipt();
```

- [ ] **Step 2: Verify RED at the first incomplete workflow**

- [ ] **Step 3: Implement optional-provider fallbacks and MySQL-backed cache/history replacements**

- [ ] **Step 4: Implement transactional cross-shop checkout and idempotent payment callback**

- [ ] **Step 5: Run purchase flow tests and commit**

### Task 6: Extend Agent Through Checkout, Order and Human Handoff

**Files:**
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/application/ShoppingToolFactory.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/AgentSystemPrompt.java`
- Modify: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentResponseAssembler.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/CheckoutPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/OrderQueryPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/HumanServicePort.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalCheckoutAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalOrderQueryAdapter.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/agent/PortalHumanServiceAdapter.java`
- Modify: `mall-agent/src/test/java/com/macro/mall/agent/application/ShoppingToolFactoryTest.java`

**Interfaces:**
- Produces: query cart, prepare checkout, query owned orders, prepare order and request human handoff tools.
- Consumes: authenticated context and Tasks 4-5 services.

- [ ] **Step 1: Write tests proving identity fields and direct writes are rejected**

- [ ] **Step 2: Verify RED for new tool contracts**

- [ ] **Step 3: Implement read tools and confirmation-gated pending actions**

- [ ] **Step 4: Add product image/deep-link projections and shop-aware human handoff**

- [ ] **Step 5: Run Agent unit, eval and real-model probes; commit**

### Task 7: Desktop Storefront, Merchant Center and Service Consoles

**Files:**
- Modify: `mall-app-web/src/components/MallDesktopShell.vue`
- Modify: `mall-app-web/src/components/MallAgentDock.vue`
- Modify: all existing files under `mall-app-web/src/pages/`
- Create: `mall-app-web/src/pages/merchant/dashboard.vue`
- Create: `mall-app-web/src/pages/merchant/products.vue`
- Create: `mall-app-web/src/pages/merchant/orders.vue`
- Create: `mall-app-web/src/pages/merchant/service.vue`
- Create: `mall-app-web/src/pages/service/conversation.vue`
- Create: `mall-app-web/src/apis/merchant.ts`
- Create: `mall-app-web/src/apis/customerService.ts`
- Modify: `mall-app-web/src/pages.json`

**Interfaces:**
- Produces: original desktop marketplace UI with embedded Agent and authenticated merchant/service workspaces.
- Consumes: Tasks 3-6 APIs.

- [ ] **Step 1: Add frontend tests for desktop shell, product cards and Agent image links**

- [ ] **Step 2: Verify tests fail against missing routes/components**

- [ ] **Step 3: Implement stable desktop grids, headers, route navigation and all page states**

- [ ] **Step 4: Implement merchant and per-shop service workspaces**

- [ ] **Step 5: Run typecheck/build/unit tests and commit**

### Task 8: Feature Matrix, End-to-End Tests and One-Click Runtime

**Files:**
- Create: `docs/verification/jd-style-feature-matrix.md`
- Create: `scripts/start-enterprise-mall.ps1`
- Create: `scripts/stop-enterprise-mall.ps1`
- Create: `scripts/verify-enterprise-mall.ps1`
- Create: `mall-app-web/e2e/enterprise-marketplace.spec.ts`
- Create: `mall-app-web/playwright.config.ts`
- Modify: `mall-app-web/package.json`

**Interfaces:**
- Produces: one command to start the database/backend/frontends and one command to generate pass/fail evidence.
- Consumes: all prior tasks.

- [ ] **Step 1: Write the feature matrix before E2E implementation**

Each row contains feature, route, API, MySQL tables, automated test and status. No row can be marked
PASS without fresh evidence; external providers use `SANDBOX_VERIFIED`.

- [ ] **Step 2: Add Playwright tests for every consumer, merchant and service route**

```ts
test('member buys from two shops and asks the correct shop for help', async ({ page }) => {
  await login(page)
  await addCrossShopProducts(page)
  await sandboxCheckout(page)
  await openOrderService(page)
  await expect(page.getByTestId('assigned-shop')).toHaveText('数码旗舰店')
})
```

- [ ] **Step 3: Add Agent real-model probes for `电脑3000元`, `电脑8000元`, cart confirmation, checkout and handoff**

- [ ] **Step 4: Run backend, frontend, API, image HTTP, screenshot, pixel and secret checks**

- [ ] **Step 5: Keep `4173`, `4174`, `8085` running and commit verification artifacts**

## Final Verification Commands

```powershell
powershell -File scripts/mysql/Test-EnterpriseDatabase.ps1
$env:JAVA_HOME='E:\java'; mvn -DskipTests=false -pl mall-agent,mall-portal -am test
pnpm --dir mall-agent-web test
pnpm --dir mall-agent-web typecheck
pnpm --dir mall-agent-web build
pnpm --dir mall-app-web tsc
pnpm --dir mall-app-web build:h5
pnpm --dir mall-app-web test:e2e
powershell -File scripts/verify-enterprise-mall.ps1
git diff --check
```

