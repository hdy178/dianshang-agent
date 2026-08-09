# Web Task 3 implementation report

## Outcome

Task 3 is implemented within `mall-agent-web`: the workbench renders allowlisted product cards, the versioned `v1` comparison projection, live/current artifacts, hydrated historical artifacts, actual server tool telemetry and actual token usage. The prior trace placeholder is replaced while retaining the Task 2 responsive modal drawer and keyboard/focus behavior.

The implementation does not add cart confirmation, reconnect/session storage, Playwright routes, backend APIs or quality-plan work.

## TDD checkpoints

- RED commit: `f4348d0` — `test(web): define structured artifact and trace behavior`
  - Valid compile RED: `ProductCardGrid.vue`, `ProductComparison.vue` and `AgentTracePanel.vue` did not exist.
  - Valid behavior RED: `ToolRun` had no frozen SSE timestamps, historical `structuredContent` was not hydrated, and the workbench did not mount artifacts/trace.
  - Existing focused coverage remained healthy: 28 related tests passed while the intended Task 3 cases failed.
- GREEN commit: `e883679` — `feat(web): render structured artifacts and audit trace`
  - The same focused target passed after implementation.
  - Two first-pass assertion corrections were made without weakening production behavior: Node's deterministic `zh-CN` CNY formatter emits `¥`, and hostile markup is intentionally visible as escaped plain text rather than removed.

Both commits are reachable from the current branch HEAD and belong to this Task 3 sequence.

## Contract decisions

- Comparison rows resolve `values` by matching `{ productId, value }`; no object-map lookup is used.
- Missing row pairs, `missingProductIds` and null prices render `暂无数据`; numeric `0` and boolean `false` remain distinct.
- Product cards use only the backend `ProductCard` fields. No recommendation score, badge or promotional claim is fabricated.
- Validated images use `loading="lazy"`, `referrerpolicy="no-referrer"`, a useful `alt`, a stable frame and an Element Plus icon/text fallback on absence or load error.
- `ToolRun` adds only actual `occurredAt` and terminal `completedAt` SSE values. The trace exposes tool name, status, duration, result count, stable error code and time only.
- There is no `cacheHit`, raw arguments/results, member identity, prompt, key, chain-of-thought or fake timing in the UI.
- Historical hydration considers only typed, validated ASSISTANT `structuredContent`; SYSTEM/TOOL content and raw JSON are never copied to visible/state artifact fields.
- New conversation selection and every new turn clear old artifacts, action, usage and trace through the existing generation-isolation lifecycle.

## Verification evidence

- Full Vitest: `10` files, `82/82` tests passed.
- Coverage: statements `93.70%`, branches `90.79%`, functions `98.16%`, lines `96.30%`.
- Required Task 2 baselines: S `92.88%`, B `89.23%`, F `97.70%`, L `95.83%`; all four increased.
- `pnpm --dir mall-agent-web typecheck`: passed.
- `pnpm --dir mall-agent-web build`: passed; Vite transformed 124 modules and emitted the production bundle.
- `pnpm --dir mall-agent-web audit --prod --registry=https://registry.npmjs.org/`: 0 known vulnerabilities.
- `pnpm --dir mall-agent-web audit --registry=https://registry.npmjs.org/`: 0 known vulnerabilities.
- `git diff --check`: passed.
- Production-source scan for `v-html`, `cacheHit`, raw arguments, chain-of-thought fields, member identity, DashScope key names and literal `sk-` secrets: no matches.
- UTF-8 decoding check on Task 3 source/report files: passed; no replacement characters.

## Security review

- Text remains Vue interpolation; no HTML rendering API is used.
- Product image protocols are already constrained by the API Zod boundary to same-origin relative, HTTP or HTTPS URLs; the component adds referrer isolation and load-error fallback.
- Historical data is owner-scoped by the existing conversation detail API and schema-validated before store hydration.
- Trace data is deliberately operational telemetry, with an explicit notice that model reasoning is not shown.
- No browser storage, identity payload or model credential handling was added.

## Deliberate limitations

- Historical detail has artifacts/actions but no tool-event history contract, so the audit timeline remains current-turn/live only rather than inventing historical runs.
- Token usage is shown only when an actual terminal SSE `TokenUsage` exists; nullable cached usage remains `暂无数据`.
- Cart action controls, ordered reconnect and browser E2E belong to Task 4 and are not implemented here.
