package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentResponseAssemblerTest {

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final AgentResponseAssembler assembler = new AgentResponseAssembler(json);

    @Test
    void comparisonUsesOneVersionedProjectionForLiveAndStoredArtifacts() throws Exception {
        String result = comparisonResult();
        AgentResponseAssembler.TurnAccumulator turn = assembler.newTurn();

        Map<String, Object> live = assembler.artifactData("compareProducts", result);
        turn.record("compareProducts", result);
        JsonNode liveComparison = json.valueToTree(live.get("comparison"));
        JsonNode storedComparison = json.readTree(turn.structuredContent())
                .at("/artifacts/0/comparison");

        assertThat(storedComparison).isEqualTo(liveComparison);
        assertThat(liveComparison.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(liveComparison.path("products").toString()).contains(
                "\"productId\":10", "\"name\":\"Alpha\"", "\"price\":999.50",
                "\"inStock\":true", "\"productId\":11", "\"inStock\":false");
        assertThat(liveComparison.path("dimensions").toString())
                .isEqualTo("[\"price\",\"stock\",\"battery\"]");
        assertThat(liveComparison.path("rows").toString()).contains(
                "\"dimension\":\"price\"", "\"value\":999.50",
                "\"dimension\":\"stock\"", "\"value\":3",
                "\"dimension\":\"battery\"", "\"value\":\"18 hours\"");
        assertThat(liveComparison.path("missingProductIds").toString()).isEqualTo("[12]");
        assertThat(liveComparison.path("observedAt").asText())
                .isEqualTo("2026-08-08T10:00:00Z");
        assertThat(liveComparison.path("summary").asText())
                .isEqualTo("Compared 2 products across 3 dimensions");
        assertThat(liveComparison.toString()).doesNotContain(
                "memberId", "alice@example.com", "prompt", "private", "reasoning");
    }

    static String comparisonResult() {
        return """
                {"products":[
                  {"productId":10,"name":"Alpha","description":"not projected",
                   "skus":[{"skuId":101,"price":1200.00,"stock":0},
                           {"skuId":102,"price":999.50,"stock":3}],
                   "attributes":{"battery":"18 hours","color":"black",
                                  "prompt":"private","owner":"alice@example.com"}},
                  {"productId":11,"name":"Beta","memberId":42,
                   "skus":[{"skuId":111,"price":1099.00,"stock":0}],
                   "attributes":{"battery":"12 hours","reasoning":"private"}}
                ],
                "dimensions":["price","stock","battery","prompt"],
                "missingProductIds":[12],"observedAt":"2026-08-08T10:00:00Z",
                "memberId":42,"reasoning":"private"}
                """;
    }
}
