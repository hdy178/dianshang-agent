# Agent API

All endpoints are under `/agent`. Member identity is taken from the authenticated Portal security context; request bodies never accept `memberId`.

Normal JSON responses use the existing `CommonResult<T>` envelope. Errors use a stable `code`, a safe `message` and a `traceId`. Internal exception messages and stack traces are not returned.

## Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/agent/conversations` | Create a conversation; body `{ "title": "..." }` |
| `GET` | `/agent/conversations?page=0&size=20` | List the current member's conversations |
| `GET` | `/agent/conversations/{id}` | Read one owner-scoped conversation and messages |
| `DELETE` | `/agent/conversations/{id}` | Soft-delete one owner-scoped conversation |
| `POST` | `/agent/conversations/{id}/messages` | Start a turn and stream SSE; body `{ "content": "..." }` |
| `GET` | `/agent/conversations/{id}/messages/{messageId}/events` | Replay persisted SSE after `Last-Event-ID` |
| `POST` | `/agent/actions/{actionId}/confirm` | Confirm one owner-scoped pending cart action |
| `POST` | `/agent/actions/{actionId}/cancel` | Cancel one owner-scoped pending action |
| `PUT` | `/agent/preferences/consent` | Enable/disable consented shopping preferences |
| `DELETE` | `/agent/preferences` | Delete consent and stored preferences |
| `POST` | `/agent/messages/{messageId}/feedback` | Submit allowlisted feedback and optional evaluation ID |

## SSE Contract

Each event has an SSE `id`, an event name and JSON data containing `type`, `sequence`, `traceId`, `conversationId`, `messageId` and `occurredAt`.

| Event | Important fields |
| --- | --- |
| `message.started` | execution status |
| `message.delta` | text `delta` |
| `tool.started` | tool name and audit call ID |
| `tool.completed` | tool name, duration and result count |
| `tool.failed` | tool name, duration and stable error code |
| `artifact.product-cards` | reduced product card array |
| `artifact.comparison` | versioned comparison projection |
| `action.required` | pending action ID, item IDs, quantity and expiry |
| `message.completed` | total latency and token usage |
| `message.failed` | stable error code |

Clients must ignore duplicate/regressing IDs, persist the latest accepted ID and replay after interruption. They must not concatenate a replayed event that has already been applied.

## Validation And Errors

Conversation titles are limited to 120 characters and messages to 2,000 characters. Unknown JSON fields are rejected. Product/tool inputs have explicit size and positive-number constraints.

Representative error codes include `AUTHENTICATION_REQUIRED`, `CONVERSATION_NOT_FOUND`, `INVALID_LAST_EVENT_ID`, `AGENT_BUSY`, `TURN_TIMEOUT`, `MODEL_TIMEOUT`, `MODEL_CIRCUIT_OPEN`, `TOOL_TIMEOUT`, `TOOL_CIRCUIT_OPEN`, `ACTION_EXPIRED`, `ACTION_ALREADY_EXECUTED` and `CART_EXECUTION_FAILED`.

Rate-limited requests return HTTP `429` and `Retry-After: 60`. The web client keeps pending actions retryable and displays only the stable public message and trace ID.
