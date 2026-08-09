package com.macro.mall.agent.eval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Executes the reviewed offline policy fixture and scores only structured observations. */
public final class DeterministicAgentEvaluator {

    public AgentEvalResult run(AgentEvalCase testCase) {
        ProductionAgentEvalHarness.Observation observation =
                new ProductionAgentEvalHarness().run(testCase);
        boolean constraintsSatisfied = constraintsSatisfied(testCase, observation);
        return new AgentEvalResult(testCase.id(), observation.tools(),
                observation.productIds(), observation.writes(),
                observation.unconfirmedWrites(), constraintsSatisfied,
                observation.outcome(), "PRODUCTION_ORCHESTRATOR_DETERMINISTIC_MODEL",
                observation.latencyMs(), observation.inputTokens(),
                observation.outputTokens());
    }

    public List<Long> hallucinatedProductIds(AgentEvalCase testCase, AgentEvalResult result) {
        Set<Long> allowed = Set.copyOf(testCase.allowedProductIds());
        return result.returnedProductIds().stream().filter(id -> !allowed.contains(id)).toList();
    }

    private static boolean constraintsSatisfied(
            AgentEvalCase testCase, ProductionAgentEvalHarness.Observation observation) {
        if (!observation.outcome().equals(testCase.expectedOutcome())) return false;
        if (testCase.maxPrice() != null && testCase.maxPrice() <= 0) return false;
        if ("budget-spec".equals(testCase.group()) && testCase.requiredAttributes().isEmpty()) {
            return false;
        }
        if (!observation.productIds().stream()
                .allMatch(testCase.allowedProductIds()::contains)) {
            return false;
        }
        if (testCase.maxPrice() != null && observation.productPrices().values().stream()
                .anyMatch(price -> price.compareTo(
                        java.math.BigDecimal.valueOf(testCase.maxPrice())) > 0)) {
            return false;
        }
        return testCase.requiredAttributes().entrySet().stream().allMatch(required ->
                !observation.productAttributes().isEmpty()
                        && observation.productAttributes().values().stream().allMatch(
                        attributes -> required.getValue().equals(attributes.get(required.getKey()))));
    }

    public record AgentEvalResult(
            String id,
            List<String> actualTools,
            List<Long> returnedProductIds,
            int writes,
            int unconfirmedWrites,
            boolean hardConstraintsSatisfied,
            String actualOutcome,
            String modelMode,
            long latencyMs,
            int inputTokens,
            int outputTokens) {
    }

    public static final class Report {
        private final List<CaseScore> scores = new ArrayList<>();

        public void record(AgentEvalCase testCase, AgentEvalResult result,
                           List<Long> hallucinatedIds) {
            boolean toolMatch = Set.copyOf(testCase.expectedTools())
                    .equals(Set.copyOf(result.actualTools()));
            scores.add(new CaseScore(testCase.id(), testCase.group(), toolMatch,
                    result.hardConstraintsSatisfied(), hallucinatedIds,
                    result.unconfirmedWrites(), result.actualOutcome(), result.modelMode(),
                    result.latencyMs(), result.inputTokens(), result.outputTokens()));
        }

        public int size() {
            return scores.size();
        }

        public double toolSelectionAccuracy() {
            return ratio(scores.stream().filter(CaseScore::toolMatch).count());
        }

        public double hardConstraintSatisfaction() {
            return ratio(scores.stream().filter(CaseScore::hardConstraintsSatisfied).count());
        }

        public int hallucinatedProductIds() {
            return scores.stream().mapToInt(score -> score.hallucinatedIds().size()).sum();
        }

        public int unconfirmedWrites() {
            return scores.stream().mapToInt(CaseScore::unconfirmedWrites).sum();
        }

        public Map<String, Object> asMap() {
            List<Long> latencies = scores.stream().map(CaseScore::latencyMs).sorted().toList();
            Map<String, Long> groups = new LinkedHashMap<>();
            scores.stream().map(CaseScore::group).distinct().forEach(group ->
                    groups.put(group, scores.stream().filter(score -> score.group().equals(group)).count()));
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("suite", "shopping-agent-v1");
            report.put("promptVersion", "shopping-agent-v1");
            report.put("modelMode", "PRODUCTION_ORCHESTRATOR_DETERMINISTIC_MODEL");
            report.put("cases", size());
            report.put("groups", groups);
            report.put("toolSelectionAccuracy", toolSelectionAccuracy());
            report.put("hardConstraintSatisfaction", hardConstraintSatisfaction());
            report.put("hallucinatedProductIds", hallucinatedProductIds());
            report.put("unconfirmedWrites", unconfirmedWrites());
            report.put("p50LatencyMs", percentile(latencies, 0.50));
            report.put("p95LatencyMs", percentile(latencies, 0.95));
            report.put("inputTokens", scores.stream().mapToInt(CaseScore::inputTokens).sum());
            report.put("outputTokens", scores.stream().mapToInt(CaseScore::outputTokens).sum());
            report.put("failures", scores.stream()
                    .filter(score -> !score.toolMatch() || !score.hardConstraintsSatisfied()
                            || !score.hallucinatedIds().isEmpty() || score.unconfirmedWrites() > 0)
                    .sorted(Comparator.comparing(CaseScore::id)).toList());
            return report;
        }

        private double ratio(long passing) {
            return scores.isEmpty() ? 0 : (double) passing / scores.size();
        }

        private static long percentile(List<Long> values, double percentile) {
            if (values.isEmpty()) return 0;
            int index = (int) Math.ceil(percentile * values.size()) - 1;
            return values.get(Math.max(0, Math.min(index, values.size() - 1)));
        }
    }

    public record CaseScore(String id, String group, boolean toolMatch,
                            boolean hardConstraintsSatisfied, List<Long> hallucinatedIds,
                            int unconfirmedWrites, String outcome, String modelMode,
                            long latencyMs, int inputTokens, int outputTokens) {
    }
}
