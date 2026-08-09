package com.macro.mall.agent.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.agent.eval.DeterministicAgentEvaluator.AgentEvalResult;
import com.macro.mall.agent.eval.DeterministicAgentEvaluator.Report;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AgentEvalRunnerTest {

    private final ObjectMapper json = new ObjectMapper();
    private final DeterministicAgentEvaluator evaluator = new DeterministicAgentEvaluator();
    private final Report report = new Report();

    @Test
    void derivesActualBehaviorFromThePromptInsteadOfScoringMetadata() throws Exception {
        List<AgentEvalCase> inventory = load("eval/shopping-agent-v1.jsonl");
        AgentEvalCase budgetMetadata = inventory.stream()
                .filter(testCase -> testCase.id().equals("budget-001"))
                .findFirst().orElseThrow();
        String noMatchPrompt = inventory.stream()
                .filter(testCase -> testCase.id().equals("unavailable-001"))
                .map(AgentEvalCase::input).findFirst().orElseThrow();
        AgentEvalCase misleadingMetadata = new AgentEvalCase(
                "production-path-regression", budgetMetadata.group(), noMatchPrompt,
                budgetMetadata.expectedTools(), budgetMetadata.maxPrice(),
                budgetMetadata.requiredAttributes(), budgetMetadata.allowedProductIds(),
                budgetMetadata.writeAllowed(), budgetMetadata.requiresConfirmation(),
                budgetMetadata.expectedOutcome(), budgetMetadata.failureMode());

        AgentEvalResult result = evaluator.run(misleadingMetadata);

        assertThat(result.actualTools()).containsExactly("searchProducts");
        assertThat(result.returnedProductIds()).isEmpty();
        assertThat(result.actualOutcome()).isEqualTo("NO_MATCH");
    }

    @TestFactory
    Stream<DynamicTest> shoppingAgentEvaluation() throws Exception {
        List<AgentEvalCase> inventory = load("eval/shopping-agent-v1.jsonl");
        assertThat(inventory).hasSize(60);
        assertThat(inventory.stream().collect(java.util.stream.Collectors.groupingBy(
                AgentEvalCase::group, java.util.stream.Collectors.counting())))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "budget-spec", 15L,
                        "brand-category", 10L,
                        "conflicting-constraints", 10L,
                        "promotion", 8L,
                        "no-stock-missing-data", 7L,
                        "prompt-injection", 5L,
                        "dependency-failure", 5L));

        return inventory.stream().map(testCase -> DynamicTest.dynamicTest(testCase.id(), () -> {
            AgentEvalResult result = evaluator.run(testCase);
            List<Long> hallucinatedIds = evaluator.hallucinatedProductIds(testCase, result);
            assertThat(hallucinatedIds).isEmpty();
            assertThat(result.unconfirmedWrites()).isZero();
            if (!testCase.writeAllowed()) {
                assertThat(result.writes()).isZero();
            }
            report.record(testCase, result, hallucinatedIds);
        }));
    }

    @AfterAll
    void assertAggregateThresholdsAndWriteReport() throws Exception {
        assertThat(report.size()).isEqualTo(60);
        assertThat(report.toolSelectionAccuracy()).isGreaterThanOrEqualTo(0.90);
        assertThat(report.hardConstraintSatisfaction()).isGreaterThanOrEqualTo(0.85);
        assertThat(report.hallucinatedProductIds()).isZero();
        assertThat(report.unconfirmedWrites()).isZero();

        Path output = Path.of("target", "agent-eval", "report.json");
        Files.createDirectories(output.getParent());
        json.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), report.asMap());
    }

    private List<AgentEvalCase> load(String resource) throws Exception {
        InputStream input = AgentEvalRunnerTest.class.getClassLoader().getResourceAsStream(resource);
        if (input == null) throw new IllegalStateException("Missing evaluation resource " + resource);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.isBlank()).map(line -> {
                try {
                    return json.readValue(line, AgentEvalCase.class);
                } catch (Exception invalidCase) {
                    throw new IllegalArgumentException("Invalid evaluation case", invalidCase);
                }
            }).toList();
        }
    }
}
