# Mall 智能导购 Agent 实施计划索引

> 本索引只定义执行顺序。每个子计划都是可独立评审、可测试、可提交的交付单元。

> 根 POM 默认 `skipTests=true`；索引及子计划中的 Maven 测试命令统一显式传入 `-DskipTests=false`。

## 执行顺序

1. [后端核心计划](./2026-08-08-mall-shopping-agent-backend.md)：建立 `mall-agent` 模块、领域模型、持久化、Spring AI 编排、工具和 SSE API。
2. [商城集成计划](./2026-08-08-mall-shopping-agent-portal-integration.md)：由 `mall-portal` 实现领域端口、JWT 会员绑定、购物车确认及 `local` 运行配置。
3. [前端工作台计划](./2026-08-08-mall-shopping-agent-web.md)：实现 Vue 3 企业级工作台、流式事件、商品对比和确认交互。
4. [质量与交付计划](./2026-08-08-mall-shopping-agent-quality-delivery.md)：补齐韧性、指标、评测、CI、Docker、文档和简历材料。

## 依赖关系

```text
后端核心
   |
   +----> 商城集成 ----> 质量与交付
   |
   +----> 前端工作台 --> 质量与交付
```

商城集成与前端工作台可在后端核心 API 契约冻结后并行执行。质量与交付必须在前三份计划通过各自测试后开始。

## 完成定义

- 四份计划的所有复选项完成。
- `mvn -DskipTests=false -pl mall-agent,mall-portal -am test` 通过。
- `pnpm --dir mall-agent-web test`、`typecheck`、`build` 和 Playwright E2E 通过。
- 固定 Agent 评测达到设计文档阈值。
- 全仓库密钥扫描、依赖漏洞检查和 `git diff --check` 通过。
- README 能让面试官在十分钟内理解、启动和演示项目。
