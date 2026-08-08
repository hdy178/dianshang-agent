package com.macro.mall.agent.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Produces allow-listed persistence and SSE projections from untrusted tool JSON. */
@Component
public final class AgentResponseAssembler {

    private static final Map<String, Set<String>> ARGUMENT_FIELDS = Map.of(
            "searchProducts", Set.of("keyword", "categoryId", "brandId", "minPrice",
                    "maxPrice", "sort", "page", "pageSize"),
            "getProductDetails", Set.of("productIds"),
            "compareProducts", Set.of("productIds", "dimensions"),
            "calculateBestPromotion", Set.of("productId", "skuId", "quantity"),
            "getMemberPreferences", Set.of(),
            "prepareAddToCart", Set.of("productId", "skuId", "quantity"));
    private static final Set<String> SAFE_RESULT_FIELDS = Set.of(
            "products", "productId", "skuId", "quantity", "pendingActionId", "status",
            "expiresAt", "originalAmount", "payableAmount", "appliedPromotions",
            "dimensions", "missingProductIds", "observedAt", "brandIds", "categoryIds",
            "typicalBudget", "attributes");

    private final ObjectMapper json;

    public AgentResponseAssembler(ObjectMapper json) {
        this.json = json;
    }

    public String auditArguments(String toolName, String arguments) {
        return project(arguments, ARGUMENT_FIELDS.getOrDefault(toolName, Set.of()));
    }

    public String auditResult(String result) {
        return project(result, SAFE_RESULT_FIELDS);
    }

    public String modelResult(String result) {
        return project(result, SAFE_RESULT_FIELDS);
    }

    public int resultCount(String result) {
        JsonNode root = readObject(result);
        JsonNode products = root.path("products");
        if (products.isArray()) {
            return products.size();
        }
        return root.isEmpty() ? 0 : 1;
    }

    public Map<String, Object> artifactData(String toolName, String result) {
        JsonNode root = readObject(result);
        if (("searchProducts".equals(toolName) || "getProductDetails".equals(toolName))
                && root.path("products").isArray()) {
            return Map.of("artifactType", "product-cards", "products",
                    safeProducts((ArrayNode) root.path("products")));
        }
        if ("compareProducts".equals(toolName)) {
            Map<String, Object> comparison = new LinkedHashMap<>();
            comparison.put("dimensionCount", root.path("dimensions").isArray()
                    ? root.path("dimensions").size() : 0);
            comparison.put("summary", "Comparison assembled from verified catalog data");
            return Map.of("artifactType", "comparison", "comparison", comparison);
        }
        return Map.of();
    }

    public Map<String, Object> actionData(String toolName, String result) {
        if (!"prepareAddToCart".equals(toolName)) {
            return Map.of();
        }
        JsonNode root = readObject(result);
        Map<String, Object> action = new LinkedHashMap<>();
        copyPositiveLong(root, action, "pendingActionId");
        copyPositiveLong(root, action, "productId");
        copyPositiveLong(root, action, "skuId");
        copyPositiveLong(root, action, "quantity");
        copyText(root, action, "status", 24);
        copyText(root, action, "expiresAt", 80);
        action.put("actionType", "ADD_TO_CART");
        return action.containsKey("pendingActionId") ? Map.of("action", action) : Map.of();
    }

    public TurnAccumulator newTurn() {
        return new TurnAccumulator();
    }

    public final class TurnAccumulator {

        private final java.util.ArrayList<Map<String, Object>> artifacts =
                new java.util.ArrayList<>();
        private final java.util.ArrayList<Map<String, Object>> actions =
                new java.util.ArrayList<>();

