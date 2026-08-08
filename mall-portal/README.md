# mall-portal test profiles

The default `mall-portal` test suite is self-contained. Its application-context smoke test uses the `local` profile, H2, and the deterministic Agent model; it does not require MySQL, Redis, MongoDB, RabbitMQ, Docker, or an LLM API key.

`PortalProductDaoTests` is a fixture-dependent external integration test. It is skipped before Spring creates an application context unless `MALL_EXTERNAL_DB_TESTS=true`. To opt in, provide a reachable MySQL `mall` schema through the `dev` profile, load the canonical mall fixture containing product ids `26`, `27`, `28`, and `29`, and supply database credentials through your local secret-management method. Do not commit credentials.

PowerShell:

```powershell
$env:MALL_EXTERNAL_DB_TESTS='true'
$env:JAVA_HOME='E:\java'
mvn -DskipTests=false -Dtest=PortalProductDaoTests -pl mall-portal -am test
```

The test uses the `agent-mock` profile and a test-scoped `ChatModel`, so opting in never requires DashScope credentials or an LLM network call.
