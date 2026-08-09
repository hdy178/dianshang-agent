# Mall Shopping Agent Architecture

## System Boundary

The Agent is an additive bounded context inside the existing mall monolith. It does not bypass Portal identity, catalog, promotion or cart ownership rules.

| Module | Responsibility |
| --- | --- |
| `mall-agent` | Agent API, orchestration, tool policy, pending actions, audit persistence, resilience and evaluation |
| `mall-portal` | Authenticated identity and production adapters for catalog, promotion, preference cache and cart |
| `mall-agent-web` | Vue workbench, SSE protocol client, artifacts, tool trace and explicit action confirmation |
| MySQL | Conversations, messages, events, tool audits, feedback, pending actions and idempotent receipts |
| Redis | Distributed request limits and preference cache; connectivity failures use explicit local fallback metrics |

```mermaid
flowchart LR
    UI["Vue Agent workbench"] -->|"REST + SSE"| API["mall-agent API"]
    API --> ORCH["AgentOrchestrator"]
    ORCH --> MODEL["Qwen-compatible ChatModel"]
    ORCH --> TOOLS["Six validated shopping tools"]
    TOOLS --> PORTAL["mall-portal adapters"]
    PORTAL --> COMMERCE["Catalog, promotion, preference, cart"]
    ORCH --> AUDIT["JDBC audit and event store"]
    API --> LIMIT["Member and IP rate limits"]
    LIMIT --> REDIS["Redis with measured local fallback"]
```

## Tool Flow

The model receives product facts only through registered tools. Every input is schema validated, every output is reduced before being returned to the model, and every call has a start/success/failure audit record. Turns for the same conversation are serialized through completion by a fair in-process gate plus a MySQL-backed, owner-scoped expiring lease, so multiple application instances cannot build a prompt from a pending assistant message. Different conversations still execute concurrently.

```mermaid
sequenceDiagram
    participant U as Authenticated member
    participant A as Agent API
    participant O as Orchestrator
    participant M as ChatModel
    participant T as Shopping tool
    participant P as Portal adapter
    U->>A: POST message
    A->>O: memberId from trusted security context
    O-->>U: message.started
    O->>M: prompt + validated tool schemas
    M-->>O: tool call
    O-->>U: tool.started
    O->>T: validated arguments
    T->>P: owner-scoped commerce operation
    P-->>T: authoritative result
    T-->>O: reduced structured result
    O-->>U: tool.completed + artifact
    O->>M: tool response
    M-->>O: final response
    O-->>U: message.completed
```

## SSE Delivery

Events are persisted before delivery and carry a monotonically increasing sequence. A live disconnect replays only the missing suffix. After a browser reload, the client rebuilds the response from event zero because it intentionally stores only the conversation/message checkpoint, not generated text. Duplicate or regressing event IDs are ignored.

Terminal events are `message.completed` and `message.failed`. A disconnected browser does not cancel server execution; it can request `GET /agent/conversations/{conversationId}/messages/{messageId}/events` with `Last-Event-ID`, or omit that header to replay from the beginning.

## Pending Action State

`prepareAddToCart` never writes the cart. It creates an owner-scoped, expiring action and returns it to the UI for a separate authenticated confirmation request. The production cart adapter reserves the idempotency receipt, then revalidates authoritative product publication/deletion state, SKU ownership and unlocked stock, including the member's existing quantity for that product and SKU, in the same transaction before mutation. Receipt replay bypasses revalidation and never repeats the cart write.

Conversation selection calls `GET /agent/actions/pending?conversationId={id}`. This owner-scoped query is the authority after refresh or navigation; historical `action.required` snapshots are never treated as current state.

```mermaid
stateDiagram-v2
    [*] --> PENDING: prepareAddToCart
    PENDING --> CLAIMED: confirm and ownership check
    CLAIMED --> EXECUTED: cart receipt committed
    CLAIMED --> PENDING: upstream failure recorded
    PENDING --> CANCELLED: explicit cancel
    PENDING --> EXPIRED: TTL elapsed
    EXECUTED --> EXECUTED: idempotent replay
    CANCELLED --> [*]
    EXPIRED --> [*]
```

## Runtime Profiles

| Profile | Model | Storage and dependencies | Intended use |
| --- | --- | --- | --- |
| `local,agent-mock` | Deterministic local model | H2; no Docker, Redis or external key | Evaluation and demos |
| `local` with `DASHSCOPE_API_KEY` | Qwen-compatible endpoint | H2 plus real model | Credentialed local smoke test |
| `prod` | Qwen-compatible endpoint | MySQL, Redis and Portal commerce adapters | Production reference |

Timeouts are enforced by bounded executors and dependency cancellation. Resilience4j opens separate model and tool circuits. The Servlet security chain applies rate limiting after JWT authentication, using the trusted member identity and remote address. The reference defaults are a 45-second turn budget, 3-second tool timeout, 20 requests/member/minute and 60 requests/IP/minute.
