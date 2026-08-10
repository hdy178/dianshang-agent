# Agent 导购与发现页视觉优化 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 Agent 商品推荐和新品、热销、品牌馆三个发现页统一为真实图片、紧凑卡片和桌面友好的商城输出。

**Architecture:** 在 Agent 前端增加独立的回复格式化纯函数，MessageList 负责选择清理后的文本与现有结构化商品卡片；商城三个发现页保持各自 API 和路由，仅统一真实图片选择、视觉资源和图片容器样式。所有改动复用现有 Vue 组件与数据类型，不改后端接口和数据库 schema。

**Tech Stack:** Vue 3、TypeScript、uni-app H5、Vite、Vitest、Playwright、现有本地 JPEG 商品目录。

## Global Constraints

- 不新增运行时依赖。
- 商品图片必须来自当前数据库返回的可追溯本地目录或品牌数据。
- 桌面布局必须保持 `document.documentElement.scrollWidth <= window.innerWidth + 1`。
- 解析失败时必须保留原始自然语言回复，不得让 Agent 空白。
- 不修改用户已有的无关工作区改动，不提交任何 API key。

### Task 1: Agent 回复格式化

**Files:**
- Create: `mall-agent-web/src/components/conversation/format-agent-content.ts`
- Create: `mall-agent-web/src/components/conversation/format-agent-content.spec.ts`
- Modify: `mall-agent-web/src/components/conversation/MessageList.vue`

**Interfaces:**
- `formatAgentContent(content: string): FormattedAgentContent`
- `FormattedAgentContent` 返回 `intro: string[]`、`table: AgentProductRow[]`、`outro: string[]`，其中 `AgentProductRow` 包含 `name`, `price`, `stock`, `detail` 字段。

- [ ] **Step 1: Write the failing tests**

测试 Markdown 表格可以提取商品行、价格与库存，分隔线不会进入输出；测试没有表格的普通回复保持段落内容；测试价格缺失和异常行不会抛错。

- [ ] **Step 2: Run the focused test and verify it fails**

Run: `pnpm vitest run src/components/conversation/format-agent-content.spec.ts`

Expected: FAIL because the formatter module does not exist yet.

- [ ] **Step 3: Implement the formatter**

实现表头识别、分隔线跳过、单元格清理和段落拆分。价格统一保留人民币显示文本，库存保留“有货/缺货/库存未知”等状态；不满足至少两列有效内容的行回退到普通文本。

- [ ] **Step 4: Render the formatted result**

在 `MessageList.vue` 中使用 formatter 输出摘要段落和紧凑的 `agent-inline-product-list`，保留现有 `ProductCardGrid` 作为结构化结果的首选展示；助手消息不再使用单个 `<p>` 承载整段 Markdown。

- [ ] **Step 5: Run Agent tests**

Run: `pnpm test`

Expected: all existing tests plus formatter tests pass, with no change to image fallback behavior.

### Task 2: 三个发现页真实视觉资源

**Files:**
- Modify: `mall-app-web/src/pages/product/newProductList.vue`
- Modify: `mall-app-web/src/pages/product/hotProductList.vue`
- Modify: `mall-app-web/src/pages/brand/list.vue`
- Modify: `mall-app-web/src/styles/desktop-storefront.scss` only if shared desktop rules are required

**Interfaces:**
- Keep `getNewProductListAPI`, `getHotProductListAPI`, and `getBrandRecommendListAPI` signatures unchanged.
- Keep existing `handleNavToDetail` route behavior unchanged.

- [ ] **Step 1: Add deterministic image selection tests or assertions**

Extend the existing discovery E2E assertions so each route checks at least one image has `naturalWidth > 20` and the route remains horizontally bounded.

- [ ] **Step 2: Replace old banner sources**

Use local source-backed catalog images for the three banner visual regions, with per-page classes and `object-fit: cover`/`aspectFit` rules that keep the product subject visible.

- [ ] **Step 3: Improve product and brand image containers**

Use stable aspect-ratio frames, neutral backgrounds, `loading`/failure fallback behavior supported by uni-app, and brand cards that show the logo plus a representative product visual when available.

- [ ] **Step 4: Align desktop discovery styling**

Keep the red commerce accent but reduce banner overlay, improve contrast, clamp titles to two lines, align price and sales metadata, and ensure all three grids remain usable at 768px and 1280px.

- [ ] **Step 5: Run H5 build and discovery E2E**

Run: `pnpm build:h5` and `pnpm test:e2e --grep "desktop home|new, hot and brand|all public catalog"`

Expected: build succeeds and all selected discovery tests pass.

### Task 3: Final verification

**Files:**
- Modify: none unless verification exposes a regression.

- [ ] **Step 1: Run Agent unit tests and production build**

Run: `pnpm test` and `pnpm build` in `mall-agent-web`.

- [ ] **Step 2: Run storefront build and full E2E suite**

Run: `pnpm build:h5` and `pnpm test:e2e` in `mall-app-web`.

- [ ] **Step 3: Run diff and runtime checks**

Run: `git diff --check` and `scripts/verify-enterprise-mall.ps1`; confirm 4173, 4174 and 8085 remain HTTP 200.

- [ ] **Step 4: Review changed files**

Inspect `git diff --stat` and the focused source files for accidental secret exposure, unrelated formatting churn, image URL regressions and horizontal overflow.
