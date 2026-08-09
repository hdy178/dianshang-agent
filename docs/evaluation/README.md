# Shopping Agent Evaluation

The evaluation suite is deterministic and does not call a production model. It separates three reviewable surfaces:

1. `shopping-agent-v1.jsonl` contains 60 versioned inputs and structured expectations.
2. `ProductionAgentEvalHarness` drives the production orchestrator, tool factory and response assembler with deterministic model and commerce adapters.
3. `AgentEvalRunnerTest` scores tool selection, hard constraints, product IDs and write safety.

The approved release gates are:

| Gate | Threshold |
| --- | ---: |
| Tool selection accuracy | >= 90% |
| Hard constraint satisfaction | >= 85% |
| Hallucinated product IDs | 0 |
| Unconfirmed writes | 0 |

Run the suite and render its report from the repository root:

```powershell
mvn -DskipTests=false -pl mall-agent -am -Dtest=AgentEvalRunnerTest -Dsurefire.failIfNoSpecifiedTests=false test
node scripts/render-agent-eval-report.mjs
```

The machine-readable result is written to `mall-agent/target/agent-eval/report.json`. The rendered report is written to `mall-agent/target/site/agent-eval/index.html`.

The deterministic suite exercises production orchestration behavior but is still a CI regression gate, not a substitute for periodic real-model evaluation. Production model sampling must use redacted inputs, a separate credentialed job and human review before thresholds are changed.
