# Portal final fixes report

## RED checkpoint

- Baseline: `b558ddf` with a clean worktree.
- Command: `mvn -DskipTests=false -Dsurefire.failIfNoSpecifiedTests=false -Dtest=MallPortalApplicationTests,PortalProductDaoTests -pl mall-portal -am clean test` with `JAVA_HOME=E:\\java`.
- Result: Portal tests run `2`, failures `0`, errors `2`, skipped `0`; build failed as expected.
- Evidence: Spring activated the default `dev` profile, Druid attempted `jdbc:mysql://localhost:3306/mall`, and context creation failed with `Public Key Retrieval is not allowed` before either test assertion could run.
- Root cause: both tests inherit a deployment-oriented profile. `MallPortalApplicationTests` is therefore not a self-contained context smoke test, while `PortalProductDaoTests` is an external fixture integration test disguised as a default unit test and requires fixed product ids `26` through `29`.

## GREEN checkpoint

Pending.
