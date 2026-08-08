# Portal final fixes report

## RED checkpoint

- Baseline: `b558ddf` with a clean worktree.
- Command: `mvn -DskipTests=false -Dsurefire.failIfNoSpecifiedTests=false -Dtest=MallPortalApplicationTests,PortalProductDaoTests -pl mall-portal -am clean test` with `JAVA_HOME=E:\\java`.
- Result: Portal tests run `2`, failures `0`, errors `2`, skipped `0`; build failed as expected.
- Evidence: Spring activated the default `dev` profile, Druid attempted `jdbc:mysql://localhost:3306/mall`, and context creation failed with `Public Key Retrieval is not allowed` before either test assertion could run.
- Root cause: both tests inherit a deployment-oriented profile. `MallPortalApplicationTests` is therefore not a self-contained context smoke test, while `PortalProductDaoTests` is an external fixture integration test disguised as a default unit test and requires fixed product ids `26` through `29`.

## GREEN checkpoint

- `MallPortalApplicationTests` explicitly activates `local`, verifies the `local,agent-mock` profile group, opens a real H2 connection, and asserts its JDBC URL is in-memory H2.
- `PortalProductDaoTests` is tagged `external-integration`, explicitly uses `dev,agent-mock`, provides a test-scoped `ChatModel`, and is enabled only when `MALL_EXTERNAL_DB_TESTS` matches `true` case-insensitively.
- The module README documents the external schema/fixture prerequisites, opt-in command, and credential hygiene without embedding a password.
- Focused command (same target as RED): Portal tests run `2`, failures `0`, errors `0`, skipped `1`; build succeeded. The application smoke test ran against H2, and the opt-in DAO test was skipped before a second Spring context was created.

## Full verification

- TDD commits: `b6c1dfd` records the fresh RED reproduction; `e5649ea` contains the minimal GREEN test isolation and documentation.
- Full command: `mvn -DskipTests=false -pl mall-portal -am test` with `JAVA_HOME=E:\\java` and the opt-in variable absent. Reactor build succeeded.
- Full per-module Surefire totals:
  - `mall-common`: tests `0`, failures `0`, errors `0`, skipped `0`.
  - `mall-mbg`: tests `0`, failures `0`, errors `0`, skipped `0`.
  - `mall-security`: tests `0`, failures `0`, errors `0`, skipped `0`.
  - `mall-agent`: tests `129`, failures `0`, errors `0`, skipped `0`.
  - `mall-portal`: tests `68`, failures `0`, errors `0`, skipped `1`; the sole skip is the intentionally gated `PortalProductDaoTests`.
- Independently selected Portal Agent suite: tests `66`, failures `0`, errors `0`, skipped `0`; build succeeded.
- Independent `mall-agent` suite: tests `129`, failures `0`, errors `0`, skipped `0`; build succeeded.
- `git diff --check b558ddf..HEAD`: exit `0`.
- Added-diff high-confidence key/private-key hits: `0`; added secret-assignment hits: `0`; full tracked high-confidence key/private-key hits: `0`.
- No production Agent code changed in this fix.
