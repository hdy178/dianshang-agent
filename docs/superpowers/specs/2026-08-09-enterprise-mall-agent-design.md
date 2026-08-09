# Enterprise Mall + Agent Design

## Objective

Deliver a production-shaped multi-vendor commerce system based on the existing `mall` repository.
The consumer and merchant experiences should match the publicly reproducible functional scope users
expect from a JD-style desktop marketplace, while using original branding and assets. The platform
supports both self-operated products and approved third-party shops. MySQL 8 is the system of record,
and the shopping/customer-service Agent is embedded in the storefront rather than shipped as a
disconnected application.

## Scope Boundary

The release covers consumer-facing capabilities that can be implemented and verified locally:

- Home merchandising, navigation, categories, search, sorting, filters, product detail, SKU and stock.
- Registration/login, profile, addresses, favorites, browsing history and member preferences.
- Cart CRUD, quantity selection, promotion calculation, checkout confirmation, coupons and invoices.
- Sandbox payment, order creation, order list/detail, cancellation, receipt and deletion.
- Delivery status fixtures, reviews, returns/refunds entry points and customer-service conversations.
- Merchant onboarding, shop approval, shop profile, staff roles and shop status management.
- Merchant product/SKU publishing, inventory, pricing, fulfillment, after-sales and promotion tools.
- Platform commission rules, merchant statements and sandbox settlement records.
- Embedded AI shopping guide and service assistant with product cards and confirmation-gated actions.
- MySQL-backed business data, Agent conversation/event/audit data and deterministic seed data.
- Desktop-first responsive UI and automated API/browser verification.

Proprietary JD systems are out of scope: JD branding and copyrighted assets, real JD Pay, private
logistics networks, credit/finance products, seller settlement internals and anti-fraud models. The
system exposes adapter boundaries for real SMS, payment, logistics and object-storage providers.

## Architecture

Use the existing Spring Boot modular monolith and Vue/uni-app storefront. This avoids rewriting the
working mall domain and keeps transactions for inventory, cart and order creation inside one MySQL
boundary.

```mermaid
flowchart LR
    WEB["Desktop storefront"] --> PORTAL["mall-portal REST API"]
    WEB --> AGENT["Embedded Agent dock"]
    AGENT --> ORCH["mall-agent orchestrator"]
    ORCH --> TOOLS["Validated commerce tools"]
    TOOLS --> PORTAL
    PORTAL --> MYSQL["MySQL 8 system of record"]
    ORCH --> MYSQL
    PORTAL --> ADAPTERS["SMS / payment / logistics adapters"]
```

The main deployable units are:

- `mall-portal`: storefront APIs, authentication, member, cart, checkout and order services.
- `mall-agent`: model orchestration, safe tools, pending actions, SSE and audit persistence.
- `mall-app-web`: desktop storefront and embedded Agent dock.
- `mall-agent-web`: reusable Agent UI package built into or proxied by the storefront.
- `mall-merchant-web`: desktop merchant center for shop operations and settlement visibility.
- MySQL 8: one database with explicit table ownership and Flyway-managed Agent additions.

## MySQL Design

MySQL 8 replaces the local in-memory H2 runtime. The existing `document/sql/mall.sql` remains the
baseline commerce schema. New immutable migrations add Agent and local-enterprise support.

Schema domains:

- `pms_*`: products, categories, brands, attributes, SKU stock and reviews.
- `sms_*`: coupons, campaigns, promotions and home merchandising.
- `ums_*`: members, levels, addresses, preferences, favorites and history.
- `oms_*`: cart, checkout, orders, order items, returns and delivery tracking.
- `mms_*`: merchant applications, shops, staff, commissions, statements and settlements.
- `ai_*`: conversations, messages, events, tool audit, feedback, pending actions and leases.

Sellable catalog, SKU, promotion and order-item records carry an immutable shop ownership key. A
platform-operated shop is represented explicitly rather than by a nullable owner. Merchant queries
are scoped by the authenticated staff member's allowed shop IDs; controllers never accept an
unverified `shopId` as an authorization decision. Cross-shop checkout creates one parent checkout
and deterministic child orders per shop so fulfillment, refunds and settlement remain isolated.

Database changes follow these rules:

- Credentials come only from `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` environment variables.
- DDL migrations and repeatable/demo seed data are separate.
- Foreign keys, unique constraints and indexes protect ownership and idempotency boundaries.
- UTF-8 uses `utf8mb4`; timestamps are stored consistently and rendered in Asia/Shanghai.
- The bootstrap script is idempotent and never drops an existing database without an explicit flag.
- Production backup/restore commands and a migration status check are documented.

The development seed contains several categories with valid local images, at least 30 sellable
products, SKU stock at multiple price points, one enabled member, addresses, coupons, promotions,
cart fixtures, orders in multiple states and Agent history. Passwords are BCrypt hashes, not plain
text.

## Commerce Flows

### Browse and Search

The storefront loads home merchandising and category navigation from MySQL. Product cards always
use a resolvable image URL and expose price, stock and promotion state. Search supports keyword,
category, brand, price and stable pagination.

### Cart and Checkout

Cart mutations require authentication and always derive member identity from the security context.
Checkout recalculates stock, price and promotion server-side. The confirmation view includes address,
coupon, invoice, payment method, freight and final payable amount. Order creation is transactional
and idempotent.

### Payment and Order Lifecycle

Local development uses a sandbox payment adapter. It records a payment intent and supports success,
failure and duplicate callback verification without claiming a real charge. Orders can proceed
through pending payment, pending shipment, shipped, completed, closed and after-sale states.

### Member and Service

Registration supports a local SMS sandbox that returns no secret in production mode. A provider
interface supports future real SMS integration. Members can manage profile, addresses, favorites,
history, reviews and return requests. The customer-service surface shares the embedded Agent dock.

