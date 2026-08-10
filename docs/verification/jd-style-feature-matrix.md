# JD-style Enterprise Marketplace Verification Matrix

This project implements an original multi-vendor marketplace using public, common marketplace workflows. It does not copy JD source code, private APIs, branding, or claim unverified one-to-one feature parity.

Status meanings:

- `PENDING_E2E`: implemented, but not yet marked passing without a fresh end-to-end run.
- `E2E_VERIFIED`: passed in the desktop browser against the running MySQL-backed system.
- `BACKEND_VERIFIED`: covered by MySQL integration tests; browser evidence is still tracked separately.
- `SANDBOX_VERIFIED`: the complete workflow is testable with a local provider; a production vendor adapter is still required.
- `PRODUCTION_ADAPTER_REQUIRED`: intentionally not represented as production-ready until external credentials/contracts exist.

| Capability | Storefront/console route | API boundary | Primary MySQL tables | Automated evidence | Status |
|---|---|---|---|---|---|
| Desktop home and catalog images | `/#/` | `/home/content`, `/local/products/*` | `pms_product`, `pms_sku_stock`, `mms_product_ownership` | Playwright desktop, HTTP and canvas-pixel checks | E2E_VERIFIED |
| Category, keyword and price sorting | `/#/pages/product/list` | `/product/search`, `/product/categoryTreeList` | `pms_product`, `pms_product_category` | Playwright search/list/detail | E2E_VERIFIED |
| Product detail, SKU, promotion and coupon display | `/#/pages/product/product` | `/product/detail/{id}` | `pms_product`, `pms_sku_stock`, `sms_coupon` | Portal Agent contract tests plus Playwright detail | E2E_VERIFIED |
| Member registration and login | `/#/pages/public/register`, `/#/pages/public/login` | `/sso/getAuthCode`, `/sso/register`, `/sso/login` | `ums_member`, `ec_sms_code` | Playwright unique-user registration and login | E2E_VERIFIED |
| SMS delivery lifecycle | registration page | `/sso/getAuthCode` | `ec_sms_code`, `ec_sms_delivery_audit` | `ConsumerPurchaseFlowTest` | SANDBOX_VERIFIED |
| Address book | `/#/pages/address/*` | `/member/address/*` | `ums_member_receive_address` | Portal controller regression | BACKEND_VERIFIED |
| Cart add/update/delete/clear | `/#/pages/cart/cart` | `/cart/*` | `oms_cart_item`, `ec_cart_snapshot` | `ConsumerPurchaseFlowTest`, Agent confirmation tests | BACKEND_VERIFIED |
| Cross-shop checkout and child orders | `/#/pages/order/createOrder` | `/enterprise/commerce/checkouts`, `/order/generateOrder` | `ec_checkout`, `oms_order`, `oms_order_item` | `ConsumerPurchaseFlowTest` | BACKEND_VERIFIED |
| Payment callback and idempotency | `/#/pages/money/pay` | `/enterprise/commerce/payments/*`, `/order/paySuccess` | `ec_payment`, `oms_order_operate_history` | `ConsumerPurchaseFlowTest` | SANDBOX_VERIFIED |
| Shipment, receipt and returns | `/#/pages/order/*` | `/enterprise/commerce/shipments/*`, `/order/confirmReceiveOrder`, `/returnApply/create` | `ec_shipment`, `oms_order_return_apply` | `ConsumerPurchaseFlowTest` | SANDBOX_VERIFIED |
| Coupons, favorites, follows and history | member pages | `/member/coupon/*`, `/member/productCollection/*`, `/member/attention/*`, `/member/readHistory/*` | `sms_coupon_history`, member collection tables | Existing controller regression | BACKEND_VERIFIED |
| Merchant shop ownership and RBAC | `/#/pages/merchant/index` | `/merchant/shops` | `mms_shop`, `mms_shop_staff` | `MerchantControllerTest`, Playwright owner login | E2E_VERIFIED |
| Merchant product and inventory management | merchant center | `/merchant/shops/{shopId}/products`, `/inventory` | `pms_product`, `pms_sku_stock`, `mms_product_ownership` | `MerchantControllerTest`, Playwright product table/images | E2E_VERIFIED |
| Merchant fulfillment and statements | merchant center | `/merchant/shops/{shopId}/orders`, `/statements` | `oms_order`, `mms_statement` | `MerchantControllerTest`, Playwright console tabs | E2E_VERIFIED |
| Per-shop human customer service | `/#/pages/service/conversation` | `/customer-service/*`, `/ws/customer-service` | `cs_conversation`, `cs_message`, `cs_assignment`, `cs_audit_log` | `CustomerServiceFlowTest`, Playwright shop routing | E2E_VERIFIED |
| Embedded AI shopping Agent | all desktop routes | `/agent/*` | `ai_conversation`, `ai_message`, `ai_event` | Agent unit/eval tests plus Playwright same-origin dock | E2E_VERIFIED |
| Agent recommendation cards and images | embedded dock | `/agent/conversations/*/messages` | `pms_product`, `pms_sku_stock`, `ai_event` | Real-model Playwright probe and image dimension check | E2E_VERIFIED |
| Agent cart write confirmation | embedded dock | `/agent/actions/{id}/confirm` | `ai_pending_action`, `ai_action_receipt`, `oms_cart_item` | `ShoppingToolFactoryTest`, Agent web confirmation tests | BACKEND_VERIFIED |
| Agent checkout/order confirmation | embedded dock | `/enterprise/agent/actions/{id}/confirm` | `ec_agent_pending_action`, `ec_checkout`, `oms_order` | `PortalAgentCommerceAdapterTest` | BACKEND_VERIFIED |
| Agent human handoff to responsible shop | embedded dock/service console | `/enterprise/agent/actions/{id}/confirm`, `/customer-service/*` | `ec_agent_pending_action`, `cs_conversation` | `PortalAgentCommerceAdapterTest`, `CustomerServiceFlowTest` | BACKEND_VERIFIED |
| Real carrier, payment and SMS vendors | provider adapters | vendor-specific | provider audit/outbox tables | Contract tests needed per selected vendor | PRODUCTION_ADAPTER_REQUIRED |

The executable verification commands culminate in `scripts/verify-enterprise-mall.ps1` and `pnpm --dir mall-app-web test:e2e`.

Deployment boundaries:

- Local SMS, payment and shipment providers are deterministic sandboxes. Production rollout requires contracted provider adapters and provider-specific contract tests.
- The current browser client uses a bearer JWT in Web Storage so the embedded same-origin Agent can reuse the storefront session. A public Internet deployment should terminate authentication in a BFF or gateway and issue Secure, HttpOnly, SameSite cookies.
- `MALL_CORS_ALLOWED_ORIGINS`, `JWT_SECRET`, database credentials and the model API key are runtime settings. The one-click local runtime generates database and JWT secrets outside the repository.
