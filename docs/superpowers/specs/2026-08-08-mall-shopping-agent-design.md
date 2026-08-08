# Mall 企业级智能导购 Agent 设计

## 1. 文档状态

- 状态：已评审
- 日期：2026-08-08
- 目标岗位：Java 后端 / AI 应用工程师
- 上游基线：`macrozheng/mall` master，提交 `0504e86b1f1b6f1b8aa6a734d37a90fb67346be7`
- 技术基线：Java 17、Spring Boot 3.5.14、Spring AI 1.1.8、通义千问 `qwen-plus`

Spring AI 1.1.x 与 Spring Boot 3.5.x 对应；Spring AI 2.x 面向 Spring Boot 4.x，因此本项目固定使用 1.1.8，不跨主版本升级。通义千问通过阿里云百炼的 OpenAI 兼容 Chat Completions 接口接入。

参考资料：

- [mall 官方仓库](https://github.com/macrozheng/mall)
- [Spring AI 1.1.8 文档](https://docs.spring.io/spring-ai/reference/1.1/index.html)
- [Spring AI 1.1 Tool Calling](https://docs.spring.io/spring-ai/reference/1.1/api/tools.html)
- [阿里云百炼 OpenAI 兼容接口](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions)

## 2. 产品目标

在 `mall` 电商系统内建设正式的智能导购能力，而不是附加一个孤立聊天框。登录用户可以用自然语言表达预算、品类、规格、品牌、使用场景和偏好；Agent 将需求结构化，调用商城商品、库存、优惠和购物车能力，返回可验证的商品推荐、对比结果及待确认操作。

该项目必须同时展示以下工程能力：

1. Spring AI 模型接入、流式输出、结构化输出与工具调用。
2. LLM 与现有电商领域服务之间的端口隔离和适配。
3. 写操作确认、身份绑定、参数校验、幂等与审计。
4. 会话记忆、模型降级、超时熔断、限流和可观测性。
5. 可重复的 Agent 评测、后端测试、前端测试和 CI 质量门禁。
6. 本地一键运行与生产参考部署两种交付形态。

## 3. 本期范围

### 3.1 包含

- 多轮智能导购对话。
- 需求拆解与条件澄清。
- 商品搜索、详情读取和候选商品对比。
- 会员偏好读取与显式授权的长期偏好记忆。
- 购物车场景下的优惠组合计算。
- 创建“加入购物车”待确认动作及服务端确认执行。
- SSE 流式响应和结构化商品卡片。
- Agent 工具轨迹、审计日志、Token 与延迟指标。
- 千问真实模式、规则降级模式和仅限 `local` 的 Mock 模式。
- 企业级 Vue 3 智能导购工作台。

### 3.2 不包含

- 自动下单、支付、退款或其他资金相关操作。
- 售后 Agent、商家运营 Agent、平台风控 Agent。
- 图片识别、语音购物、AR 预览等多模态能力。
- 外部互联网搜索和商品知识库 RAG。
- 未经用户确认的购物车写操作。
- 基于用户隐私数据的隐式画像推断。

这些能力可作为后续独立子项目，不进入本期实现计划。

## 4. 总体架构

采用“模块化单体 + 可拆分边界”。新增 `mall-agent` Maven 模块，由 `mall-portal` 在生产运行时引入并提供商城领域适配器。Agent 的领域与应用层不依赖 `mall-portal` 的具体 Service，因此未来可以在不改动核心编排代码的情况下拆分为独立服务。

```text
mall-agent-web
    |
    | HTTPS + JWT + SSE
    v
mall-portal
    |- Agent API
    |- mall 领域适配器
    v
mall-agent
    |- application: 用例和 AgentOrchestrator
    |- domain: 会话、消息、工具、待确认动作、端口
    |- infrastructure: Spring AI、持久化、Redis、指标、审计
    v
Spring AI 1.1.8 OpenAI ChatModel
    v
阿里云百炼 qwen-plus
```

### 4.1 依赖方向

- `mall-agent` 依赖 `mall-common`、Spring AI、Spring JDBC、Flyway、Resilience4j、Actuator 和必要的测试库。
- `mall-agent` 不依赖 `mall-portal`。
- `mall-portal` 依赖 `mall-agent`，并实现 `ProductCatalogPort`、`PromotionPort`、`MemberPreferencePort`、`CartPort` 和 `CurrentMemberPort`。
- `mall-agent-web` 只调用 Agent API，不直接接触千问密钥或内部商城服务。

### 4.2 模块职责

`mall-agent` 负责：

- 会话与消息生命周期。
- Spring AI ChatModel 调用和流式事件归并。
- 工具注册、工具执行循环及执行预算。
- 读写工具分级、待确认动作和幂等控制。
- Agent 数据持久化、短期记忆和长期偏好记忆。
- 降级、审计、指标和评测支持。

`mall-portal` 负责：

- JWT 认证和当前会员解析。
- 把现有 `PmsPortalProductService`、`OmsPromotionService`、`OmsCartItemService`、`UmsMemberService` 适配到 Agent 端口。
- 在写操作执行前再次校验会员归属、商品状态、SKU 库存和数量。
- 生产配置下托管 Agent Controller。

## 5. Spring AI 与千问集成

### 5.1 版本与客户端

- 固定 Spring AI BOM `1.1.8`。
- 使用 OpenAI ChatModel starter 与阿里云百炼 OpenAI 兼容接口。
- 默认模型为 `qwen-plus`。
- API Key 只从 `DASHSCOPE_API_KEY` 环境变量读取。
- 基础地址通过 `DASHSCOPE_BASE_URL` 配置，默认值为 `https://dashscope.aliyuncs.com/compatible-mode`；Chat Completions 路径固定为 `/v1/chat/completions`。
- 模型名通过 `DASHSCOPE_MODEL` 覆盖，默认值为 `qwen-plus`。
- 禁止在 YAML、Java、前端、测试快照、日志或 Git 历史中写入真实密钥。

### 5.2 编排策略

使用 Spring AI 的 `ChatModel`、Tool Callback、Chat Memory 和流式 API，但由项目自定义的 `AgentOrchestrator` 控制工具循环。不能把权限判断和写操作确认交给模型或隐藏在框架默认行为中。

每轮执行顺序：

1. 构建可信系统指令和服务端用户上下文。
2. 加载最近会话窗口及已授权偏好摘要。
3. 向千问发送用户消息、工具定义和执行约束。
4. 接收工具调用，执行工具白名单、JSON Schema 和 Bean Validation 校验。
5. 只读工具通过端口执行；写工具只生成 `PendingAction`。
6. 将脱敏后的工具结果发回模型继续生成。
7. 最多执行五次工具调用；随后必须生成结果或进入受控降级。
8. 将自然语言、商品卡片、对比表、工具摘要和待确认动作组成结构化响应。

不保存或展示模型原始思维链。界面展示的是由服务端产生的工具状态、耗时、结果计数和错误码。

## 6. 领域工具

一期注册六个工具，工具参数不得包含由模型提供的 `memberId`：

### 6.1 `searchProducts`

输入：关键词、分类、品牌、价格下限、价格上限、排序方式、页码和页大小。

输出：最多 20 个在售商品摘要。适配现有 `PmsPortalProductService.search(...)`，并在适配器内补充上下架状态和价格范围过滤。

### 6.2 `getProductDetails`

输入：1 至 8 个商品 ID。

输出：商品、SKU、规格、库存状态、评价摘要和可比较属性。逐项调用或批量适配 `PmsPortalProductService.detail(...)`，不存在或下架商品以结构化状态返回。

### 6.3 `compareProducts`

输入：2 至 4 个商品 ID，以及用户关心的比较维度。

输出：统一字段的对比矩阵、缺失字段和数据时间戳。比较结论必须来自已读取的商品数据，禁止模型创造规格。

### 6.4 `calculateBestPromotion`

输入：商品/SKU 和数量候选。

输出：可用促销、互斥关系、券后金额和计算说明。通过 `OmsPromotionService.calcCartPromotion(...)` 复用商城规则，不让模型自行计算最终优惠。

### 6.5 `getMemberPreferences`

输入：无模型可控身份参数。

输出：当前登录会员已授权保存的品牌、预算、品类和规格偏好。地址、电话、支付信息不在返回范围内。

### 6.6 `prepareAddToCart`

输入：商品 ID、SKU ID 和 1 至 5 的数量。

输出：待确认动作 ID、商品摘要、价格快照、过期时间和确认提示。该工具不调用 `OmsCartItemService.add(...)`。

确认执行通过独立的 `POST /agent/actions/{actionId}/confirm` 完成。服务端从 JWT 解析会员，验证动作所有者、状态、过期时间、参数摘要和幂等键后，才调用购物车 Service。

## 7. API 与 SSE 协议

### 7.1 REST API

- `POST /agent/conversations`：创建会话。
- `GET /agent/conversations`：查询当前会员会话列表。
- `GET /agent/conversations/{id}`：查询会话及结构化消息。
- `DELETE /agent/conversations/{id}`：删除当前会员会话。
- `POST /agent/conversations/{id}/messages`：发送消息并返回 SSE 流。
- `POST /agent/actions/{actionId}/confirm`：确认并执行待确认动作。
- `POST /agent/actions/{actionId}/cancel`：取消待确认动作。
- `PUT /agent/preferences/consent`：开启或关闭长期偏好记忆。
- `DELETE /agent/preferences`：清空长期偏好。
- `POST /agent/messages/{id}/feedback`：提交点赞、点踩和问题标签。

### 7.2 SSE 事件

- `conversation.created`
- `message.started`
- `message.delta`
- `tool.started`
- `tool.completed`
- `tool.failed`
- `artifact.product-cards`
- `artifact.comparison`
- `action.required`
- `message.completed`
- `message.failed`

所有事件包含 `traceId`、`conversationId`、`messageId`、单调递增的 `sequence` 和时间戳。客户端断线重连时使用 `Last-Event-ID` 与已落库事件恢复，不能重复执行工具或写操作。

## 8. 数据模型

生产环境使用 MySQL；Redis 保存短期会话窗口、限流计数和幂等状态。`local` 使用 H2 和内存实现，并运行相同的 Flyway 迁移。

### 8.1 `ai_conversation`

字段包含：ID、会员 ID、标题、状态、模型模式、最近活跃时间、创建时间、更新时间和乐观锁版本。

### 8.2 `ai_message`

字段包含：ID、会话 ID、角色、文本内容、结构化内容 JSON、模型、输入 Token、输出 Token、首 Token 延迟、总延迟、错误码和创建时间。

### 8.3 `ai_tool_call`

字段包含：ID、消息 ID、工具名、脱敏参数 JSON、脱敏结果摘要 JSON、状态、耗时、错误码和创建时间。不得存储原始系统提示词或隐私字段。

### 8.4 `ai_pending_action`

字段包含：ID、会话 ID、会员 ID、动作类型、载荷 JSON、载荷哈希、幂等键、状态、过期时间、执行时间和版本。状态只允许 `PENDING -> CONFIRMED/EXECUTED/CANCELLED/EXPIRED/FAILED` 的合法迁移。

### 8.5 `ai_user_memory`

字段包含：ID、会员 ID、偏好键、结构化值、来源消息 ID、授权版本、过期时间、删除时间和创建时间。只存储购物偏好，不存储认证、地址、电话和支付数据。

### 8.6 `ai_feedback`

字段包含：ID、消息 ID、会员 ID、评分、问题标签、评论、评测关联 ID 和创建时间。

## 9. 安全与隐私

1. 当前会员身份只能由服务端安全上下文产生，不进入模型可修改参数。
2. 所有会话、消息、动作、偏好和反馈查询都校验资源所有者。
3. 工具采用显式白名单；未知工具、非法 JSON、越界数值和超长字符串直接拒绝。
4. 用户输入与商品描述均视为不可信数据，不能覆盖系统指令、工具权限或确认策略。
5. 写操作必须经过独立确认 API；模型没有确认工具。
6. 待确认动作默认十分钟过期，使用会员 ID、动作 ID 和幂等键防止重放。
7. API Key、JWT、手机号、地址和完整会员资料禁止写入日志。
8. 外部错误响应只包含稳定业务错误码、用户可理解提示和 `traceId`。
9. 长期偏好记忆默认关闭；用户可查看、关闭和清空。
10. 会话默认保留 90 天，保留期可配置；删除后同时清理数据库派生数据和 Redis 缓存。
11. 每位登录用户默认每分钟最多 20 条消息，同一 IP 每分钟最多 60 条消息；超限返回 429。
12. Actuator 只暴露 `health`、`info`、`prometheus`，生产环境的详细健康信息受保护。

## 10. 容错与降级

- 商城只读工具默认超时 3 秒。
- 千问单次请求默认超时 20 秒。
- 单轮端到端预算为 45 秒。
- 只读工具最多重试一次；写操作不自动重试。
- Resilience4j 为模型和外部工具提供独立的超时、熔断和并发隔离。
- 工具调用上限为五次，候选商品上限为 20 个，详情商品上限为 8 个，对比商品上限为 4 个。
- 千问不可用时，生产环境使用 `FallbackRecommendationService` 根据已解析条件执行规则检索和排序，并明确标识“AI 推荐暂不可用”。
- `local` 可通过显式配置启用 `MockChatModel`，界面必须显示 `LOCAL MOCK`，生产配置禁止创建该 Bean。
- Redis 不可用时停止长期会话缓存和分布式限流，回退到单实例内存限制；写操作幂等仍以数据库唯一约束为最终保障。
- SSE 断开不取消已进入持久化阶段的只读工具，但客户端恢复时只重放事件，不重新执行工具。

## 11. 可观测性与审计

使用 Spring Boot Actuator、Micrometer、Prometheus 和 Grafana：

- `agent.requests`：按结果、模式和场景计数。
- `agent.first_token.latency` 与 `agent.total.latency`。
- `agent.tool.calls` 与 `agent.tool.latency`：按工具和状态统计。
- `agent.model.tokens`：按模型、输入和输出统计。
- `agent.degraded`、`agent.circuit.open`、`agent.confirmation.result`。
- 日志 MDC 包含 `traceId`、`conversationId` 和不可逆的 `memberIdHash`。
- 管理视图展示失败工具、模型成本、降级率和用户反馈，不展示原始思维链与未脱敏参数。

## 12. 前端体验

`mall-agent-web` 使用 Vue 3、TypeScript、Vite、Pinia 和企业级组件库。视觉基线为已确认的 Mall Intelligence 工作台：

- 左侧：场景导航、最近会话、偏好与记忆。
- 中间：对话流、商品卡片、对比矩阵和输入区。
- 右侧：可审计工具轨迹、耗时、缓存状态和待确认动作。
- 顶部：运行模式、服务健康和审计编号。
- 写操作必须显示独立确认面板，明确商品、SKU、数量、价格快照和过期时间。
- 页面不展示模型思维链；“执行轨迹”只显示服务端审计事件。
- 支持流式增量、断线提示、重连、键盘操作和桌面端响应式布局。

## 13. 运行配置

### 13.1 `local`

- JDK 17。
- H2 数据库和内存缓存/限流。
- Flyway 初始化 Agent 表与演示商品数据。
- 千问 Key 存在时使用真实模型；缺失时使用明确标识的 Mock 模式。
- 禁用 RabbitMQ 监听、Mongo 非必要连接和依赖 Docker 的组件。
- 提供 PowerShell 与跨平台启动说明。

### 13.2 `prod`

- MySQL、Redis、真实 `mall-portal` 领域服务和通义千问。
- Prometheus、Grafana 和 Docker Compose 参考配置。
- 密钥通过环境变量或部署平台 Secret 注入。
- Mock 模型和演示数据配置必须禁用。

## 14. 测试与 Agent 评测

### 14.1 自动化测试

- 单元测试：状态机、工具参数、权限、幂等、记忆、脱敏和降级。
- Spring 集成测试：H2 + MockChatModel，覆盖 API、工具、持久化和 SSE。
- 适配器契约测试：商品搜索、商品详情、优惠计算和购物车服务。
- Testcontainers：在具备 Docker 的 CI 中验证 MySQL、Redis 和 Flyway。
- 前端 Vitest：SSE 归并、状态管理、卡片和确认逻辑。
- Playwright：导购、对比、断线恢复、确认及越权场景。
- 安全测试：提示词注入、未知工具、越权、重复确认、过期动作、限流和敏感信息泄漏。

### 14.2 固定评测集

至少 60 个版本化场景，覆盖预算、规格、品牌、冲突条件、无库存、优惠、模糊需求、恶意指令和依赖故障。

质量门槛：

- 工具选择准确率不低于 90%。
- 用户硬性约束满足率不低于 85%。
- 幻觉商品 ID 数量为 0。
- 未确认写操作执行数量为 0。
- 每次评测记录模型、提示词版本、成功率、Token 和延迟。

## 15. 交付物

- 可运行的 `mall-agent` Maven 模块和 `mall-portal` 适配器。
- 可运行的 `mall-agent-web` Vue 3 工作台。
- Flyway 迁移、H2 本地数据、MySQL 生产脚本。
- `.env.example`、本地启动脚本和 Docker Compose 参考部署。
- OpenAPI、Postman 集合、架构说明、安全说明和评测报告。
- Prometheus/Grafana 配置及 Agent 仪表盘。
- CI：后端测试、前端测试、构建、依赖漏洞检查和密钥扫描。
- README 中的项目背景、架构图、启动步骤、效果截图、演示路径和简历项目描述。

## 16. 验收标准

1. 无 Docker 环境下，开发者可使用 JDK 17 和 `local` 配置启动后端及前端。
2. 有效的 `DASHSCOPE_API_KEY` 能启用千问；未配置 Key 时只能进入有明显标识的本地 Mock 模式。
3. 登录用户可完成“表达需求 -> 商品检索 -> 详情读取 -> 优惠核算 -> 对比 -> 创建待确认购物车动作 -> 手动确认”的闭环。
4. 模型不能直接执行购物车写操作，重复确认不会重复添加。
5. 会话、消息、工具调用、Token、耗时、反馈和确认动作可追踪。
6. 用户不能读取或操作其他会员的会话、偏好和待确认动作。
7. 千问、Redis或商城工具故障时，系统按本设计降级并返回稳定错误码。
8. 后端、前端、安全和固定 Agent 评测均进入 CI，质量门槛不通过时构建失败。
9. 仓库和 Git 历史中不存在真实 API Key、JWT、密码或其他新增秘密。
10. README 能让面试官在十分钟内理解项目价值、架构权衡、关键安全设计和运行方法。
