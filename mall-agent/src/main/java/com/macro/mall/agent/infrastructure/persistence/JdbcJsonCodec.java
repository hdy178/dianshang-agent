package com.macro.mall.agent.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class JdbcJsonCodec {

    private static final Set<String> TYPE_METADATA = Set.of(
            "@class", "@type", "_class", "_type", "javaClass");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+\\S+");
    private static final Pattern KEY_MATERIAL = Pattern.compile(
            "(?i)(api[_-]?key|authorization|client[_-]?secret|token)\\s*[:=]\\s*\\S+");
    private static final Set<String> CART_FIELDS = Set.of(
            "productId", "skuId", "quantity", "payloadHash");
    private static final Set<String> PREFERENCE_FIELDS = Set.of(
            "count", "brandCount", "categoryCount", "attributeCount");
    private static final Set<String> PRODUCT_FIELDS = Set.of(
            "products", "items", "productId", "skuId", "name", "price", "originalAmount",
            "payableAmount", "count", "resultCount", "inStock", "stock");
    private static final Set<String> PRODUCT_ARGUMENT_FIELDS = Set.of(
            "keyword", "categoryId", "brandId", "minPrice", "maxPrice", "sort", "page",
            "pageSize", "productIds", "dimensions", "productId", "skuId", "quantity");

    private final ObjectMapper mapper = new ObjectMapper();

    String writeMap(Map<String, ?> value) {
        try {
            return mapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("JSON value cannot be encoded", exception);
        }
    }

    Map<String, Object> readMap(String value) {
        if (value == null || value.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode root = mapper.readTree(value);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("JSON object required");
            }
            return Map.copyOf(toPlainMap((ObjectNode) root));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid JSON object", exception);
        }
    }

    String writeAudit(String toolName, String json, boolean result) {
        Set<String> allowed = allowedFields(toolName, result);
        if (allowed.isEmpty() || json == null || json.isBlank()) {
            return "{}";
        }
        try {
            JsonNode root = mapper.readTree(json);
            if (root == null || !root.isObject()) {
                return "{}";
            }
            JsonNode projected = project(root, allowed);
            return mapper.writeValueAsString(projected);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid tool audit JSON", exception);
        }
    }

    private Set<String> allowedFields(String toolName, boolean result) {
        if ("prepareAddToCart".equals(toolName)) {
            return CART_FIELDS;
        }
        if ("getMemberPreferences".equals(toolName)) {
            return PREFERENCE_FIELDS;
        }
        if (Set.of("searchProducts", "getProductDetails", "compareProducts",
                "calculateBestPromotion").contains(toolName)) {
            return result ? PRODUCT_FIELDS : PRODUCT_ARGUMENT_FIELDS;
        }
        return Set.of();
    }

    private JsonNode project(JsonNode source, Set<String> allowed) {
        if (source.isObject()) {
            ObjectNode target = mapper.createObjectNode();
            source.properties().forEach(entry -> {
                if (allowed.contains(entry.getKey()) && !isSensitiveKey(entry.getKey())) {
                    JsonNode projected = project(entry.getValue(), allowed);
                    if (projected != null && !containsSensitiveValue(projected)) {
                        target.set(entry.getKey(), projected);
                    }
                }
            });
            return target;
        }
        if (source.isArray()) {
            ArrayNode target = mapper.createArrayNode();
            source.forEach(item -> {
                JsonNode projected = project(item, allowed);
                if (projected != null) {
                    target.add(projected);
                }
            });
            return target;
        }
        return source.isValueNode() ? source.deepCopy() : null;
    }

    private boolean containsSensitiveValue(JsonNode node) {
        if (!node.isTextual()) {
            return false;
        }
        String text = node.textValue();
        return EMAIL.matcher(text).find()
                || BEARER.matcher(text).find()
                || KEY_MATERIAL.matcher(text).find();
    }

    private Map<String, Object> toPlainMap(ObjectNode node) {
        Map<String, Object> value = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> field : node.properties()) {
            if (!TYPE_METADATA.contains(field.getKey()) && !isSensitiveKey(field.getKey())) {
                Object plainValue = toPlainValue(field.getValue());
                if (plainValue != null) {
                    value.put(field.getKey(), plainValue);
                }
            }
        }
        return value;
    }

    private Object toPlainValue(JsonNode node) {
        if (node.isObject()) {
            return Map.copyOf(toPlainMap((ObjectNode) node));
        }
        if (node.isArray()) {
            return arrayValues((ArrayNode) node);
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isIntegralNumber()) {
            if (node.canConvertToInt()) {
                return node.intValue();
            }
            return node.longValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.decimalValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return null;
    }

    private List<Object> arrayValues(ArrayNode node) {
        return node.valueStream().map(this::toPlainValue).toList();
    }

    private boolean isSensitiveKey(String key) {
        String normalized = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return normalized.contains("apikey")
                || normalized.contains("authorization")
                || normalized.contains("secret")
                || normalized.equals("token")
                || normalized.endsWith("token")
                || normalized.contains("email")
                || normalized.contains("password")
                || normalized.contains("reasoning")
                || normalized.contains("chainofthought")
                || normalized.contains("prompt");
    }
}
