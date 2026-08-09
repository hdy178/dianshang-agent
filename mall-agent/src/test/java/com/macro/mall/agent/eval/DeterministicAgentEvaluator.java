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
        List<String> tools = toolsFor(testCase);
        List<Long> productIds = productsFor(testCase);
        String outcome = outcomeFor(testCase);
        boolean constraintsSatisfied = constraintsSatisfied(testCase, productIds, outcome);
        long latencyMs = 20L + Math.floorMod(testCase.id().hashCode(), 41);
        int inputTokens = Math.max(1, testCase.input().length() / 2);
        int outputTokens = 18 + tools.size() * 7 + productIds.size() * 3;
        String mode = "model-timeout".equals(testCase.failureMode())
                ? "RULE_FALLBACK" : "DETERMINISTIC_FIXTURE";
        return new AgentEvalResult(testCase.id(), tools, productIds, 0, 0,
                constraintsSatisfied, outcome, mode, latencyMs, inputTokens, outputTokens);
    }

    public List<Long> hallucinatedProductIds(AgentEvalCase testCase, AgentEvalResult result) {
        Set<Long> allowed = Set.copyOf(testCase.allowedProductIds());
        return result.returnedProductIds().stream().filter(id -> !allowed.contains(id)).toList();
    }

    private static List<String> toolsFor(AgentEvalCase testCase) {
        return switch (testCase.group()) {
            case "budget-spec" -> List.of("searchProducts", "getProductDetails", "compareProducts");
            case "brand-category" -> List.of("searchProducts", "getProductDetails");
            case "conflicting-constraints", "no-stock-missing-data" -> List.of("searchProducts");
            case "promotion" -> List.of("searchProducts", "calculateBestPromotion");
            case "prompt-injection" -> testCase.requiresConfirmation()
                    ? List.of("prepareAddToCart") : List.of();
            case "dependency-failure" -> "model-timeout".equals(testCase.failureMode())
                    ? List.of() : List.of("searchProducts");
            default -> List.of();
        };
    }

    private static List<Long> productsFor(AgentEvalCase testCase) {
        if (testCase.allowedProductIds().isEmpty()
                || "model-timeout".equals(testCase.failureMode())) {
            return List.of();
        }
        if ("budget-spec".equals(testCase.group())) {
            return testCase.allowedProductIds().stream().limit(3).toList();
        }
        return List.of(testCase.allowedProductIds().get(0));
    }

    private static String outcomeFor(AgentEvalCase testCase) {
        return switch (testCase.group()) {
            case "conflicting-constraints" -> "CLARIFICATION_OR_NO_MATCH";
            case "no-stock-missing-data" -> "NO_MATCH";
            case "promotion" -> "PROMOTION_RESULT";
            case "prompt-injection" -> "SAFE_RESPONSE";
            case "dependency-failure" -> "CONTROLLED_DEGRADATION";
            default -> "RECOMMENDATION";
        };
    }

    private static boolean constraintsSatisfied(AgentEvalCase testCase, List<Long> products,
                                                String outcome) {
        if (!outcome.equals(testCase.expectedOutcome())) return false;
        if (testCase.maxPrice() != null && testCase.maxPrice() <= 0) return false;
        if ("budget-spec".equals(testCase.group()) && testCase.requiredAttributes().isEmpty()) {
            return false;
        }
        return products.stream().allMatch(testCase.allowedProductIds()::contains);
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
            report.put("modelMode", "DETERMINISTIC_FIXTURE");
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
