# Enterprise Shop Distribution Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver an auditable merchant onboarding, product approval, recommendation-score, and storefront distribution flow backed by MySQL.

**Architecture:** Extend the existing `mms_shop`, `mms_product_ownership`, and merchant controller/service rather than replacing them. A new governance service owns review transitions and resource placement; a query service exposes only approved shops and published, in-stock products to the home page.

**Tech Stack:** Java 17, Spring Boot, Spring JDBC, MySQL/Flyway, Vue 3, uni-app, JUnit 5, Playwright.

## Global Constraints

- Reuse `mms_shop`, `mms_product_ownership`, `pms_product`, `pms_sku_stock`, and existing merchant authorization.
- Every mutation is transaction-scoped, role-checked, and audit-recorded.
- Public results only include approved shops and published, in-stock products with an image and non-negative price.
- Do not alter existing order or cart data during migration.

---

### Task 1: Add marketplace governance migrations

**Files:**
- Create: `mall-portal/src/main/resources/db/enterprise/V112__add_marketplace_governance.sql`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/enterprise/EnterpriseMigrationTest.java`

**Interfaces:**
- Produces tables `mms_shop_audit`, `mms_shop_qualification`, `mms_product_audit`, `mms_home_resource`, and `mms_product_recommend_score`.

- [ ] Write migration assertions for every required table and index.
- [ ] Run `mvn -pl mall-portal -Dtest=EnterpriseMigrationTest test` and verify the new assertions fail.
- [ ] Create the tables with `shop_id`, `product_id`, status, reviewer, review note, timestamps and indexes for public queries.
- [ ] Add check constraints for shop states `DRAFT,PENDING_REVIEW,APPROVED,REJECTED,SUSPENDED,CLOSED` and listing states `DRAFT,PENDING_REVIEW,APPROVED,PUBLISHED,OFFLINE,REJECTED`.
- [ ] Re-run the migration test and verify it passes.

### Task 2: Implement reviewed shop and product state transitions

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/marketplace/MarketplaceGovernanceService.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/marketplace/MarketplaceGovernanceController.java`
- Create: `mall-portal/src/main/java/com/macro/mall/portal/marketplace/MarketplaceModels.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/merchant/MerchantService.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/marketplace/MarketplaceGovernanceServiceTest.java`

**Interfaces:**
- Consumes `MerchantAuthorization` and governance tables from Task 1.
- Produces `submitShopForReview(shopId)`, `reviewShop(shopId, decision, note)`, `submitProductForReview(shopId, productId)`, and `reviewProduct(productId, decision, note)`.

- [ ] Write failing service tests for valid submit/approve paths, invalid transition rejection, and cross-shop authorization rejection.
- [ ] Implement transaction-bound state transition methods that append audit rows and synchronize `mms_product_ownership.listing_status` plus `pms_product.publish_status`.
- [ ] Add merchant endpoints for submitting owned shops/products and platform endpoints for review decisions.
- [ ] Run the service test class and verify all cases pass.

### Task 3: Implement recommendation score and homepage resource queries

**Files:**
- Create: `mall-portal/src/main/java/com/macro/mall/portal/marketplace/MarketplaceDiscoveryService.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/service/impl/HomeServiceImpl.java`
- Modify: `mall-portal/src/main/java/com/macro/mall/portal/controller/HomeController.java`
- Test: `mall-portal/src/test/java/com/macro/mall/portal/marketplace/MarketplaceDiscoveryServiceTest.java`

**Interfaces:**
- Produces `listHomeResources(slot, limit)` and `refreshRecommendationScores()`.
- Returns only `shop=APPROVED`, `listing=PUBLISHED`, valid image/price, and available inventory products.

- [ ] Write failing tests proving rejected shops, offline products, zero-stock SKUs, and missing images are excluded.
- [ ] Implement the weighted score query: sales 30%, conversion 20%, rating 15%, inventory 15%, newness 10%, resource boost 10%.
- [ ] Add a platform endpoint to configure resource slots and a public endpoint for home sections.
- [ ] Run discovery tests and verify deterministic ordering with fixture timestamps.

### Task 4: Integrate desktop storefront shop discovery

**Files:**
- Create: `mall-app-web/src/apis/marketplace.ts`
- Create: `mall-app-web/src/types/marketplace.d.ts`
- Modify: `mall-app-web/src/pages/index/index.vue`
- Modify: `mall-app-web/src/pages/product/list.vue`
- Create: `mall-app-web/src/pages/shop/detail.vue`
- Modify: `mall-app-web/src/pages.json`
- Test: `mall-app-web/e2e/enterprise-marketplace.spec.ts`

**Interfaces:**
- Consumes public marketplace endpoints.
- Produces product cards and shop cards with shared product ID, shop ID, image URL, price, inventory state, and recommendation source.

- [ ] Write an E2E test that opens a home resource card, product detail, shop detail, and verifies the same image and shop name remain visible.
- [ ] Replace synthetic homepage discovery data with the public discovery response while retaining local fallback only for API outage.
- [ ] Add shop name and shop entry to product cards and product details; route shop entry to `/pages/shop/detail?id=<shopId>`.
- [ ] Run `pnpm --dir mall-app-web test:e2e` and `pnpm --dir mall-app-web build:h5`.

### Task 5: Add merchant and operations workbench pages

**Files:**
- Modify: `mall-app-web/src/pages/merchant/index.vue`
- Create: `mall-app-web/src/pages/merchant/review.vue`
- Create: `mall-app-web/src/pages/merchant/resources.vue`
- Modify: `mall-app-web/src/apis/merchant.ts`
- Test: `mall-app-web/e2e/enterprise-marketplace.spec.ts`

**Interfaces:**
- Consumes merchant and governance endpoints.
- Produces store status, qualification status, product review state, rejection reason, and resource placement controls.

- [ ] Write E2E coverage for a merchant submitting a product and an operator approving it.
- [ ] Add compact desktop tables with status, timestamp, operator and review note columns.
- [ ] Add explicit empty, loading, rejected, and unauthorized states.
- [ ] Run H5 build and the marketplace E2E suite.
