package com.macro.mall.agent.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.agent.domain.model.ComparisonProjection;
import com.macro.mall.agent.domain.model.ComparisonProjection.Product;
import com.macro.mall.agent.domain.model.ComparisonProjection.Row;
import com.macro.mall.agent.domain.model.ComparisonProjection.Value;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Produces allow-listed persistence and SSE projections from untrusted tool JSON. */
@Component
public final class AgentResponseAssembler {

    private static final Map<String, Set<String>> ARGUMENT_FIELDS = Map.ofEntries(
            Map.entry("searchProducts", Set.of("keyword", "categoryId", "brandId", "minPrice",
                    "maxPrice", "sort", "page", "pageSize")),
            Map.entry("getProductDetails", Set.of("productIds")),
            Map.entry("compareProducts", Set.of("productIds", "dimensions")),
            Map.entry("calculateBestPromotion", Set.of("productId", "skuId", "quantity")),
            Map.entry("getMemberPreferences", Set.of()),
            Map.entry("prepareAddToCart", Set.of("productId", "skuId", "quantity")),
            Map.entry("queryCart", Set.of()),
            Map.entry("prepareCheckout", Set.of("cartItemIds", "addressId", "couponId", "paymentMethod")),
            Map.entry("queryOrders", Set.of("status", "limit")),
            Map.entry("prepareOrder", Set.of("previewToken")),
            Map.entry("requestHumanService", Set.of("sourceType", "sourceId", "reason")));
    private static final Set<String> SAFE_RESULT_FIELDS = Set.of(
            "products", "productId", "skuId", "quantity", "pendingActionId", "actionType", "status",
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
            ComparisonProjection comparison = comparisonProjection(root);
            return comparison == null ? Map.of() : Map.of(
                    "artifactType", "comparison", "comparison", comparison.toMap());
        }
        return Map.of();
    }

    public Map<String, Object> actionData(String toolName, String result) {
        if (!Set.of("prepareAddToCart", "prepareOrder", "requestHumanService").contains(toolName)) {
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
        String actionType = switch (toolName) {
            case "prepareAddToCart" -> "ADD_TO_CART";
            case "prepareOrder" -> "CREATE_ORDER";
            case "requestHumanService" -> "HUMAN_HANDOFF";
            default -> null;
        };
        if (actionType != null) action.put("actionType", actionType);
        if ("prepareAddToCart".equals(toolName)) {
            copyText(root, action, "displayName", 200);
        } else if ("prepareOrder".equals(toolName)) {
            action.put("displayName", "创建订单");
        } else if ("requestHumanService".equals(toolName)) {
            action.put("displayName", "转接店铺人工客服");
        }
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
            Map<String, Object> artifact = artifactData(toolName, result);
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

    private static ComparisonProjection comparisonProjection(JsonNode root) {
        if (!root.path("products").isArray()) return null;
        List<String> dimensions = comparisonDimensions(root.path("dimensions"));
        List<ComparisonProduct> sourceProducts = comparisonProducts(root.path("products"));
        List<Product> products = sourceProducts.stream().map(ComparisonProduct::projection)
                .toList();
        List<Row> rows = new ArrayList<>();
        for (String dimension : dimensions) {
            List<Value> values = new ArrayList<>();
            for (ComparisonProduct product : sourceProducts) {
                Object value = product.value(dimension);
                if (value == null) continue;
                try {
                    values.add(new Value(product.projection().productId(), value));
                } catch (IllegalArgumentException sensitiveOrMalformed) {
                    // Omit unsafe attribute values rather than passing tool data through.
                }
            }
            rows.add(new Row(dimension, values));
        }
        String observedAt = normalizedInstant(root.path("observedAt"));
        String productWord = products.size() == 1 ? " product" : " products";
        String dimensionWord = dimensions.size() == 1 ? " dimension" : " dimensions";
        String summary = "Compared " + products.size() + productWord + " across "
                + dimensions.size() + dimensionWord;
        try {
            return new ComparisonProjection(ComparisonProjection.SCHEMA_VERSION, products,
                    dimensions, rows, safePositiveLongs(root.path("missingProductIds"), 8),
                    observedAt, summary);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static String normalizedInstant(JsonNode value) {
        if (value.isTextual()) return value.textValue();
        if (!value.isNumber()) return null;
        try {
            BigDecimal epochSeconds = value.decimalValue();
            if (epochSeconds.signum() < 0) return null;
            BigDecimal wholeSeconds = epochSeconds.setScale(0, RoundingMode.FLOOR);
            long seconds = wholeSeconds.longValueExact();
            long nanos = epochSeconds.subtract(wholeSeconds).movePointRight(9)
                    .setScale(0, RoundingMode.DOWN).longValueExact();
            return Instant.ofEpochSecond(seconds, nanos).toString();
        } catch (ArithmeticException | DateTimeException invalid) {
            return null;
        }
    }

    private static List<String> comparisonDimensions(JsonNode value) {
        if (!value.isArray()) return List.of();
        LinkedHashSet<String> safe = new LinkedHashSet<>();
        for (JsonNode item : value) {
            if (safe.size() >= 10) break;
            if (item.isTextual() && ComparisonProjection.isSafeText(item.textValue(), 64)) {
                safe.add(item.textValue());
            }
        }
        return List.copyOf(safe);
    }

    private static List<ComparisonProduct> comparisonProducts(JsonNode value) {
        List<ComparisonProduct> products = new ArrayList<>();
        for (JsonNode item : value) {
            if (products.size() >= 4) break;
            if (!item.isObject() || !item.path("productId").isIntegralNumber()
                    || item.path("productId").longValue() < 1 || !item.path("name").isTextual()
                    || !ComparisonProjection.isSafeText(item.path("name").textValue(), 200)) {
                continue;
            }
            BigDecimal minimumPrice = null;
            long stock = 0L;
            if (item.path("skus").isArray()) {
                for (JsonNode sku : item.path("skus")) {
                    if (sku.path("price").isNumber()
                            && sku.path("price").decimalValue().signum() >= 0
                            && (minimumPrice == null || sku.path("price").decimalValue()
                            .compareTo(minimumPrice) < 0)) {
                        minimumPrice = sku.path("price").decimalValue();
                    }
                    if (sku.path("stock").isIntegralNumber() && sku.path("stock").longValue() > 0) {
                        stock = Math.min(Long.MAX_VALUE - stock, sku.path("stock").longValue())
                                + stock;
                    }
                }
            }
            Product projection = new Product(item.path("productId").longValue(),
                    item.path("name").textValue(), minimumPrice, stock > 0);
            products.add(new ComparisonProduct(projection, stock,
                    item.path("attributes").isObject() ? item.path("attributes") : null));
        }
        return List.copyOf(products);
    }

    private record ComparisonProduct(Product projection, long stock, JsonNode attributes) {
        Object value(String dimension) {
            return switch (dimension.toLowerCase(java.util.Locale.ROOT)) {
                case "price" -> projection.price();
                case "stock" -> stock;
                case "instock" -> projection.inStock();
                case "name" -> projection.name();
                default -> attribute(dimension);
            };
        }

        private Object attribute(String dimension) {
            if (attributes == null) return null;
            JsonNode value = attributes.get(dimension);
            if (value == null || !value.isValueNode()) return null;
            if (value.isTextual()) return value.textValue();
            if (value.isBoolean()) return value.booleanValue();
            if (value.isNumber()) return value.decimalValue();
            return null;
        }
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
            if (!item.containsKey("subtitle")) copyText(product, item, "description", 300, "subtitle");
            copyText(product, item, "imageUrl", 500);
            if (product.path("price").isNumber()
                    && product.path("price").decimalValue().signum() >= 0) {
                item.put("price", product.path("price").decimalValue());
            }
            if (product.path("inStock").isBoolean()) {
                item.put("inStock", product.path("inStock").booleanValue());
            }
            deriveSkuFields(product, item);
            if (!item.isEmpty()) {
                safe.add(Map.copyOf(item));
            }
        }
        return List.copyOf(safe);
    }

    private static void deriveSkuFields(JsonNode product, Map<String, Object> item) {
        JsonNode skus = product.path("skus");
        if (!skus.isArray()) return;
        BigDecimal lowestPrice = null;
        long stock = 0L;
        Long firstSkuId = null;
        for (JsonNode sku : skus) {
            if (firstSkuId == null && sku.path("skuId").canConvertToLong()
                    && sku.path("skuId").longValue() > 0) {
                firstSkuId = sku.path("skuId").longValue();
            }
            if (sku.path("price").isNumber() && sku.path("price").decimalValue().signum() >= 0
                    && (lowestPrice == null || sku.path("price").decimalValue().compareTo(lowestPrice) < 0)) {
                lowestPrice = sku.path("price").decimalValue();
            }
            if (sku.path("stock").canConvertToLong() && sku.path("stock").longValue() > 0) {
                stock = Math.min(Long.MAX_VALUE - stock, sku.path("stock").longValue()) + stock;
            }
        }
        if (!item.containsKey("skuId") && firstSkuId != null) item.put("skuId", firstSkuId);
        if (!item.containsKey("price") && lowestPrice != null) item.put("price", lowestPrice);
        if (!item.containsKey("inStock") && skus.size() > 0) item.put("inStock", stock > 0);
        if (stock > 0) item.put("stock", stock);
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
        copyText(source, target, field, maxLength, field);
    }

    private static void copyText(JsonNode source, Map<String, Object> target, String field,
                                 int maxLength, String targetField) {
        JsonNode value = source.path(field);
        if (value.isTextual() && !value.textValue().isBlank()
                && value.textValue().length() <= maxLength) {
            target.put(targetField, value.textValue());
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
