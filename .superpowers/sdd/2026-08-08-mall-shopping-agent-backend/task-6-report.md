# Task 6 Report: owner-scoped REST and SSE API

## Scope completed

- Implemented the complete conversation API: create, bounded pagination, owner-scoped detail with structured messages, transactional owner-scoped cascade deletion, live SSE message streaming, and Last-Event-ID replay.
- Exposed owner-scoped pending-action confirm/cancel endpoints.
- Added consent v1 preference replace/clear endpoints through the existing `MemberPreferencePort`; no second preference store was introduced.
- Added owner-scoped feedback submission backed by `ai_feedback`, with stable duplicate conflict behavior.
- Added a schema-safe SSE mapper for the frozen wire event names and a stable, non-leaking REST exception envelope.

## TDD checkpoints

### RED

The controller, SSE, and JDBC contract tests were added before production code.

```powershell
$env:JAVA_HOME='E:\java'
mvn -DskipTests=false -pl mall-agent '-Dtest=*ControllerTest,AgentSseMapperTest,JdbcAgentApiRepositoryTest' test
```

The run failed during `testCompile` with 18 missing-symbol errors for the absent controllers, application services, SSE mapper, and feedback repository. This was the intended contract-level RED.

RED checkpoint:

```text
a8581b3 test(agent): define owner-scoped API contract RED
```

An additional stream-commit regression test was then observed RED: an unsupported artifact type raised `INVALID_ARTIFACT_TYPE` after the SSE response had started. The mapper was updated so committed streams emit a safe `message.failed` event instead.

Final self-review added one more focused RED/GREEN regression: an unsupported `artifactType` attached to a non-artifact event was initially accepted. The mapper now applies the artifact-type allowlist globally; `AgentSseMapperTest` then passed 3/3.

### GREEN

Focused API, service, SSE, and persistence verification:

```powershell
$env:JAVA_HOME='E:\java'
mvn -DskipTests=false -pl mall-agent '-Dtest=*ControllerTest,AgentSseMapperTest,AgentApiServiceTest,JdbcAgentApiRepositoryTest' test
```

```text
Tests run: 29, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

Full module verification:

```powershell
$env:JAVA_HOME='E:\java'
mvn -DskipTests=false -pl mall-agent test
```

```text
Tests run: 111, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

An ad-hoc JaCoCo invocation also executed all 111 tests successfully, but the current module build did not produce the plugin execution-data file, so no numerical coverage claim is made and build configuration was not changed outside Task 6.

## Contract and security coverage

- Member identity is obtained only from `CurrentMemberPort`; request DTOs expose no `memberId`, `member_id`, or `userId` field.
- Every conversation, message replay, feedback, and pending-action lookup is owner-scoped. Cross-owner and missing resources return the same 404 behavior.
- DTOs reject unknown JSON fields. IDs, title/content lengths, page size, Last-Event-ID, consent keys/values, and feedback fields are bounded.
- Consent accepts only brand/category IDs, typical budget, and the allowlisted attributes `color`, `size`, `material`, `style`, and `specification`. Disabled consent and DELETE both clear existing preferences.
- SSE output uses the frozen event names, decimal sequence IDs, common metadata, and typed allowlisted payload fields. Arbitrary event maps are never serialized directly. Replay reads persisted events strictly after the supplied sequence and does not invoke orchestration or tools.
- REST errors contain only stable `code`, user-safe `message`, and generated `traceId`. Validation is 400, missing authentication 401, hidden absence 404, duplicate feedback/conflicts 409, and unexpected failures a stable 500. Exception messages, causes, stack traces, SQL, and credentials are not serialized.
- Conversation deletion removes feedback, events, tool calls, pending actions, messages, and the conversation in dependency-safe order inside one transaction. Global `ai_user_memory` preferences are deliberately preserved.
- SQL uses named parameters for caller-controlled values. No API keys, chain-of-thought fields, authentication values, addresses, phones, or payment fields were added.

Rate limiting and portal preference-adapter implementation remain outside this task's approved scope.

## Principal files

- `mall-agent/src/main/java/com/macro/mall/agent/api/`
- `mall-agent/src/main/java/com/macro/mall/agent/api/dto/AgentApiModels.java`
- `mall-agent/src/main/java/com/macro/mall/agent/api/sse/AgentSseMapper.java`
- `mall-agent/src/main/java/com/macro/mall/agent/application/AgentConversationService.java`
- `mall-agent/src/main/java/com/macro/mall/agent/application/AgentEventReplayService.java`
- `mall-agent/src/main/java/com/macro/mall/agent/application/AgentFeedbackService.java`
- `mall-agent/src/main/java/com/macro/mall/agent/application/AgentPreferenceService.java`
- `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcAgentFeedbackRepository.java`
- Extended conversation/message repository ports and JDBC adapters.
- Added controller, SSE, application-service, and JDBC integration tests under `mall-agent/src/test`.

## Self-review

- Reviewed all Task 6 request/response DTOs for identity and sensitive-field exposure.
- Reviewed owner predicates and joins on all resource reads and writes.
- Reviewed deletion order against H2/MySQL foreign-key dependencies and verified preservation of global preferences in integration tests.
- Reviewed SSE mapping for exact wire names, sequence IDs, required metadata, artifact allowlisting, and post-commit failure behavior.
- Reviewed exception mappings for stable status/code behavior and information disclosure.
- `git diff --check` reported no whitespace errors; line-ending notices are repository-local CRLF conversion warnings only.
