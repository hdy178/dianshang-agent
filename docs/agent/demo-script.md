# Ten-Minute Demo Script

## 1. Start

Set `JAVA_HOME` to JDK 17, then run `scripts/start-agent-local.ps1`. With no `DASHSCOPE_API_KEY`, the backend selects `local,agent-mock`. Start the web workbench with `pnpm --dir mall-agent-web dev`.

## 2. Recommendation

Open `/agent` and submit: `预算 7000，推荐适合 Java 和 AI 应用开发的笔记本，至少 32GB 内存。`

Show the streamed response, product cards, comparison table and the `searchProducts`, `getProductDetails` and `compareProducts` audit entries. Point out that card data comes from tools rather than model prose.

## 3. Safe Cart Action

Ask to add the recommended item to the cart. Show the pending action, expiry and separate Confirm/Cancel controls. Confirm once, then repeat the confirm request and show the replayed receipt instead of a second mutation.

## 4. Recovery

Use the Playwright disconnect scenario or interrupt a stream. Show that existing text remains, then select Recover. The client sends `Last-Event-ID` and applies only the missing suffix.

## 5. Operations

Open the generated evaluation report at `mall-agent/target/site/agent-eval/index.html`: 60 cases, 100% deterministic tool selection, 100% deterministic hard constraints, zero hallucinated product IDs and zero unconfirmed writes.

Show `document/docker/docker-compose-agent.yml` and the Grafana dashboard. Explain member/IP limits, Redis fallback, model/tool circuits, first-token/total latency, token, degraded and confirmation metrics.

## 6. Close

State the boundary precisely: normal CI is deterministic and keyless; production Qwen access is environment-configured and should be smoke-tested separately. The reference Compose deployment is an operational template, not evidence of a live production rollout.
