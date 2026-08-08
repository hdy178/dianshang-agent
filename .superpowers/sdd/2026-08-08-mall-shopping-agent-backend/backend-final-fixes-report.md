# Backend Final Fixes Report

## Scope and baseline

- Baseline verified clean at `3988c77d040a87b6eef5b042f14e3be664204055`.
- Changes are limited to `mall-agent` domain/application/persistence/migration/config/API exception behavior and their tests.
- No `mall-portal`, web UI, rate-limit, resilience, metrics, retention, or 20-second model-timeout quality-plan work was included.

## TDD checkpoints

- RED `4458354`: reproduced the non-empty-schema Flyway, persisted-CONFIRMED recovery, and `AgentClock` gaps. The expected compile failure was the missing strict recovery command.
- GREEN `9d5277a`: isolated Flyway history/location, implemented CONFIRMED recovery, propagated idempotency receipts, and injected `AgentClock` into pending persistence.
- RED `30c836d`: reproduced live-stream timing, structured-content, MVC advice-boundary, security-401, FK-cascade, and orphan-write failures.
- GREEN `dab6fec`: implemented server-owned live streaming, structured turn accumulation, scoped advice/authentication mapping, named referential constraints, and updated legal FK-aware fixtures.

## Fixes delivered

1. **Agent-owned Flyway namespace**
   - Moved V1 to `classpath:db/agent`.
   - Configured `flyway_agent_schema_history`, `baseline-on-migrate=true`, and baseline version `0` in shared Agent profile configuration and test configuration.
   - Split `application-agent.yml` so `!agent-mock` only gates the real model document, not Flyway or Agent properties.
   - Added H2/MySQL-mode integration coverage that starts with a non-empty legacy schema and no history, retains the legacy table, baselines at 0, and executes V1.

2. **CONFIRMED cart recovery**
   - Added a persisted-only, status-checked, payload-hash-verified recovery command on `PendingAction`; the LLM tool surface is unchanged.
   - A CONFIRMED retry replays the idempotent `CartPort.add` receipt and retries finalization instead of remaining permanently conflicted.
   - `ActionConfirmation` now preserves the cart receipt's replay flag and values.
   - Tests cover cart success followed by finalize failure, reload as CONFIRMED, replay receipt, successful finalization, tampered hashes, and invalid states.

3. **True live SSE execution**
   - `AgentOrchestrator.stream` now owns a lazy-on-first-subscribe replay sink with one server execution.
   - Every event is appended to persistence before immediate sink emission.
   - Client cancellation does not cancel server completion; later subscribers replay without re-executing the model/tools.
   - Model execution uses `ChatModel.stream(Prompt)` and Spring AI 1.1.8 `MessageAggregator.aggregate(raw, aggregatedConsumer)`.
   - Safe raw text chunks become immediate deltas and the stored assistant content is their concatenation; the aggregate is used for tool calls, history, metadata, and usage only, so no final-text duplicate is emitted.
   - First-token latency records the real first raw text arrival, or zero when no text arrives.
   - Existing turn deadline, active dependency cancellation, tool timeout, ignored-interrupt containment, and bounded-pool saturation tests remain green.

4. **API advice isolation and authentication**
   - Scoped `AgentExceptionHandler` to the four Agent controllers.
   - Added explicit Spring Security `AuthenticationException` handling with stable Agent 401 envelope.
   - A real MVC host test proves a non-Agent controller still uses the legacy host handler.

5. **Deletion/turn referential integrity**
   - Added named foreign keys and `ON DELETE CASCADE` from conversation to messages/actions, messages to tool calls/events/feedback, and conversation to events.
   - Added `ON DELETE SET NULL` for global user-memory `source_message_id`.
   - Integration coverage verifies deletion cascades, global memory survives with a null source, and post-delete message/action/event/feedback writes fail without orphans.

6. **Versioned structured content**
   - Added a per-turn accumulator that persists `schemaVersion: v1`, allowlisted artifacts, and actions.
   - Comparison persistence includes safe product IDs, dimensions, summary, missing IDs, and observed time; product/action projections reuse allowlisted schemas.
   - Tests exercise actual tool results through assistant persistence and conversation-detail JSON recovery, excluding identity and reasoning fields.

