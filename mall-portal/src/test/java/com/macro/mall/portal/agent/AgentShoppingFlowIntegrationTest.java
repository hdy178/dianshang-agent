package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.portal.MallPortalApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.messages.UserMessage;
import com.macro.mall.agent.application.AgentExecutionPool;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(classes = {MallPortalApplication.class,
        AgentShoppingFlowIntegrationTest.FixtureConfiguration.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=local,agent-mock",
                "spring.ai.model.chat=none",
                "spring.datasource.url=jdbc:h2:mem:mall_agent_shopping_flow;"
                        + "MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "mall.agent.mock-enabled=true"
        })
@ExtendWith(OutputCaptureExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AgentShoppingFlowIntegrationTest {

    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(20);
    private static final String REQUEST = "预算7000，32G内存，适合Java开发和出差";
    private static final List<String> EXPECTED_EVENTS = List.of(
            "message.started",
            "tool.started", "tool.completed", "artifact.product-cards",
            "tool.started", "tool.completed", "artifact.product-cards",
            "tool.started", "tool.completed",
            "tool.started", "tool.completed", "artifact.comparison",
            "tool.started", "tool.completed", "action.required",
            "message.delta", "message.completed");
    private static final List<String> EXPECTED_TOOLS = List.of(
            "searchProducts", "getProductDetails", "calculateBestPromotion",
            "compareProducts", "prepareAddToCart");

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired StrictShoppingFixtureChatModel fixtureModel;
    @Autowired AgentExecutionPool executionPool;
    @Autowired Environment environment;

    private HttpClient http;

    @BeforeAll
    void createHttpClient() {
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @Test
    @Order(1)
    void strictFixtureRejectsWrongChineseRequestInsteadOfFallingBack() {
        StrictShoppingFixtureChatModel isolated = StrictShoppingFixtureChatModel.fromClasspath(
                json, "agent/qwen-shopping-flow.json");

        AtomicReference<Throwable> failure = new AtomicReference<>();
        isolated.stream(new Prompt(new UserMessage("给我一个通用答案")))
                .subscribe(ignored -> { }, failure::set);

        assertThat(failure.get()).isInstanceOf(AssertionError.class)
                .hasMessageContaining("required input fragment");
        assertThat(isolated.callCount()).isEqualTo(1);
    }

    @Test
    @Order(2)
    void authenticatedShoppingFlowIsPersistedReplayableAndExactlyOnce(CapturedOutput output)
            throws Exception {
        JsonNode created = postJson("/agent/conversations", "{\"title\":\"Java开发本导购\"}");
        assertCommonResult(created);
        long conversationId = created.at("/data/id").longValue();
        assertThat(conversationId).isPositive();
        assertThat(created.at("/data/title").textValue()).isEqualTo("Java开发本导购");
        assertThat(jdbc.queryForObject(
                "SELECT member_id FROM ai_conversation WHERE id=?", Long.class, conversationId))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class)).isZero();

        SseResponse liveResponse = postSse("/agent/conversations/" + conversationId + "/messages",
                json.createObjectNode().put("content", REQUEST).toString());
        List<SseEvent> live = liveResponse.events();
        assertThat(liveResponse.status()).isEqualTo(200);
        assertThat(live).withFailMessage("compare tool result was %s",
                        fixtureModel.observedToolResults().get(3))
                .extracting(SseEvent::event).containsExactlyElementsOf(EXPECTED_EVENTS);
        assertThat(live).allSatisfy(event -> {
            assertThat(event.id()).isEqualTo(event.data().path("sequence").asLong());
            assertThat(event.event()).isEqualTo(event.data().path("type").asText());
            assertThat(event.data().path("conversationId").asLong()).isEqualTo(conversationId);
            assertProtocolSafe(event.data());
        });
        assertThat(live).extracting(SseEvent::id).isSorted().doesNotHaveDuplicates();
        assertThat(live).filteredOn(event -> "message.failed".equals(event.event())).isEmpty();
        assertThat(live).filteredOn(event -> "message.completed".equals(event.event())).hasSize(1);
        assertThat(only(live, "message.delta").data().path("delta").asText())
                .contains("已完成商品检索", "ThinkBook 14+ 2026", "请确认后加入购物车");

        List<String> startedTools = live.stream()
                .filter(event -> "tool.started".equals(event.event()))
                .map(event -> event.data().path("toolName").asText()).toList();
        List<String> completedTools = live.stream()
                .filter(event -> "tool.completed".equals(event.event()))
                .map(event -> event.data().path("toolName").asText()).toList();
        assertThat(startedTools).containsExactlyElementsOf(EXPECTED_TOOLS);
        assertThat(completedTools).containsExactlyElementsOf(EXPECTED_TOOLS);
        List<ToolAudit> audits = jdbc.query("SELECT tool_name,arguments_json,result_summary_json "
                        + "FROM ai_tool_call ORDER BY id",
                (result, row) -> new ToolAudit(result.getString(1), result.getString(2),
                        result.getString(3)));
        assertThat(audits).extracting(ToolAudit::name).containsExactlyElementsOf(EXPECTED_TOOLS);
        for (int index = 0; index < audits.size(); index++) {
            JsonNode arguments = json.readTree(audits.get(index).arguments());
            assertThat(arguments).isEqualTo(fixtureModel.expectedToolArguments().get(index));
            assertProtocolSafe(arguments);
            assertProtocolSafe(json.readTree(audits.get(index).result()));
        }
        assertThat(jdbc.queryForObject("SELECT content_text FROM ai_message "
                + "WHERE conversation_id=? AND role='USER'", String.class, conversationId))
                .isEqualTo(REQUEST);

        List<SseEvent> productArtifacts = live.stream()
                .filter(event -> "artifact.product-cards".equals(event.event())).toList();
        assertThat(productArtifacts).hasSize(2);
        assertProductCards(productArtifacts.get(0).data().path("products"), Set.of(1001L), true);
        assertProductCards(productArtifacts.get(1).data().path("products"),
                Set.of(1001L, 1002L, 1003L), false);

        assertThat(live).withFailMessage("compare tool result was %s",
                fixtureModel.observedToolResults().get(3))
                .anyMatch(event -> "artifact.comparison".equals(event.event()));
        SseEvent comparisonEvent = only(live, "artifact.comparison");
        JsonNode comparison = comparisonEvent.data().path("comparison");
        assertThat(comparison.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(comparison.path("missingProductIds")).isEmpty();
        assertThat(comparison.path("observedAt").asText()).isNotBlank();
        assertThat(comparison.path("dimensions")).isNotEmpty();
        assertThat(comparison.path("products").findValues("productId").stream()
                .map(JsonNode::longValue)).containsExactly(1001L, 1002L, 1003L);

        SseEvent actionEvent = only(live, "action.required");
        JsonNode action = actionEvent.data().path("action");
        long actionId = action.path("pendingActionId").longValue();
        long messageId = actionEvent.data().path("messageId").longValue();
        assertThat(actionId).isPositive();
        assertThat(action.path("productId").longValue()).isEqualTo(1001L);
        assertThat(action.path("skuId").longValue()).isEqualTo(10011L);
        assertThat(action.path("quantity").intValue()).isOne();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_pending_action WHERE id=? AND member_id=1 "
                        + "AND status='PENDING'", Long.class, actionId)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class)).isZero();

        JsonNode confirmed = postJson("/agent/actions/" + actionId + "/confirm", "");
        assertCommonResult(confirmed);
        assertThat(confirmed.at("/data/actionId").longValue()).isEqualTo(actionId);
        assertThat(confirmed.at("/data/replayed").booleanValue()).isFalse();
        assertThat(confirmed.at("/data/quantity").intValue()).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item WHERE member_id=1 "
                + "AND product_id=1001 AND sku_id=10011 AND quantity=1", Long.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution WHERE member_id=1 "
                + "AND status='COMPLETED' AND result_quantity=1", Long.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT payload_hash FROM ai_cart_execution WHERE member_id=1",
                String.class)).isEqualTo(sha256("1001:10011:1"));
        assertThat(jdbc.queryForObject("SELECT status FROM ai_pending_action WHERE id=?",
                String.class, actionId)).isEqualTo("EXECUTED");

        JsonNode replayedConfirmation = postJson("/agent/actions/" + actionId + "/confirm", "");
        assertCommonResult(replayedConfirmation);
        assertThat(replayedConfirmation.at("/data/replayed").booleanValue()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_cart_execution", Long.class)).isOne();

        JsonNode detail = getJson("/agent/conversations/" + conversationId);
        assertCommonResult(detail);
        assertThat(detail.at("/data/id").longValue()).isEqualTo(conversationId);
        JsonNode assistant = findAssistant(detail.at("/data/messages"));
        assertThat(assistant.path("id").longValue()).isEqualTo(messageId);
        JsonNode structured = assistant.path("structuredContent");
        assertThat(structured.path("schemaVersion").asText()).isEqualTo("v1");
        assertThat(structured.path("actions").get(0).path("pendingActionId").longValue())
                .isEqualTo(actionId);
        JsonNode detailComparison = findArtifact(structured.path("artifacts"), "comparison")
                .path("comparison");
        assertThat(detailComparison).isEqualTo(comparison);
        assertProtocolSafe(structured);

        long afterSequence = live.get(4).id();
        SseResponse replay = getSse("/agent/conversations/" + conversationId + "/messages/"
                + messageId + "/events", afterSequence);
        assertThat(replay.status()).isEqualTo(200);
        List<SseEvent> expectedSuffix = live.stream()
                .filter(event -> event.id() > afterSequence).toList();
        assertThat(replay.events()).extracting(SseEvent::event, SseEvent::id, SseEvent::data)
                .containsExactlyElementsOf(expectedSuffix.stream()
                        .map(event -> org.assertj.core.groups.Tuple.tuple(
                                event.event(), event.id(), event.data())).toList());
        assertThat(fixtureModel.callCount()).isEqualTo(6);

        TimeUnit.MILLISECONDS.sleep(150);
        assertThat(fixtureModel.callCount()).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_cart_item", Long.class)).isOne();
        assertThat(output.getAll()).doesNotContainIgnoringCase(
                "dashscope.aliyuncs.com", "communications link failure", "redisconnectionfailure",
                "mongosocketopenexception", "amqpconnectexception", "localhost:3306",
                "localhost:6379", "localhost:27017", "localhost:5672");
        assertThat(environment.getProperty("spring.ai.openai.api-key")).isNull();
        executionPool.close();
        long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (hasAgentWorkers() && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertThat(hasAgentWorkers()).isFalse();
    }

    private JsonNode postJson(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).timeout(HTTP_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).timeout(HTTP_TIMEOUT).GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private SseResponse postSse(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).timeout(HTTP_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = http.sendAsync(request,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .get(HTTP_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        return new SseResponse(response.statusCode(), parseSse(response.body()));
    }

    private SseResponse getSse(String path, long lastEventId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).timeout(HTTP_TIMEOUT)
                .header("Accept", "text/event-stream")
                .header("Last-Event-ID", Long.toString(lastEventId)).GET().build();
        HttpResponse<String> response = http.sendAsync(request,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .get(HTTP_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        return new SseResponse(response.statusCode(), parseSse(response.body()));
    }

    private List<SseEvent> parseSse(String body) throws Exception {
        List<SseEvent> events = new ArrayList<>();
        for (String frame : body.replace("\r\n", "\n").split("\n\n")) {
            if (frame.isBlank()) continue;
            long id = -1;
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : frame.split("\n")) {
                if (line.startsWith("id:")) id = Long.parseLong(line.substring(3).strip());
                if (line.startsWith("event:")) event = line.substring(6).strip();
                if (line.startsWith("data:")) data.append(line.substring(5).strip());
            }
            assertThat(id).isPositive();
            assertThat(event).isNotBlank();
            events.add(new SseEvent(id, event, json.readTree(data.toString())));
        }
        return List.copyOf(events);
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static void assertCommonResult(JsonNode root) {
        assertThat(root.fieldNames()).toIterable().containsExactlyInAnyOrder("code", "message", "data");
        assertThat(root.path("code").longValue()).isEqualTo(200L);
        assertThat(root.path("message").asText()).isNotBlank();
        assertThat(root.path("data").isMissingNode()).isFalse();
    }

    private static void assertProductCards(JsonNode products, Set<Long> expectedIds,
                                           boolean pricesExpected) {
        assertThat(products.isArray()).isTrue();
        assertThat(products.findValues("productId").stream().map(JsonNode::longValue))
                .containsExactlyInAnyOrderElementsOf(expectedIds);
        products.forEach(product -> {
            long id = product.path("productId").longValue();
            assertThat(id).isIn(1001L, 1002L, 1003L);
            if (id == 1001L) {
                assertThat(product.path("name").asText()).isEqualTo("ThinkBook 14+ 2026");
                if (pricesExpected) {
                    assertThat(product.path("price").decimalValue()).isEqualByComparingTo("6899");
                }
            }
            assertProtocolSafe(product);
        });
    }

    private static SseEvent only(List<SseEvent> events, String type) {
        return events.stream().filter(event -> type.equals(event.event())).findFirst().orElseThrow();
    }

    private static JsonNode findAssistant(JsonNode messages) {
        for (JsonNode message : messages) {
            if ("ASSISTANT".equals(message.path("role").asText())) return message;
        }
        throw new AssertionError("assistant message missing");
    }

    private static JsonNode findArtifact(JsonNode artifacts, String type) {
        for (JsonNode artifact : artifacts) {
            if (type.equals(artifact.path("artifactType").asText())) return artifact;
        }
        throw new AssertionError("artifact missing: " + type);
    }

    private static void assertProtocolSafe(JsonNode node) {
        assertThat(node.toString()).doesNotContain(
                REQUEST, "memberId", "member_id", "userId", "authorization", "apiKey",
                "chainOfThought", "chain_of_thought", "reasoning", "rawPrompt", "password",
                "sk-");
        node.fieldNames().forEachRemaining(name -> {
            String normalized = name.replaceAll("[^A-Za-z0-9]", "")
                    .toLowerCase(Locale.ROOT);
            assertThat(normalized).doesNotContain("memberid", "userid", "authorization",
                    "apikey", "reasoning", "chainofthought", "rawprompt", "password");
        });
        node.elements().forEachRemaining(AgentShoppingFlowIntegrationTest::assertProtocolSafe);
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static boolean hasAgentWorkers() {
        return Thread.getAllStackTraces().keySet().stream().anyMatch(thread -> thread.isAlive()
                && (thread.getName().startsWith("agent-turn-")
                || thread.getName().startsWith("agent-dependency-")));
    }

    record SseEvent(long id, String event, JsonNode data) { }

    record SseResponse(int status, List<SseEvent> events) { }

    record ToolAudit(String name, String arguments, String result) { }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfiguration {
        @Bean
        @Primary
        StrictShoppingFixtureChatModel strictShoppingFixtureChatModel(ObjectMapper json) {
            return StrictShoppingFixtureChatModel.fromClasspath(
                    json, "agent/qwen-shopping-flow.json");
        }
    }
}
