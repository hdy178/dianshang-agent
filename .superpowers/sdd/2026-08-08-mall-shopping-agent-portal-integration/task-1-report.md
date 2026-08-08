# Task 1 Report: Portal Agent Hosting and Authenticated Member Port

## Scope and baseline

- Baseline was clean at `2ffa144a78fd2bf2f922ea7c54ea2e0da7f0359b`.
- Changes are limited to the Task 1 `mall-portal` dependency, host configuration,
  authenticated-member adapter, Task 1 tests, and smoke-test-only infrastructure isolation.
- No Task 2-5 product, promotion, preference, cache, cart, local-profile, or shopping-flow
  production adapter was implemented.

## TDD checkpoints

- RED `5e0d3b8`: added identity and real `MallPortalApplication` host smoke coverage. The
  required focused command failed at test compilation because `mall-portal` could not resolve
  `com.macro.mall.agent`, `ChatModel`, the Agent ports, or the missing portal adapter.
- GREEN `a9a1e0e`: added the module dependency and H2 test dependency, imported
  `application-agent.yml`, registered the Agent package, implemented the authenticated-member
  adapter, and isolated the host smoke from external infrastructure. The same focused command
  passed 8 tests with 0 failures, 0 errors, and 0 skipped.

## Implementation

1. `mall-portal` now depends on `mall-agent`; H2 is test-scoped for the real-host smoke.
2. The existing portal `application.yml` retains its user configuration and imports
   `optional:classpath:application-agent.yml`.
3. `AgentPortalConfiguration` explicitly component-scans `com.macro.mall.agent`. The real host
   smoke proves the servlet application owns the Agent controllers, services, configuration,
   and one concrete JDBC implementation for each repository port. Bean lookups also prove there
   is only one `CurrentMemberPort`.
4. `PortalCurrentMemberAdapter` delegates exclusively to
   `UmsMemberService.getCurrentMember()`. A missing member, null ID, zero ID, or negative ID
   throws `InsufficientAuthenticationException` with the fixed message
   `Authenticated member required`; no token or member value is included.
5. No request or LLM schema was changed, and no member identity field was introduced.

## Real host smoke

- Starts `MallPortalApplication` with the Servlet/MockMvc stack and the real Agent component
  graph; it does not hand-import individual Agent runtime beans.
- Uses `agent-mock`, disables every Spring AI OpenAI model modality by selector property, and
  provides a mocked `ChatModel`; no API key is present.
- Creates a non-empty H2 legacy schema before application refresh. Agent Flyway baselines at
  version 0, preserves the legacy row, and applies Agent V1 using
  `flyway_agent_schema_history`.
- Mocks only the Task 2-3 Agent business ports and legacy Mongo repositories. Mongo
  auto-configuration is excluded only in this smoke test; Rabbit listeners and task scheduling
  are disabled by test properties.
- Proves `AgentExceptionHandler` does not intercept a legacy controller handled by the existing
  `GlobalExceptionHandler`.
- The final surefire report contains no `MongoSocket`, connection-refused, localhost Mongo,
  Redis, Rabbit, Qwen, or DashScope connection marker.

## Verification evidence

- Required focused host run:
  `JAVA_HOME=E:\java mvn -DskipTests=false -pl mall-portal -am '-Dsurefire.failIfNoSpecifiedTests=false' '-Dtest=PortalCurrentMemberAdapterTest,AgentPortalHostSmokeTest' test`
  -> 8 tests, 0 failures, 0 errors, 0 skipped.
- Related Agent run:
  `JAVA_HOME=E:\java mvn -DskipTests=false -pl mall-agent '-Dtest=QwenChatModelConfigurationTest,AgentProfileConfigurationTest,AgentMigrationIntegrationTest,AgentExceptionBoundaryMvcTest' test`
  -> 6 tests, 0 failures, 0 errors, 0 skipped. This includes the unchanged non-mock
  `DASHSCOPE_API_KEY` fail-fast contract.
- Fresh full Agent run:
  `JAVA_HOME=E:\java mvn -DskipTests=false -pl mall-agent test`
  -> 127 tests, 0 failures, 0 errors, 0 skipped.
- Portal reactor compile:
  `JAVA_HOME=E:\java mvn -DskipTests -pl mall-portal -am compile` -> build success.
- `git diff --check 2ffa144a..HEAD` passed before this report.
- Production scans found no newly introduced `memberId`/`userId` schema field, real key, or
  token value. The existing portal JWT configuration was preserved unchanged.

## Self-review

- The host component scan is explicit and the smoke checks single repository/identity beans,
  guarding against bean duplication or incomplete jar hosting.
- Test-only external-infrastructure controls do not weaken production fail-fast behavior.
- Task 2-5 ports remain mocked only in the smoke and deliberately have no production adapters.
