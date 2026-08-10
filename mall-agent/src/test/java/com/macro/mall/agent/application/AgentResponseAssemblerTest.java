package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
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
        JsonNode liveComparison = json.readTree(json.writeValueAsString(live.get("comparison")));
        JsonNode storedComparison = json.readTree(turn.structuredContent())
                .at("/artifacts/0/comparison");

        assertThat(storedComparison).isEqualTo(liveComparison);
        assertThat(liveComparison.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(liveComparison.at("/products/0/productId").asLong()).isEqualTo(10L);
        assertThat(liveComparison.at("/products/0/name").asText()).isEqualTo("Alpha");
        assertThat(liveComparison.at("/products/0/price").decimalValue())
                .isEqualByComparingTo("999.50");
        assertThat(liveComparison.at("/products/0/inStock").asBoolean()).isTrue();
        assertThat(liveComparison.at("/products/1/inStock").asBoolean()).isFalse();
        assertThat(liveComparison.path("dimensions").toString())
                .isEqualTo("[\"price\",\"stock\",\"battery\"]");
        assertThat(liveComparison.at("/rows/0/dimension").asText()).isEqualTo("price");
        assertThat(liveComparison.at("/rows/0/values/0/value").decimalValue())
                .isEqualByComparingTo("999.50");
        assertThat(liveComparison.at("/rows/1/values/0/value").asLong()).isEqualTo(3L);
        assertThat(liveComparison.at("/rows/2/values/0/value").asText())
                .isEqualTo("18 hours");
        assertThat(liveComparison.path("missingProductIds").toString()).isEqualTo("[12]");
        assertThat(liveComparison.path("observedAt").asText())
                .isEqualTo("2026-08-08T10:00:00Z");
        assertThat(liveComparison.path("summary").asText())
                .isEqualTo("Compared 2 products across 3 dimensions");
        assertThat(liveComparison.toString()).doesNotContain(
                "memberId", "alice@example.com", "prompt", "private", "reasoning");
    }

    @Test
    void comparisonNormalizesNumericEpochSecondsProducedBySpringToolSerialization() {
        String result = """
                {"products":[{"productId":10,"name":"Alpha",
                  "skus":[{"skuId":101,"price":999.50,"stock":3}],
                  "attributes":{"memory":"32G"}}],
                 "dimensions":["price","memory"],"missingProductIds":[],
                 "observedAt":1.786229801160595E9}
                """;

        Map<String, Object> live = assembler.artifactData("compareProducts", result);

        assertThat(live).containsEntry("artifactType", "comparison");
        assertThat(json.valueToTree(live.get("comparison")).path("observedAt").asText())
                .isEqualTo(Instant.ofEpochSecond(1_786_229_801L, 160_595_000L).toString());
    }

    @Test
    void productDetailCardsDeriveCommerceFieldsFromSkus() {
        String result = """
                {"products":[{"productId":1001,"name":"ThinkBook 14+ 2026",
                  "description":"笔记本·本地确定性商品",
                  "skus":[{"skuId":10011,"price":6899.00,"stock":12}],
                  "attributes":{"内存":"32G","存储":"1T"}}]}
                """;

        JsonNode card = json.valueToTree(assembler.artifactData("getProductDetails", result))
                .at("/products/0");

        assertThat(card.path("productId").asLong()).isEqualTo(1001L);
        assertThat(card.path("skuId").asLong()).isEqualTo(10011L);
        assertThat(card.path("subtitle").asText()).isEqualTo("笔记本·本地确定性商品");
        assertThat(card.path("price").decimalValue()).isEqualByComparingTo("6899.00");
        assertThat(card.path("stock").asLong()).isEqualTo(12L);
        assertThat(card.path("inStock").asBoolean()).isTrue();
    }

    @Test
    void extendedCommerceWritesBecomeExplicitConfirmationActions() throws Exception {
        String result = """
                {"pendingActionId":77,"actionType":"CREATE_ORDER","status":"PENDING",
                 "expiresAt":"2026-08-10T02:20:00Z"}
                """;

        Map<String, Object> action = assembler.actionData("prepareOrder", result);

        assertThat(action).containsKey("action");
        JsonNode projected = json.valueToTree(action.get("action"));
        assertThat(projected.path("pendingActionId").asLong()).isEqualTo(77L);
        assertThat(projected.path("actionType").asText()).isEqualTo("CREATE_ORDER");
        assertThat(projected.path("displayName").asText()).isEqualTo("创建订单");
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
                "dimensions":["price","stock","battery","prompt","memberId"],
                "missingProductIds":[12],"observedAt":"2026-08-08T10:00:00Z",
                "memberId":42,"reasoning":"private"}
                """;
    }
}