### Merchant Marketplace

A member can submit a merchant application with business identity and settlement profile fixtures.
Platform administrators approve or reject the application before a shop can publish. Approved shops
can manage branding, staff roles, products, SKUs, stock, prices, freight templates, promotions and
customer messages. Product publication and sensitive shop changes use review states with an audit
trail.

Merchant order views expose only child orders owned by that shop. Merchants can confirm stock,
ship with a sandbox logistics provider, respond to return requests and inspect commission/settlement
statements. They cannot modify platform-calculated totals, another shop's data or completed financial
records. Local settlement is a non-monetary sandbox ledger; a production payment provider implements
the same adapter contract.

### Per-Shop Human Customer Service

Every approved shop owns an independent customer-service team. Shop owners create service accounts,
assign roles and shifts, set concurrent-session limits and view only that shop's conversations. A
question opened from a product is routed by product ownership; a question opened from an order is
routed by child-order ownership. A cross-shop checkout therefore creates separate service contexts.

The embedded Agent handles common questions first and can create a handoff containing only a
protocol-safe summary. Once a human accepts, automatic replies stop. Offline shops retain queued
tickets and can configure business hours. Unanswered sessions, complaints, payment disputes and
merchant unavailability escalate to platform customer service for arbitration. Platform staff have
audited global access; merchant staff cannot query another shop's members, orders or messages.

Human chat uses WebSocket delivery with REST history/recovery. MySQL persists service accounts,
shifts, conversations, participants, messages, assignments, transfers, tickets, attachments and
audit events. Redis is optional for distributed presence and fan-out; local enterprise mode has a
single-node presence implementation. Member phone, address and payment data remain masked unless a
specific authorized workflow requires a field.

## Agent Design

The model endpoint remains OpenAI-compatible and is configured through environment variables. The
current SiliconFlow GLM configuration is supported without placing the API key in source or logs.

Agent capabilities:

1. Search and recommend products using verified MySQL catalog data.
2. Emit product cards with image, price, stock and deep links into storefront product pages.
3. Read product details, compare products and calculate promotions.
4. Read the authenticated member's allowed preferences, cart and order status.
5. Prepare cart, checkout and order actions but never execute a write without explicit confirmation.
6. Persist conversations, SSE events, tool calls and action receipts in MySQL.
7. Handle empty results, timeouts and provider errors with useful terminal messages.
8. Route post-purchase questions to the correct platform or merchant service context without leaking
   another shop's orders, messages or settlement data.

Identity fields are never model-controlled. Unknown tool fields fail validation. Tool results are
allow-listed before being sent to the model or browser. Repeated equivalent empty searches stop
gracefully. All write actions use ownership checks, expiry and idempotency receipts.

## Storefront UX

The storefront is desktop-first with an original red/neutral commerce visual language inspired by
common Chinese marketplace ergonomics. It includes a utility bar, logo/search/cart header, category
navigation, dense product grids, desktop checkout layout and account/order workspaces. It does not
copy JD logos, trademark text or proprietary media.

The Agent is a persistent dock/drawer available on every storefront route. Product cards use the same
catalog images as the storefront and link to the actual product. Confirmation panels stay inside the
dock and update the cart/order state without opening a separate Agent application.

The merchant center is a separate authenticated desktop workspace with dense operational tables and
forms for catalog, inventory, orders, returns, promotions, staff and statements. It uses the same
original platform branding. Platform administrators retain global approval and moderation views;
merchant staff see only their authorized shops and role-permitted actions.

## Failure Handling

- API validation returns stable codes and never exposes stack traces, credentials or raw provider data.
- Database startup fails fast when MySQL is unreachable or migrations are incomplete.
- Payment, SMS and model providers have explicit sandbox/unavailable states.
- Cart and order writes are transactional and idempotent.
- Merchant ownership is enforced in service/repository queries and covered by cross-shop denial tests.
- Settlement ledger entries are append-only; corrections use compensating entries.
- The Agent emits `message.completed` for valid empty-result conversations and stable failure events
  for genuine dependency errors.
- Images have deterministic local fallbacks and are checked by HTTP and browser pixel assertions.

## Verification Strategy

A versioned feature matrix maps each JD-style public B2C capability to its route, API, database tables
and automated evidence. Verification includes:

- Schema bootstrap, migration and seed assertions against MySQL 8.
- Backend unit and integration tests for authentication, catalog, cart, checkout, order and Agent tools.
- API smoke tests that exercise the full member-to-order lifecycle.
- Merchant smoke tests covering application, approval, shop creation, publish, stock, sale, shipment,
  return handling and sandbox settlement.
- Customer-service tests covering product/order routing, per-shop queues, AI-to-human handoff,
  acceptance, messaging, transfer, closure, offline escalation and platform arbitration.
- Authorization tests proving merchant A cannot read or mutate merchant B's resources.
- Agent real-model probes for empty budget, successful recommendations, images and write confirmation.
- Frontend unit/type/build tests.
- Playwright desktop and mobile smoke tests for every route in the feature matrix.
- Screenshot and image-pixel checks to detect blank, mobile-only or overlapping layouts.
- `git diff --check`, dependency audit and secret scan before completion.

The project is complete only when the generated verification report contains no unexplained failed
items. External provider features may be marked `SANDBOX_VERIFIED`, never falsely reported as a live
payment, SMS or logistics integration.

## Deployment

Local enterprise mode runs the installed Windows MySQL 8 service at `127.0.0.1:3306` and starts the
Spring Boot backend plus Vite storefront with one script. Production uses the existing Docker Compose
layout with MySQL and optional Redis/observability services. Health checks cover application,
database, migrations and model configuration. Secrets are injected at runtime.