7. **Pending-action clock consistency**
   - `JdbcPendingActionRepository` now receives `AgentClock`; fixed-time persistence coverage verifies `created_at` exactly.

## Verification evidence

- Focused final run: `65` tests, `0` failures, `0` errors, `0` skipped.
- Full required run: `JAVA_HOME=E:\java mvn -DskipTests=false -pl mall-agent test` -> `121` tests, `0` failures, `0` errors, `0` skipped.
- `git diff --check` passed.
- Source scans found no real API key/token, no persisted chain-of-thought/reasoning trace, no production `ChatModel.call`, and no old `classpath:db/migration` reference.
- The remaining `Instant.now()` is only the `SystemAgentClock` implementation; JDBC pending persistence uses the injected clock.

## Explicitly deferred

- `mall-portal` dependency/adapter/host smoke work remains for the next plan.
- Rate limiting, 20-second model timeout policy, resilience, metrics, and retention remain for the quality plan.

## Review round 2

### TDD checkpoints

- RED `e51b92a`: required an injectable one-worker turn pool alongside a one-worker
  dependency pool, reproducing the missing scheduler-isolation contract.
- GREEN `1e4a64c`: introduced physically separate bounded turn/dependency executors,
  removed nested `boundedElastic` scheduling and the outer `.block()`, and mapped turn-pool
  rejection to the stable `AGENT_BUSY` application error.
- RED `f81f95e`: demonstrated that live artifact events, the event sanitizer, SSE DTOs, and
  stored conversation detail exposed different comparison schemas with no value matrix.
- GREEN `bd6942c`: added one versioned `ComparisonProjection` reused by the assembler,
  `AgentEvent`, `AgentSseMapper`, structured persistence, and detail restoration.
- Test hardening `ca3a216`: verifies eight concurrent immediate turns complete without
  coordinator/dependency deadlock and strengthens identity-dimension filtering coverage.

### Scheduler isolation

- The turn coordinator and blocking model/tool dependency calls use separate bounded daemon
  executors (`8` workers and queue capacity `32` for each by default, both `AbortPolicy`).
- A turn is submitted once to its coordinator scheduler; the turn timeout wraps that same task
  without an outer worker waiting on an inner worker.
- Deadline cancellation still cancels the active dependency with the bounded join budget.
  Client cancellation still leaves server-owned execution running, and the replay sink remains
  single-execution and replay-capable.
- One-turn/one-dependency worker, concurrent-turn, saturation, timeout, ignored-interrupt,
  live-delta, tool timing, cancellation, and replay tests all pass and close their test pools.

### Unified comparison projection

- `schemaVersion: v1` comparison data contains safe product summaries, requested safe
  dimensions, `rows[].values[]`, missing product IDs, observation time, and summary.
- Product price is the minimum non-negative SKU price; availability is derived from summed SKU
  stock. Rows expose price, stock, availability/name, or only requested allowlisted attributes.
- Projection construction bounds every collection and string, accepts scalar row values only,
  rejects sensitive dimensions/values, and never copies arbitrary tool maps.
- Live SSE comparison JSON and the persisted/restored detail comparison are asserted deeply
  equivalent from a real tool loop; prompt, member identity, email, reasoning, and unrelated
  product detail fields are absent.

### Portal plan synchronization

- Updated the future receipt migration path to
  `mall-agent/src/main/resources/db/agent/V2__create_cart_execution_receipts.sql` everywhere.
- Updated the future adapter algorithm to atomically reserve/lock the receipt by member,
  idempotency key, and payload hash before cart mutation. Only the reservation owner may add;
  contenders validate the same hash and wait/read the completed receipt.
- No `mall-portal` production code or migration was implemented in this backend batch.

### Round 2 verification

- Focused scheduler/orchestrator/assembler/event/SSE/detail run: `51` tests, `0` failures,
  `0` errors, `0` skipped.
- Full required run: `JAVA_HOME=E:\java mvn -DskipTests=false -pl mall-agent test` -> `127`
  tests, `0` failures, `0` errors, `0` skipped.
- `git diff --check` and production scans for real credentials, chain-of-thought/reasoning
  traces, old migration locations, and the removed nested public scheduler pattern passed.