        public void record(String toolName, String result) {
            Map<String, Object> artifact = structuredArtifactData(toolName, result);
            if (!artifact.isEmpty()) artifacts.add(artifact);
            Map<String, Object> action = actionData(toolName, result);
            if (action.get("action") instanceof Map<?, ?> safeAction) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) safeAction;
                actions.add(Map.copyOf(typed));
            }
        }

        public String structuredContent() {
            ObjectNode root = json.createObjectNode();
            root.put("schemaVersion", "v1");
            root.set("artifacts", json.valueToTree(List.copyOf(artifacts)));
            root.set("actions", json.valueToTree(List.copyOf(actions)));
            try {
                return json.writeValueAsString(root);
            } catch (JsonProcessingException impossible) {
                return "{\"schemaVersion\":\"v1\",\"artifacts\":[],\"actions\":[]}";
            }
        }
    }

    private Map<String, Object> structuredArtifactData(String toolName, String result) {
        if (!"compareProducts".equals(toolName)) {
            return artifactData(toolName, result);
        }
        JsonNode root = readObject(result);
        List<Map<String, Object>> products = root.path("products").isArray()
                ? safeProducts((ArrayNode) root.path("products")) : List.of();
        List<Long> productIds = products.stream()
                .map(product -> product.get("productId"))
                .filter(Number.class::isInstance)
                .map(Number.class::cast)
                .map(Number::longValue)
                .toList();
        Map<String, Object> comparison = new LinkedHashMap<>();
        comparison.put("productIds", productIds);
        comparison.put("dimensions", safeTextList(root.path("dimensions"), 10, 64));
        comparison.put("summary", "Comparison assembled from verified catalog data");
        comparison.put("missingProductIds", safePositiveLongs(root.path("missingProductIds"), 8));
        copyText(root, comparison, "observedAt", 80);
        return Map.of("artifactType", "comparison", "comparison", Map.copyOf(comparison));
    }

    private String project(String value, Set<String> allowedFields) {
        JsonNode root = readObject(value);
        ObjectNode projected = json.createObjectNode();
        for (String field : allowedFields) {
            JsonNode candidate = root.get(field);
            if (candidate != null && isSafeValue(candidate)) {
                projected.set(field, candidate.deepCopy());
            }
        }
        try {
            return json.writeValueAsString(projected);
        } catch (JsonProcessingException impossible) {
            return "{}";
        }
    }

    private JsonNode readObject(String value) {
        if (value == null || value.isBlank()) {
            return json.createObjectNode();
        }
        try {
            JsonNode root = json.readTree(value);
            return root != null && root.isObject() ? root : json.createObjectNode();
        } catch (JsonProcessingException failure) {
            return json.createObjectNode();
        }
    }

    private static boolean isSafeValue(JsonNode value) {
        if (value.isValueNode()) {
            return !value.isTextual() || value.textValue().length() <= 500;
        }
        if (value.isArray()) {
            if (value.size() > 20) {
                return false;
            }
            for (JsonNode item : value) {
                if (!isSafeValue(item)) {
                    return false;
                }
            }
            return true;
        }
        if (value.isObject()) {
            Iterator<String> names = value.fieldNames();
            int count = 0;
            while (names.hasNext()) {
                String name = names.next();
                String normalized = name.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
                if (++count > 40 || normalized.contains("memberid")
                        || normalized.contains("userid") || normalized.contains("reasoning")
                        || normalized.contains("prompt") || normalized.contains("secret")
                        || normalized.contains("apikey") || normalized.contains("token")) {
                    return false;
                }
                if (!isSafeValue(value.get(name))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static List<Map<String, Object>> safeProducts(ArrayNode products) {
        java.util.ArrayList<Map<String, Object>> safe = new java.util.ArrayList<>();
        for (JsonNode product : products) {
            if (!product.isObject() || safe.size() >= 20) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            copyPositiveLong(product, item, "productId");
            copyText(product, item, "name", 200);
            copyText(product, item, "subtitle", 300);
            copyText(product, item, "imageUrl", 500);
            if (product.path("price").isNumber()
                    && product.path("price").decimalValue().signum() >= 0) {
                item.put("price", product.path("price").decimalValue());
            }
            if (product.path("inStock").isBoolean()) {
                item.put("inStock", product.path("inStock").booleanValue());
            }
            if (!item.isEmpty()) {
                safe.add(Map.copyOf(item));
            }
        }
        return List.copyOf(safe);
    }

    private static void copyPositiveLong(JsonNode source, Map<String, Object> target,
                                         String field) {
        JsonNode value = source.path(field);
        if (value.isIntegralNumber() && value.canConvertToLong() && value.longValue() >= 0) {
            target.put(field, value.longValue());
        }
    }

    private static void copyText(JsonNode source, Map<String, Object> target, String field,
                                 int maxLength) {
        JsonNode value = source.path(field);
        if (value.isTextual() && !value.textValue().isBlank()
                && value.textValue().length() <= maxLength) {
            target.put(field, value.textValue());
        }
    }

    private static List<String> safeTextList(JsonNode value, int maxItems, int maxLength) {
        if (!value.isArray()) return List.of();
        java.util.ArrayList<String> safe = new java.util.ArrayList<>();
        for (JsonNode item : value) {
            if (safe.size() >= maxItems) break;
            if (item.isTextual() && !item.textValue().isBlank()
                    && item.textValue().length() <= maxLength) {
                safe.add(item.textValue());
            }
        }
        return List.copyOf(safe);
    }

    private static List<Long> safePositiveLongs(JsonNode value, int maxItems) {
        if (!value.isArray()) return List.of();
        java.util.ArrayList<Long> safe = new java.util.ArrayList<>();
        for (JsonNode item : value) {
            if (safe.size() >= maxItems) break;
            if (item.isIntegralNumber() && item.canConvertToLong() && item.longValue() > 0) {
                safe.add(item.longValue());
            }
        }
        return List.copyOf(safe);
    }
}
