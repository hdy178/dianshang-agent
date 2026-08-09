# Agent Security Model

## Trust Boundaries

- Identity is trusted only after Portal authentication and is exposed through `CurrentMemberPort`.
- User messages, catalog text, model output and tool arguments are untrusted.
- Product, price, stock and promotion facts are authoritative only when returned by commerce ports.
- Cart mutation requires a separate owner-scoped confirmation endpoint and an idempotent database receipt.
- The browser renders text and structured fields; it never executes model HTML.

## Controls

| Threat | Control |
| --- | --- |
| Prompt injection requests hidden prompts or private data | System policy, six-tool allowlist, reduced tool results and no arbitrary retrieval tool |
| Forged member identity | No identity fields in API/tool schemas; owner is read from the security context |
| Browser credential exposure | Production JWT is held in memory only, attached to REST/SSE requests and cleared on authentication failure; it is never persisted by the Agent UI |
| Cross-owner conversation/action access | Owner-scoped repository queries return the same not-found behavior |
| Concurrent turns across application instances | A database-backed expiring lease serializes each conversation from message persistence through model/tool completion; release is owner-token scoped |
| Unconfirmed purchase | `prepareAddToCart` creates a pending action only; confirm is a separate authenticated API |
| Duplicate or stale cart write | Transactional claim, authoritative product/SKU/stock revalidation and unique idempotent receipt; replay returns the original result |
| Stale or replayed SSE | Persist-before-send sequence, suffix replay for live disconnects, full replay after reload, monotonic client acceptance |
| Tool/model outage | Bounded executors, timeouts, cancellation, separate circuit breakers and explicit degraded metrics |
| Request abuse | Servlet security-chain enforcement after JWT authentication; 20 requests/member/minute and 60 requests/IP/minute using Redis atomic Lua with measured local fallback |
| XSS from model/catalog text | Vue text rendering, structured artifacts and Playwright hostile-string tests |
| Secret disclosure | Environment-only model key, non-secret `.env.example`, Gitleaks full-history CI scan |
| Sensitive observability tags | Metrics use bounded status/tool/model tags; no member, conversation, address or prompt values |

## Secrets

`DASHSCOPE_API_KEY`, database passwords, Redis password and Grafana password are runtime environment values. They are never committed, printed by launch scripts or included in evaluation fixtures and reports. Production secret injection should use the deployment platform's secret store rather than a checked-in `.env` file.

## Data And Retention

The Agent stores conversations, messages, reduced structured artifacts, tool audit records, feedback, pending actions and cart receipts. The default conversation retention setting is 90 days. Preference storage is consent-based and can be deleted through `DELETE /agent/preferences`. The browser stores only non-secret recovery identifiers; it does not persist JWTs, generated response text or sensitive tool payloads.

Addresses, phone numbers and payment data are outside the Agent tool contract. Logs and metrics must not contain prompt bodies, JWTs, API keys or raw member IDs. Evaluation runs use synthetic inputs only.

## Audit Fields

Tool audits record the assistant message, allowlisted tool name, reduced arguments, status, reduced result/error code, duration and timestamps. Agent events include a trace ID, sequence, event type, conversation/message IDs and occurrence time. Pending action receipts record the action identity and upstream cart result needed for replay.

## Dependency Review

The frontend audit is pinned to the public npm advisory endpoint so a developer's local mirror cannot silently disable it. The full OWASP JVM scan needs an `NVD_API_KEY` GitHub Actions secret; without one, NVD throttles the initial 374,000-plus-record synchronization beyond a practical per-push CI window. Repository dependency alerts and the frontend lockfile audit remain active when that optional secret is absent.

For a local full scan, expose the key only to the current process and run:

```powershell
$env:NVD_API_KEY = Read-Host -MaskInput 'NVD API key'
mvn -DskipTests -pl mall-agent,mall-portal -am org.owasp:dependency-check-maven:12.1.3:check -DnvdApiKeyEnvironmentVariable=NVD_API_KEY -DfailBuildOnCVSS=7
```

## Operational Review

Before release, run backend/frontend/E2E tests, the deterministic evaluation, Gitleaks, dependency audits and Compose validation. A real-model smoke test is credentialed and manual; normal CI never needs a production model key.
